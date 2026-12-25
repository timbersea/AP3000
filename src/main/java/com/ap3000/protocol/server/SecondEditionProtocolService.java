package com.ap3000.protocol.server;

import com.ap3000.protocol.command.Command;
import com.ap3000.protocol.command.PayloadCodec;
import com.ap3000.protocol.command.PayloadWriter;
import com.ap3000.protocol.command.ProtocolDataException;
import com.ap3000.protocol.frame.DnyFrame;
import com.ap3000.protocol.model.CommandAck;
import com.ap3000.protocol.second.codec.SecondEditionPayloadCodec;
import com.ap3000.protocol.second.model.AlarmPush42;
import com.ap3000.protocol.second.model.CabinetHeartbeat41;
import com.ap3000.protocol.second.model.CabinetStopAck72;
import com.ap3000.protocol.second.model.CardParams86;
import com.ap3000.protocol.second.model.CardSwipe02;
import com.ap3000.protocol.second.model.CardSwipeResponse;
import com.ap3000.protocol.second.model.ChargeCommand;
import com.ap3000.protocol.second.model.ChargeCommandAck;
import com.ap3000.protocol.second.model.ChargeComplete43;
import com.ap3000.protocol.second.model.DeviceHeartbeat01;
import com.ap3000.protocol.second.model.DeviceHeartbeat21;
import com.ap3000.protocol.second.model.DeviceRegistration20;
import com.ap3000.protocol.second.model.EepromReadResponse8B;
import com.ap3000.protocol.second.model.MaxChargeParams85;
import com.ap3000.protocol.second.model.ModifyCharge8A;
import com.ap3000.protocol.second.model.OrderConfirm04;
import com.ap3000.protocol.second.model.OrderNumber;
import com.ap3000.protocol.second.model.PortPush44;
import com.ap3000.protocol.second.model.PowerHeartbeat06;
import com.ap3000.protocol.second.model.QrCodeConfig8E;
import com.ap3000.protocol.second.model.RuntimeParams11;
import com.ap3000.protocol.second.model.RuntimeParams12;
import com.ap3000.protocol.second.model.Settlement03;
import com.ap3000.protocol.second.model.VoiceCommand89;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/**
 * Handles every second-edition command on a shared DNY connection. Direct responses
 * (heartbeats, time sync, card swipe, settlement, order confirmation) are generated here;
 * server-originated commands use the shared pending-request manager.
 */
public final class SecondEditionProtocolService {

    private static final Logger log = LoggerFactory.getLogger(SecondEditionProtocolService.class);

    private final ProtocolServerConfig config;
    private final PendingRequestManager pendingRequests;
    private final CardSwipeHandler cardSwipeHandler;
    private final SecondEditionUpgradeManager upgradeManager;

    public SecondEditionProtocolService(ProtocolServerConfig config,
                                        PendingRequestManager pendingRequests,
                                        CardSwipeHandler cardSwipeHandler,
                                        SecondEditionUpgradeManager upgradeManager) {
        this.config = config;
        this.pendingRequests = pendingRequests;
        this.cardSwipeHandler = cardSwipeHandler;
        this.upgradeManager = upgradeManager;
    }

