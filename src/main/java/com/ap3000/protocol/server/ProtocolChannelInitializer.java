package com.ap3000.protocol.server;

import com.ap3000.protocol.frame.DnyFrameEncoder;
import com.ap3000.protocol.frame.ProtocolFrameDecoder;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.socket.SocketChannel;

/**
 * Sets up one TCP connection. The custom decoder handles the ASCII ICCID/{@code link}
 * preamble as well as DNY frames, so {@link LengthFieldBasedFrameDecoder} is not used.
 */
public final class ProtocolChannelInitializer extends ChannelInitializer<SocketChannel> {

    private final ProtocolServerConfig config;
    private final DeviceSessionRegistry registry;
    private final PendingRequestManager pendingRequests;
    private final FirmwareUpgradeManager firmwareUpgrades;
    private final FskConfigProvider fskConfigProvider;
    private final SecondEditionProtocolService secondEdition;

    public ProtocolChannelInitializer(ProtocolServerConfig config,
                                      DeviceSessionRegistry registry,
                                      PendingRequestManager pendingRequests,
                                      FirmwareUpgradeManager firmwareUpgrades,
                                      FskConfigProvider fskConfigProvider,
                                      SecondEditionProtocolService secondEdition) {
        this.config = config;
        this.registry = registry;
        this.pendingRequests = pendingRequests;
        this.firmwareUpgrades = firmwareUpgrades;
        this.fskConfigProvider = fskConfigProvider;
        this.secondEdition = secondEdition;
    }

    @Override
    protected void initChannel(SocketChannel channel) {
        channel.pipeline().addLast(
                new ProtocolFrameDecoder(config.maxBodyLength()),
                new DnyFrameEncoder(),
                new ProtocolServerHandler(config, registry, pendingRequests, firmwareUpgrades,
                        fskConfigProvider, secondEdition));
    }
}
