package com.ap3000.protocol.server;

import com.ap3000.protocol.command.Command;
import com.ap3000.protocol.command.PayloadCodec;
import com.ap3000.protocol.command.ProtocolDataException;
import com.ap3000.protocol.frame.DnyFrame;
import com.ap3000.protocol.frame.IccidMessage;
import com.ap3000.protocol.frame.LinkHeartbeat;
import com.ap3000.protocol.frame.ProtocolMessage;
import com.ap3000.protocol.model.CommandAck;
import com.ap3000.protocol.model.DeviceIdentity;
import com.ap3000.protocol.model.DeviceVersionUpload;
import com.ap3000.protocol.model.FskHostConfig;
import com.ap3000.protocol.model.HostHeartbeat;
import com.ap3000.protocol.model.HostStatusReport;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Per-connection protocol handler. It accepts incoming host frames, answers the commands
 * that require a server response, records heartbeat/status data and routes upgrade traffic
 * to {@link FirmwareUpgradeManager}.
 */
public final class ProtocolServerHandler extends SimpleChannelInboundHandler<ProtocolMessage> {

    private static final Logger log = LoggerFactory.getLogger(ProtocolServerHandler.class);

    private final ProtocolServerConfig config;
    private final DeviceSessionRegistry registry;
    private final PendingRequestManager pendingRequests;
    private final FirmwareUpgradeManager firmwareUpgrades;
    private final FskConfigProvider fskConfigProvider;
    private final SecondEditionProtocolService secondEdition;

    private DeviceSession session;