    public void handle(DeviceSession session, DnyFrame frame) {
        Command command;
        try {
            command = Command.fromCode(frame.command()).orElseThrow(
                    () -> new ProtocolDataException("unknown second-edition command 0x"
                            + Integer.toHexString(frame.command())));
        } catch (ProtocolDataException e) {
            log.warn("物理 ID 0x{}, 设备编号={} 的第二版命令无法识别: {}",
                    Long.toHexString(frame.physicalId()), session.deviceNumber(), e.getMessage());
            return;
        }

        try {
            switch (command) {
                case DEVICE_HEARTBEAT_01 -> handleHeartbeat01(session, frame);
                case CARD_SWIPE_02 -> handleCardSwipe(session, frame);
                case SETTLEMENT_03 -> handleSettlement03(session, frame);
                case ORDER_CONFIRM_04 -> handleOrderConfirm04(session, frame);
                case REQUEST_LEGACY_UPGRADE_05 -> handleUpgradeRequest(session, command, frame);
                case POWER_HEARTBEAT_06 -> handlePowerHeartbeat06(session, frame);
                case SUB_DEVICE_TEST_09, SUB_DEVICE_SET_SERVER_ADDRESS_0A ->
                        log.debug("物理 ID 0x{}, 设备编号={} 发送只需分机处理的命令 0x{}，服务器忽略",
                                Long.toHexString(frame.physicalId()), session.deviceNumber(),
                                Integer.toHexString(frame.command()));
                case DEVICE_REGISTER_20 -> handleRegistration20(session, frame);
                case DEVICE_HEARTBEAT_21 -> handleHeartbeat21(session, frame);
                case GET_SERVER_TIME_22 -> handleTime22(session, frame);
                case CABINET_HEARTBEAT_41 -> handleCabinetHeartbeat41(session, frame);
                case ALARM_PUSH_42 -> handleAlarmPush42(session, frame);
                case CHARGE_COMPLETE_43 -> handleChargeComplete43(session, frame);
                case PORT_PUSH_44 -> handlePortPush44(session, frame);
                case QUERY_DEVICE_STATUS_81 -> log.debug("服务器未主动查询时收到 0x81，忽略");
                case UPGRADE_SUB_DEVICE_E0, UPGRADE_POWER_BOARD_E1, UPGRADE_HOST_E2,
                     UPGRADE_LEGACY_F8 -> handleUpgradeFrame(session, command, frame);
                case CHARGE_CONTROL_82, SET_RUNTIME_PARAMS_11_83, SET_RUNTIME_PARAMS_12_84,
                     SET_MAX_CHARGE_85, SET_CARD_PARAMS_86, RESET_DEVICE_87, CLEAR_MEMORY_88,
                     PLAY_VOICE_89, MODIFY_CHARGE_8A, READ_EEPROM_8B, WRITE_EEPROM_8C,
                     SET_WORK_MODE_8D, SET_QR_CODE_8E, SET_TC_MODE_8F,
                     QUERY_RUNTIME_PARAMS_11_90, QUERY_RUNTIME_PARAMS_12_91,
                     QUERY_RUNTIME_PARAMS_2_92, QUERY_CARD_PARAMS_93,
                     QUERY_FREE_CHARGE_94, TEMPORARY_QR_95, LOCATE_DEVICE_96,
                     CABINET_STOP_72 -> {
                    if (!pendingRequests.complete(frame.physicalId(), frame.messageId(), frame)) {
                        log.debug("收到无等待请求的第二版应答 0x{}，忽略",
                                Integer.toHexString(frame.command()));
                    }
                }
                default -> log.warn("第二版处理器收到未覆盖的命令 0x{}", Integer.toHexString(frame.command()));
            }
        } catch (ProtocolDataException | IllegalArgumentException e) {
            log.warn("物理 ID 0x{}, 设备编号={} 的第二版命令 0x{} 数据格式错误: {}",
                    Long.toHexString(frame.physicalId()), session.deviceNumber(),
                    Integer.toHexString(frame.command()), e.getMessage());
        }
    }

    private void handleHeartbeat01(DeviceSession session, DnyFrame frame) {
        DeviceHeartbeat01 heartbeat = SecondEditionPayloadCodec.decodeDeviceHeartbeat01(frame.data());
        session.setLastDeviceHeartbeat01(heartbeat);
        log.info("第二版旧心跳: 物理 ID=0x{}, 设备编号={}, 固件={}, 电压={}V, 端口数={}, 设备类型=0x{}, 信号={}, 虚拟ID={}",
                Long.toHexString(frame.physicalId()), session.deviceNumber(),
                heartbeat.firmwareVersion(), heartbeat.voltage() / 10.0,
                heartbeat.portCount(), Integer.toHexString(heartbeat.deviceType()),
                heartbeat.signalStrength(), heartbeat.virtualId());
        replyAck(session, frame, Command.DEVICE_HEARTBEAT_01, 0);
    }

