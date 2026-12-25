package com.ap3000.protocol.server;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.util.concurrent.DefaultThreadFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetSocketAddress;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Netty TCP server that accepts both the third-edition host/server protocol and the
 * second-edition device/server protocol on the same DNY frame stream. This class owns
 * transport and lifecycle only; per-device command entry points live in
 * {@link DeviceControlService}, available through {@link #control()}.
 */
public final class ProtocolServer implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(ProtocolServer.class);

    private final ProtocolServerConfig config;
    private final DeviceSessionRegistry registry = new DeviceSessionRegistry();
    private final PendingRequestManager pendingRequests;
    private final FirmwareUpgradeManager firmwareUpgrades;
    private final SecondEditionProtocolService secondEdition;
    private final FskConfigProvider fskConfigProvider;
    private final DeviceControlService controlService;

    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;
    private Channel serverChannel;
    private int boundPort = -1;

    public ProtocolServer(ProtocolServerConfig config,
                          FirmwareProvider firmwareProvider,
                          FskConfigProvider fskConfigProvider) {
        this(config, firmwareProvider, fskConfigProvider,
                CardSwipeHandler.denyAll(), SecondEditionFirmwareProvider.empty());
    }

    public ProtocolServer(ProtocolServerConfig config,
                          FirmwareProvider firmwareProvider,
                          FskConfigProvider fskConfigProvider,
                          CardSwipeHandler cardSwipeHandler,
                          SecondEditionFirmwareProvider secondEditionFirmwareProvider) {
        this.config = Objects.requireNonNull(config, "config");
        FirmwareProvider effectiveFirmwareProvider = firmwareProvider == null
                ? FirmwareProvider.empty() : firmwareProvider;
        FskConfigProvider effectiveFskConfigProvider = fskConfigProvider == null
                ? FskConfigProvider.empty() : fskConfigProvider;
        CardSwipeHandler effectiveCardHandler = cardSwipeHandler == null
                ? CardSwipeHandler.denyAll() : cardSwipeHandler;
        SecondEditionFirmwareProvider effectiveSecondFirmwareProvider = secondEditionFirmwareProvider == null
                ? SecondEditionFirmwareProvider.empty() : secondEditionFirmwareProvider;
        this.pendingRequests = new PendingRequestManager(config.commandTimeout(), config.commandRetries());
        this.firmwareUpgrades = new FirmwareUpgradeManager(effectiveFirmwareProvider, config);
        SecondEditionUpgradeManager secondEditionUpgrades =
                new SecondEditionUpgradeManager(effectiveSecondFirmwareProvider, config);
        this.secondEdition = new SecondEditionProtocolService(config, pendingRequests,
                effectiveCardHandler, secondEditionUpgrades);
        this.controlService = new DeviceControlService(registry, pendingRequests,
                firmwareUpgrades, secondEdition);
        this.fskConfigProvider = effectiveFskConfigProvider;
    }

    public synchronized ProtocolServer start() {
        if (serverChannel != null) {
            return this;
        }
        bossGroup = new NioEventLoopGroup(1, new DefaultThreadFactory("ap3000-boss"));
        workerGroup = new NioEventLoopGroup(0, new DefaultThreadFactory("ap3000-worker"));
        try {
            ServerBootstrap bootstrap = new ServerBootstrap()
                    .group(bossGroup, workerGroup)
                    .channel(NioServerSocketChannel.class)
                    .option(ChannelOption.SO_BACKLOG, 1024)
                    .option(ChannelOption.SO_REUSEADDR, true)
                    .childOption(ChannelOption.TCP_NODELAY, true)
                    .childOption(ChannelOption.SO_KEEPALIVE, true)
                    .childHandler(new ProtocolChannelInitializer(config, registry, pendingRequests,
                            firmwareUpgrades, fskConfigProvider, secondEdition));

            ChannelFuture bindFuture = bootstrap.bind(config.port()).sync();
            serverChannel = bindFuture.channel();
            boundPort = ((InetSocketAddress) serverChannel.localAddress()).getPort();
            log.info("AP3000 协议服务器已启动，监听 TCP {}（发送间隔 {}ms，命令超时 {}ms）",
                    boundPort, config.sendInterval().toMillis(), config.commandTimeout().toMillis());
            return this;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            shutdownEventLoops();
            throw new IllegalStateException("interrupted while binding server port", e);
        } catch (RuntimeException e) {
            shutdownEventLoops();
            throw e;
        }
    }

    public int port() {
        if (boundPort < 0) {
            throw new IllegalStateException("server has not been started");
        }
        return boundPort;
    }

    /**
     * Read-only diagnostics access; commands are issued through {@link #control()}.
     */
    public Optional<DeviceSession> findSession(long physicalId) {
        return registry.findByPhysicalId(physicalId);
    }

    public ProtocolServerConfig config() {
        return config;
    }

    /**
     * Entry point for server-originated device commands, resolved by physical or QR id.
     */
    public DeviceControlService control() {
        return controlService;
    }

    public void awaitTermination() throws InterruptedException {
        Channel channel = serverChannel;
        if (channel == null) {
            throw new IllegalStateException("server has not been started");
        }
        channel.closeFuture().sync();
    }

    @Override
    public synchronized void close() {
        Channel channel = serverChannel;
        serverChannel = null;
        if (channel != null) {
            channel.close().syncUninterruptibly();
        }
        for (DeviceSession session : registry.allSessions()) {
            session.channel().close();
        }
        shutdownEventLoops();
        boundPort = -1;
    }

    private void shutdownEventLoops() {
        EventLoopGroup boss = bossGroup;
        EventLoopGroup worker = workerGroup;
        bossGroup = null;
        workerGroup = null;
        if (boss != null) {
            boss.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
        }
        if (worker != null) {
            worker.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
        }
    }
}