    public ProtocolServerHandler(ProtocolServerConfig config,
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
    public void channelActive(ChannelHandlerContext ctx) throws Exception {
        session = registry.register(ctx.channel(), config.sendInterval(), config.heartbeatPolicy());
        log.info("设备连接接入: {}", ctx.channel().remoteAddress());
        super.channelActive(ctx);
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) throws Exception {
        if (session != null) {
            session.stopHeartbeatWatchdog();
            pendingRequests.failSession(session);
            firmwareUpgrades.onChannelClosed(session);
            secondEdition.onChannelClosed(session);
            registry.remove(session);
            log.info("设备连接断开: {}，物理 ID 0x{}，设备编号={}，ICCID={}",
                    ctx.channel().remoteAddress(),
                    Long.toHexString(Math.max(0, session.physicalId())),
                    session.deviceNumber(), session.iccid());
        }
        super.channelInactive(ctx);
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, ProtocolMessage message) {
        if (session == null) {
            session = registry.register(ctx.channel(), config.sendInterval(), config.heartbeatPolicy());
        }
        session.touch();

        if (message instanceof IccidMessage iccidMessage) {
            if (session.iccid() != null && !session.iccid().equals(iccidMessage.iccid())) {
                log.info("设备 ICCID 更新: {} -> {}", session.iccid(), iccidMessage.iccid());
            }
            session.setIccid(iccidMessage.iccid());
            log.info("收到设备 ICCID: {}", iccidMessage.iccid());
            return;
        }
        if (message instanceof LinkHeartbeat) {
            session.markLinkHeartbeat();
            log.debug("收到 link 心跳: {}, 物理 ID 0x{}, 设备编号={}",
                    ctx.channel().remoteAddress(),
                    Long.toHexString(Math.max(0, session.physicalId())), session.deviceNumber());
            return;
        }
        if (message instanceof DnyFrame frame) {
            handleFrame(frame);
        }
    }

    private void handleFrame(DnyFrame frame) {
        long previousPhysicalId = session.physicalId();
        registry.assignPhysicalId(session, frame.physicalId());
        if (previousPhysicalId != frame.physicalId()) {
            logDeviceIdentity(session.deviceIdentity());
        }
        markHeartbeatIfNeeded(frame);

        Optional<Command> command = Command.fromCode(frame.command());
        if (command.isEmpty()) {
            log.warn("物理 ID 0x{}, 设备编号={} 发送未知命令 0x{}，已忽略",
                    Long.toHexString(frame.physicalId()), session.deviceNumber(),
                    Integer.toHexString(frame.command()));
            return;
        }
        if (command.get().secondEdition()) {
            secondEdition.handle(session, frame);
            return;
        }
        try {
            dispatch(command.get(), frame);
        } catch (ProtocolDataException | IllegalArgumentException e) {
            log.warn("物理 ID 0x{}, 设备编号={} 的命令 0x{} 数据格式错误: {}",
                    Long.toHexString(frame.physicalId()), session.deviceNumber(),
                    Integer.toHexString(frame.command()), e.getMessage());
        }
    }

    private void logDeviceIdentity(DeviceIdentity identity) {
        if (identity == null) {
            return;
        }
        log.info("设备身份: 物理 ID=0x{}, 识别码=0x{}({}), 设备编号={}, 二维码内容={}",
                Long.toHexString(identity.toPhysicalId()), identity.identificationCodeHex(),
                identity.identificationLabel(), identity.deviceNumber(), identity.qrCodeHex());
    }

    /**
     * Heartbeats, status/power/cabinet keepalives and upgrade exchanges keep the connection
     * alive. Ordinary request/ack traffic does not extend the heartbeat deadline.
     */
    private void markHeartbeatIfNeeded(DnyFrame frame) {
        switch (frame.command()) {
            case 0x01, 0x05, 0x06, 0x20, 0x21, 0x41, 0xE0, 0xE1, 0xE2, 0xF8 ->
                    session.markHeartbeat(HeartbeatEdition.SECOND);
            case 0x11, 0x15, 0x17, 0xF9, 0xFA -> session.markHeartbeat(HeartbeatEdition.THIRD);
            default -> {
            }
        }
    }

    private void dispatch(Command command, DnyFrame frame) {
        switch (command) {
            case HOST_POLL -> log.debug("收到 485 内部轮询命令 0x00，服务器不处理");
            case HOST_HEARTBEAT -> {
                HostHeartbeat heartbeat = PayloadCodec.decodeHostHeartbeat(frame.data());
                session.setLastHeartbeat(heartbeat);
                log.info("主机心跳: 物理 ID=0x{}, 设备编号={}, 固件={}, 主机类型={}, 模块类型={}, 信号={}, 频率={}, SIM={}",
                        Long.toHexString(frame.physicalId()), session.deviceNumber(),
                        heartbeat.firmwareVersion(), heartbeat.hostTypeLabel(), heartbeat.moduleTypeLabel(),
                        heartbeat.effectiveSignalStrength(), heartbeat.frequency(), heartbeat.simCard());
            }
            case GET_SERVER_TIME -> {
                if (frame.data().length != 0) {
                    throw new ProtocolDataException("0x12 request must not carry data");
                }
                long epochSeconds = config.clock().instant().getEpochSecond();
                byte[] data = PayloadCodec.encodeTimeSync(epochSeconds);
                session.send(new DnyFrame(frame.physicalId(), frame.messageId(),
                        Command.GET_SERVER_TIME.code(), data));
                log.debug("回复时间同步: 物理 ID=0x{}, 设备编号={}, 时间戳={}",
                        Long.toHexString(frame.physicalId()), session.deviceNumber(), epochSeconds);
            }
            case LEGACY_UPGRADE_REQUEST -> {
                if (frame.data().length != 0) {
                    throw new ProtocolDataException("0x15 request must not carry data");
                }
                // The document specifies a one-byte server answer but not its failure values.
                session.send(new DnyFrame(frame.physicalId(), frame.messageId(),
                        Command.LEGACY_UPGRADE_REQUEST.code(), PayloadCodec.encodeCommandAck(0)));
                firmwareUpgrades.startLegacyUpgrade(session);
            }
            case HOST_STATUS_REPORT -> {
                HostStatusReport report = PayloadCodec.decodeHostStatusReport(frame.data());
                session.setLastStatusReport(report);
                log.info("主机状态: 物理 ID=0x{}, 设备编号={}, 闸={}, 电压={}V, 电流={}A, 累计电量={}kWh, 漏电={}mA",
                        Long.toHexString(frame.physicalId()), session.deviceNumber(),
                        report.switchState(), report.voltageVolts(),
                        report.currentAmperes(), report.cumulativeEnergyKwh(), report.leakageCurrent());
            }
            case REBOOT_HOST, REBOOT_COMM_MODULE, CLEAR_UPGRADE_DATA, SET_NETWORK, SET_FSK_CONFIG -> {
                boolean matched = pendingRequests.complete(frame.physicalId(), frame.messageId(), frame);
                if (!matched) {
                    log.debug("收到无等待请求的命令 0x{} 应答，物理 ID 0x{}, 设备编号={}，已忽略",
                            Integer.toHexString(frame.command()), Long.toHexString(frame.physicalId()),
                            session.deviceNumber());
                }
            }
            case UPLOAD_SUB_DEVICE_VERSIONS -> {
                DeviceVersionUpload upload = PayloadCodec.decodeDeviceVersionUpload(frame.data());
                session.setLastDeviceVersionUpload(upload);
                log.info("收到分机版本上报: 物理 ID=0x{}, 设备编号={}, 数量={}",
                        Long.toHexString(frame.physicalId()), session.deviceNumber(), upload.devices().size());
            }
            case REQUEST_FSK_CONFIG -> handleFskRequest(frame);
            case UPGRADE -> firmwareUpgrades.onUpgradeFrame(session, frame);
            case LEGACY_UPGRADE_DATA -> firmwareUpgrades.onLegacyFrame(session, frame);
        }
    }

    private void handleFskRequest(DnyFrame frame) {
        int requestedFrequency = PayloadCodec.decodeFskFrequencyRequest(frame.data());
        Optional<FskHostConfig> configOptional;
        try {
            configOptional = fskConfigProvider.find(frame.physicalId(), requestedFrequency);
        } catch (RuntimeException e) {
            log.warn("物理 ID 0x{}, 设备编号={} 的 FSK 参数选择失败",
                    Long.toHexString(frame.physicalId()), session.deviceNumber(), e);
            return;
        }
        if (configOptional == null || configOptional.isEmpty()) {
            log.warn("物理 ID 0x{}, 设备编号={} 请求 FSK 参数，但服务器没有配置 FSK 参数",
                    Long.toHexString(frame.physicalId()), session.deviceNumber());
            return;
        }
        FskHostConfig fskConfig = configOptional.get();
        CompletableFuture<CommandAck> answer = pendingRequests.send(session,
                Command.SET_FSK_CONFIG, PayloadCodec.encodeFskHostConfig(fskConfig));
        answer.whenComplete((ack, failure) -> {
            if (failure != null) {
                log.warn("下发 0x3A FSK 参数后未收到有效应答: 物理 ID=0x{}, 设备编号={}",
                        Long.toHexString(frame.physicalId()), session.deviceNumber(), failure);
            } else {
                session.setLastFskConfig(fskConfig);
                log.info("FSK 参数下发结果: 物理 ID=0x{}, 设备编号={}, result={}, 频率={}MHz, 分机数={}",
                        Long.toHexString(frame.physicalId()), session.deviceNumber(), ack.result(),
                        fskConfig.hostFrequency(), fskConfig.subDeviceIds().size());
            }
        });
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        if (session == null) {
            log.warn("设备连接异常，关闭通道 {}: {}", ctx.channel().remoteAddress(), cause.toString());
        } else {
            log.warn("设备连接异常，关闭通道 {}，物理 ID 0x{}, 设备编号={}: {}",
                    ctx.channel().remoteAddress(),
                    Long.toHexString(Math.max(0, session.physicalId())),
                    session.deviceNumber(), cause.toString());
        }
        ctx.close();
    }
}