    private void handleRegistration20(DeviceSession session, DnyFrame frame) {
        DeviceRegistration20 registration = SecondEditionPayloadCodec.decodeDeviceRegistration20(frame.data());
        session.setLastDeviceRegistration20(registration);
        log.info("设备注册: 物理 ID=0x{}, 设备编号={}, 固件={}, 端口数={}, 虚拟ID={}, 设备类型=0x{}, 工作模式=0x{}, 电源板={}",
                Long.toHexString(frame.physicalId()), session.deviceNumber(),
                registration.firmwareVersion(), registration.portCount(),
                registration.virtualId(), Integer.toHexString(registration.deviceType()),
                Integer.toHexString(registration.workMode()), registration.powerBoardVersion());
        replyAck(session, frame, Command.DEVICE_REGISTER_20, 0);
    }

    private void handleHeartbeat21(DeviceSession session, DnyFrame frame) {
        DeviceHeartbeat21 heartbeat = SecondEditionPayloadCodec.decodeDeviceHeartbeat21(frame.data());
        session.setLastDeviceHeartbeat21(heartbeat);
        log.info("设备心跳: 物理 ID=0x{}, 设备编号={}, 电压={}V, 端口数={}, 信号={}",
                Long.toHexString(frame.physicalId()), session.deviceNumber(),
                heartbeat.voltage() / 10.0, heartbeat.portCount(), heartbeat.signalStrength());
        replyAck(session, frame, Command.DEVICE_HEARTBEAT_21, 0);
    }

    private void handleTime22(DeviceSession session, DnyFrame frame) {
        if (frame.data().length != 0) {
            throw new ProtocolDataException("0x22 request must not carry data");
        }
        long epochSeconds = config.clock().instant().getEpochSecond();
        reply(session, frame, Command.GET_SERVER_TIME_22, PayloadCodec.encodeTimeSync(epochSeconds));
    }

    private void handleCardSwipe(DeviceSession session, DnyFrame frame) {
        CardSwipe02 swipe = SecondEditionPayloadCodec.decodeCardSwipe02(frame.data());
        session.setLastCardSwipe02(swipe);
        CardSwipeResponse response;
        try {
            response = cardSwipeHandler.handle(session, swipe);
        } catch (RuntimeException e) {
            log.warn("物理 ID 0x{}, 设备编号={} 的刷卡授权处理异常，按拒绝处理",
                    Long.toHexString(frame.physicalId()), session.deviceNumber(), e);
            response = CardSwipeResponse.deny(swipe);
        }
        if (response == null) {
            response = CardSwipeResponse.deny(swipe);
        }
        // The card id and port in the answer must refer to the same card/port as the request.
        response = new CardSwipeResponse(swipe.cardId(), response.accountStatus(), response.feeMode(),
                response.balanceOrValidity(), swipe.port());
        reply(session, frame, Command.CARD_SWIPE_02,
                SecondEditionPayloadCodec.encodeCardSwipeResponse(response));
        log.info("刷卡请求: 物理 ID=0x{}, 设备编号={}, 卡号=0x{}, 类型={}, 端口={}, 授权状态={}, 费率={}",
                Long.toHexString(frame.physicalId()), session.deviceNumber(), Long.toHexString(swipe.cardId()),
                swipe.cardKind(), swipe.port(), response.accountStatus(), response.feeMode());
    }

    private void handleSettlement03(DeviceSession session, DnyFrame frame) {
        Settlement03 settlement = SecondEditionPayloadCodec.decodeSettlement03(frame.data());
        session.setLastSettlement03(settlement);
        log.info("结算上传: 物理 ID=0x{}, 设备编号={}, 端口={}, 时长={}, 电量={}kWh, 停止原因={}, 订单={}",
                Long.toHexString(frame.physicalId()), session.deviceNumber(),
                settlement.port(), settlement.chargeDuration(),
                settlement.energyKwh(), settlement.stopReason(), settlement.orderNumber());
        replyAck(session, frame, Command.SETTLEMENT_03, 0);
    }

    private void handleOrderConfirm04(DeviceSession session, DnyFrame frame) {
        OrderConfirm04 confirm = SecondEditionPayloadCodec.decodeOrderConfirm04(frame.data());
        session.setLastOrderConfirm04(confirm);
        log.info("订单确认: 物理 ID=0x{}, 设备编号={}, 端口={}, 订单={}",
                Long.toHexString(frame.physicalId()), session.deviceNumber(),
                confirm.port(), confirm.orderNumber());
        byte[] data = new PayloadWriter().u8(confirm.port()).u8(0).toByteArray();
        reply(session, frame, Command.ORDER_CONFIRM_04, data);
    }

    private void handlePowerHeartbeat06(DeviceSession session, DnyFrame frame) {
        PowerHeartbeat06 heartbeat = SecondEditionPayloadCodec.decodePowerHeartbeat06(frame.data());
        session.setLastPowerHeartbeat06(heartbeat);
        log.info("充电功率心跳: 物理 ID=0x{}, 设备编号={}, 端口={}, 状态={}, 功率={}W, 累计电量={}kWh",
                Long.toHexString(frame.physicalId()), session.deviceNumber(),
                heartbeat.port(), heartbeat.portStatus(),
                heartbeat.realtimePower() / 10.0, heartbeat.cumulativeEnergyKwh());
    }

    private void handleCabinetHeartbeat41(DeviceSession session, DnyFrame frame) {
        CabinetHeartbeat41 heartbeat = SecondEditionPayloadCodec.decodeCabinetHeartbeat41(frame.data());
        session.setLastCabinetHeartbeat41(heartbeat);
        log.info("充电柜心跳: 物理 ID=0x{}, 设备编号={}, 端口数={}, 门状态=0x{}, 风扇状态=0x{}",
                Long.toHexString(frame.physicalId()), session.deviceNumber(),
                heartbeat.portCount(), Long.toHexString(heartbeat.doorStatus()),
                Long.toHexString(heartbeat.fanStatus()));
    }

    private void handleAlarmPush42(DeviceSession session, DnyFrame frame) {
        AlarmPush42 push = SecondEditionPayloadCodec.decodeAlarmPush42(frame.data());
        session.setLastAlarmPush42(push);
        log.warn("设备报警推送: 物理 ID=0x{}, 设备编号={}, 类型={}",
                Long.toHexString(frame.physicalId()), session.deviceNumber(), push.pushType());
    }

    private void handleChargeComplete43(DeviceSession session, DnyFrame frame) {
        ChargeComplete43 complete = SecondEditionPayloadCodec.decodeChargeComplete43(frame.data());
        session.setLastChargeComplete43(complete);
        log.info("充电完成通知: 物理 ID=0x{}, 设备编号={}, 端口={}, 时长={}, 电量={}kWh, 订单={}",
                Long.toHexString(frame.physicalId()), session.deviceNumber(),
                complete.port(), complete.chargeDuration(), complete.energyKwh(), complete.orderNumber());
    }

    private void handlePortPush44(DeviceSession session, DnyFrame frame) {
        PortPush44 push = SecondEditionPayloadCodec.decodePortPush44(frame.data());
        session.setLastPortPush44(push);
        log.info("端口推送: 物理 ID=0x{}, 设备编号={}, 类型={}, 端口={}, 订单={}",
                Long.toHexString(frame.physicalId()), session.deviceNumber(),
                push.pushType(), push.port(), push.orderNumber());
    }

    private void handleUpgradeFrame(DeviceSession session, Command command, DnyFrame frame) {
        if (frame.data().length == 3) {
            upgradeManager.onAck(session, frame);
        } else if (frame.data().length == 0) {
            if (command == Command.UPGRADE_LEGACY_F8) {
                log.debug("收到空 F8 请求，升级请求应使用 0x05");
                return;
            }
            upgradeManager.onRequest(session, command);
        } else {
            log.warn("物理 ID 0x{}, 设备编号={} 的升级命令 0x{} 带有异常数据长度 {}",
                    Long.toHexString(frame.physicalId()), session.deviceNumber(),
                    Integer.toHexString(frame.command()), frame.data().length);
        }
    }

    private void handleUpgradeRequest(DeviceSession session, Command command, DnyFrame frame) {
        if (frame.data().length != 0) {
            throw new ProtocolDataException("0x05 upgrade request must not carry data");
        }
        upgradeManager.onRequest(session, command);
    }

    public void onChannelClosed(DeviceSession session) {
        upgradeManager.onChannelClosed(session);
    }

    // ------------------------------------------------------------------ server-originated commands

    public CompletableFuture<CommandAck> setRuntimeParams11(DeviceSession session, RuntimeParams11 params) {
        return pendingRequests.send(session, Command.SET_RUNTIME_PARAMS_11_83,
                        SecondEditionPayloadCodec.encodeRuntimeParams11(params))
                .thenApply(ack -> {
                    if (ack.success()) {
                        session.setSecondEditionHeartbeatInterval(Duration.ofSeconds(params.heartbeatInterval()));
                    }
                    return ack;
                });
    }

    public CompletableFuture<CommandAck> setRuntimeParams12(DeviceSession session, RuntimeParams12 params) {
        return pendingRequests.send(session, Command.SET_RUNTIME_PARAMS_12_84,
                SecondEditionPayloadCodec.encodeRuntimeParams12(params));
    }

    public CompletableFuture<CommandAck> setMaxChargeParams(DeviceSession session, MaxChargeParams85 params) {
        return pendingRequests.send(session, Command.SET_MAX_CHARGE_85,
                SecondEditionPayloadCodec.encodeMaxChargeParams85(params));
    }

    public CompletableFuture<CommandAck> setCardParams(DeviceSession session, CardParams86 params) {
        return pendingRequests.send(session, Command.SET_CARD_PARAMS_86,
                SecondEditionPayloadCodec.encodeCardParams86(params));
    }

    public CompletableFuture<CommandAck> resetDevice(DeviceSession session) {
        return pendingRequests.send(session, Command.RESET_DEVICE_87, new byte[0]);
    }

    public CompletableFuture<CommandAck> clearMemory(DeviceSession session) {
        return pendingRequests.send(session, Command.CLEAR_MEMORY_88, new byte[0]);
    }

    public CompletableFuture<CommandAck> playVoice(DeviceSession session, VoiceCommand89 command) {
        return pendingRequests.send(session, Command.PLAY_VOICE_89,
                SecondEditionPayloadCodec.encodeVoiceCommand89(command));
    }

    public CompletableFuture<CommandAck> modifyCharge(DeviceSession session, ModifyCharge8A command) {
        return pendingRequests.send(session, Command.MODIFY_CHARGE_8A,
                SecondEditionPayloadCodec.encodeModifyCharge8A(command));
    }

    public CompletableFuture<CommandAck> writeEeprom(DeviceSession session, int address, byte[] value) {
        return pendingRequests.send(session, Command.WRITE_EEPROM_8C,
                SecondEditionPayloadCodec.encodeWriteEeprom8C(address, value));
    }

    public CompletableFuture<CommandAck> setWorkMode(DeviceSession session, int workMode) {
        return pendingRequests.send(session, Command.SET_WORK_MODE_8D,
                SecondEditionPayloadCodec.encodeSingleByte(workMode));
    }

    public CompletableFuture<CommandAck> setQrCode(DeviceSession session, QrCodeConfig8E config) {
        return pendingRequests.send(session, Command.SET_QR_CODE_8E,
                SecondEditionPayloadCodec.encodeQrCodeConfig8E(config));
    }

    public CompletableFuture<CommandAck> setTcMode(DeviceSession session, int mode) {
        return pendingRequests.send(session, Command.SET_TC_MODE_8F,
                SecondEditionPayloadCodec.encodeSingleByte(mode));
    }

    public CompletableFuture<CommandAck> sendTemporaryQr(DeviceSession session, byte[] content) {
        return pendingRequests.send(session, Command.TEMPORARY_QR_95,
                SecondEditionPayloadCodec.encodeTemporaryQr95(content));
    }

    public CompletableFuture<CommandAck> locateDevice(DeviceSession session, int seconds) {
        return pendingRequests.send(session, Command.LOCATE_DEVICE_96,
                SecondEditionPayloadCodec.encodeLocateDevice96(seconds));
    }

    public CompletableFuture<ChargeCommandAck> charge(DeviceSession session, ChargeCommand command) {
        return pendingRequests.sendPayload(session, Command.CHARGE_CONTROL_82,
                        SecondEditionPayloadCodec.encodeChargeCommand82(command))
                .thenApply(SecondEditionPayloadCodec::decodeChargeCommandAck82);
    }

    public CompletableFuture<EepromReadResponse8B> readEeprom(DeviceSession session, int address, int length) {
        return pendingRequests.sendPayload(session, Command.READ_EEPROM_8B,
                        SecondEditionPayloadCodec.encodeReadEeprom8B(address, length))
                .thenApply(SecondEditionPayloadCodec::decodeEepromReadResponse8B);
    }

    public CompletableFuture<CabinetStopAck72> stopCabinetCharge(DeviceSession session, int port,
                                                                 OrderNumber orderNumber) {
        return pendingRequests.sendPayload(session, Command.CABINET_STOP_72,
                        SecondEditionPayloadCodec.encodeCabinetStop72(port, orderNumber))
                .thenApply(SecondEditionPayloadCodec::decodeCabinetStopAck72);
    }

    public CompletableFuture<RuntimeParams11> queryRuntimeParams11(DeviceSession session) {
        return pendingRequests.sendPayload(session, Command.QUERY_RUNTIME_PARAMS_11_90, new byte[0])
                .thenApply(SecondEditionPayloadCodec::decodeRuntimeParams11)
                .thenApply(params -> {
                    session.setSecondEditionHeartbeatInterval(Duration.ofSeconds(params.heartbeatInterval()));
                    return params;
                });
    }

    public CompletableFuture<RuntimeParams12> queryRuntimeParams12(DeviceSession session) {
        return pendingRequests.sendPayload(session, Command.QUERY_RUNTIME_PARAMS_12_91, new byte[0])
                .thenApply(SecondEditionPayloadCodec::decodeRuntimeParams12);
    }

    public CompletableFuture<byte[]> queryRuntimeParams2(DeviceSession session) {
        return pendingRequests.sendPayload(session, Command.QUERY_RUNTIME_PARAMS_2_92, new byte[0])
                .thenApply(SecondEditionPayloadCodec::decodeRaw);
    }

    public CompletableFuture<CardParams86> queryCardParams(DeviceSession session) {
        return pendingRequests.sendPayload(session, Command.QUERY_CARD_PARAMS_93, new byte[0])
                .thenApply(SecondEditionPayloadCodec::decodeCardParams86);
    }

    public CompletableFuture<byte[]> queryFreeChargeParams(DeviceSession session) {
        return pendingRequests.sendPayload(session, Command.QUERY_FREE_CHARGE_94, new byte[0])
                .thenApply(SecondEditionPayloadCodec::decodeRaw);
    }

    public void queryDeviceStatus(DeviceSession session) {
        session.send(new DnyFrame(session.physicalId(), session.nextMessageId(),
                Command.QUERY_DEVICE_STATUS_81.code(), new byte[0]));
    }

    public CompletableFuture<Void> startUpgrade(DeviceSession session, SecondEditionUpgradeSpec spec) {
        return upgradeManager.start(session, spec);
    }

    // ------------------------------------------------------------------ helpers

    private void replyAck(DeviceSession session, DnyFrame request, Command command, int result) {
        reply(session, request, command, PayloadCodec.encodeCommandAck(result));
    }

    private void reply(DeviceSession session, DnyFrame request, Command command, byte[] data) {
        session.send(new DnyFrame(request.physicalId(), request.messageId(), command.code(), data));
    }
}
