package com.ap3000.protocol.server;

import com.ap3000.protocol.command.Command;
import com.ap3000.protocol.command.PayloadCodec;
import com.ap3000.protocol.command.ProtocolDataException;
import com.ap3000.protocol.frame.DnyFrame;
import com.ap3000.protocol.model.UpgradePacket;
import com.ap3000.protocol.model.UpgradeResponse;
import io.netty.channel.ChannelId;
import io.netty.util.concurrent.ScheduledFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Executes the new (0xFA) and legacy (0xF9) firmware transfer state machines.
 * <p>
 * New flow: 0xFA trigger -> host answers with 0xFA result/0000 -> packets 1..N, each
 * acknowledged by the host. Legacy flow: host sends 0x15 -> server acknowledges and sends
 * 0xF9 packets 1..N. Retransmission always reuses the message id of the current command.
 */
public final class FirmwareUpgradeManager {

    private static final Logger log = LoggerFactory.getLogger(FirmwareUpgradeManager.class);

    private static final int NEW_CHUNK_SIZE = 200;
    private static final int LEGACY_CHUNK_SIZE = 256;

    private final FirmwareProvider firmwareProvider;
    private final ProtocolServerConfig config;
    private final ConcurrentMap<ChannelId, UpgradeState> upgrades = new ConcurrentHashMap<>();

    public FirmwareUpgradeManager(FirmwareProvider firmwareProvider, ProtocolServerConfig config) {
        this.firmwareProvider = firmwareProvider;
        this.config = config;
    }

    /**
     * Sends the 0xFA "enter upgrade" command. The returned future completes when the last
     * firmware packet has been acknowledged by the host.
     */
    public CompletableFuture<Void> triggerNewUpgrade(DeviceSession session) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        session.channel().eventLoop().execute(() -> {
            if (!session.isActive()) {
                future.completeExceptionally(new IOException("device is not connected"));
                return;
            }
            ChannelId channelId = session.channel().id();
            if (upgrades.containsKey(channelId)) {
                future.completeExceptionally(new IllegalStateException("an upgrade is already in progress"));
                return;
            }
            FirmwareImage image = loadFirmware(session);
            if (image == null) {
                future.completeExceptionally(new IllegalStateException(
                        "no firmware image is available for physical id 0x"
                                + Long.toHexString(session.physicalId())));
                return;
            }
            try {
                UpgradeState state = new UpgradeState(session, image, UpgradeKind.NEW, future);
                upgrades.put(channelId, state);
                state.sendTrigger();
            } catch (RuntimeException e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    /**
     * Starts the old 0xF9 transfer after the server acknowledged a 0x15 request.
     */
    public void startLegacyUpgrade(DeviceSession session) {
        session.channel().eventLoop().execute(() -> {
            if (!session.isActive()) {
                return;
            }
            ChannelId channelId = session.channel().id();
            if (upgrades.containsKey(channelId)) {
                log.warn("物理 ID 0x{}, 设备编号={} 正在升级，忽略新的 0x15 请求",
                        Long.toHexString(session.physicalId()), session.deviceNumber());
                return;
            }
            FirmwareImage image = loadFirmware(session);
            if (image == null) {
                log.warn("无法为物理 ID 0x{}, 设备编号={} 启动老版本 F9 升级：没有可用固件",
                        Long.toHexString(session.physicalId()), session.deviceNumber());
                return;
            }
            try {
                UpgradeState state = new UpgradeState(session, image, UpgradeKind.LEGACY, new CompletableFuture<>());
                upgrades.put(channelId, state);
                log.info("物理 ID 0x{}, 设备编号={} 请求老版本升级，开始发送 0xF9 数据包",
                        Long.toHexString(session.physicalId()), session.deviceNumber());
                state.startFirstPacket();
            } catch (RuntimeException e) {
                log.warn("物理 ID 0x{}, 设备编号={} 无法启动老版本升级",
                        Long.toHexString(session.physicalId()), session.deviceNumber(), e);
            }
        });
    }

    /**
     * Handles an inbound 0xFA frame (trigger response or packet acknowledgement).
     */
    public void onUpgradeFrame(DeviceSession session, DnyFrame frame) {
        UpgradeResponse response;
        try {
            response = PayloadCodec.decodeUpgradeResponse(frame.data());
        } catch (ProtocolDataException e) {
            log.warn("物理 ID 0x{}, 设备编号={} 的 0xFA 应答格式错误: {}",
                    Long.toHexString(session.physicalId()), session.deviceNumber(), e.getMessage());
            return;
        }

        ChannelId channelId = session.channel().id();
        UpgradeState state = upgrades.get(channelId);

        if (response.isUpgradeRequest()) {
            // "每次收到此命令后都从第一包开始" applies to the device's upgrade request.
            handleUpgradeRequest(session, state, response);
            return;
        }

        if (state == null || state.kind != UpgradeKind.NEW) {
            log.debug("物理 ID 0x{}, 设备编号={} 的 0xFA 数据包应答没有匹配的升级会话，已忽略",
                    Long.toHexString(session.physicalId()), session.deviceNumber());
            return;
        }
        state.onPacketAnswer(response);
    }

    /**
     * Handles an inbound 0xF9 frame (legacy packet acknowledgement).
     */
    public void onLegacyFrame(DeviceSession session, DnyFrame frame) {
        UpgradeResponse response;
        try {
            response = PayloadCodec.decodeUpgradeResponse(frame.data());
        } catch (ProtocolDataException e) {
            log.warn("物理 ID 0x{}, 设备编号={} 的 0xF9 应答格式错误: {}",
                    Long.toHexString(session.physicalId()), session.deviceNumber(), e.getMessage());
            return;
        }
        UpgradeState state = upgrades.get(session.channel().id());
        if (state == null || state.kind != UpgradeKind.LEGACY) {
            log.debug("物理 ID 0x{}, 设备编号={} 的 0xF9 应答没有匹配的升级会话，已忽略",
                    Long.toHexString(session.physicalId()), session.deviceNumber());
            return;
        }
        state.onPacketAnswer(response);
    }

    public void onChannelClosed(DeviceSession session) {
        UpgradeState state = upgrades.remove(session.channel().id());
        if (state != null) {
            state.fail(new IOException("device connection closed during firmware upgrade"));
        }
    }

    private void handleUpgradeRequest(DeviceSession session, UpgradeState existing, UpgradeResponse response) {
        ChannelId channelId = session.channel().id();

        if (existing != null && existing.kind == UpgradeKind.LEGACY) {
            // A 0xFA request replaces a legacy transfer with a new-style transfer.
            existing.fail(new IllegalStateException("new 0xFA request replaced legacy upgrade"));
            existing = null;
        }

        if (response.success()) {
            if (existing != null) {
                existing.cancelTimeout();
                log.info("物理 ID 0x{}, 设备编号={} 请求升级，从第 1 包开始",
                        Long.toHexString(session.physicalId()), session.deviceNumber());
                existing.startFirstPacket();
                return;
            }
            FirmwareImage image = loadFirmware(session);
            if (image == null) {
                log.warn("物理 ID 0x{}, 设备编号={} 请求 0xFA 升级，但没有可用固件",
                        Long.toHexString(session.physicalId()), session.deviceNumber());
                return;
            }
            try {
                UpgradeState state = new UpgradeState(session, image, UpgradeKind.NEW, new CompletableFuture<>());
                upgrades.put(channelId, state);
                log.info("物理 ID 0x{}, 设备编号={} 请求新版本升级，开始从第 1 包发送",
                        Long.toHexString(session.physicalId()), session.deviceNumber());
                state.startFirstPacket();
            } catch (RuntimeException e) {
                log.warn("物理 ID 0x{}, 设备编号={} 无法启动新版本升级",
                        Long.toHexString(session.physicalId()), session.deviceNumber(), e);
            }
            return;
        }

        if (existing != null && existing.kind == UpgradeKind.NEW) {
            existing.onTriggerRejected();
            return;
        }

        // The host rejected or missed a previous trigger and asks the server to send it again.
        FirmwareImage image = loadFirmware(session);
        if (image == null) {
            log.warn("物理 ID 0x{}, 设备编号={} 要求重发 0xFA 触发，但没有可用固件",
                    Long.toHexString(session.physicalId()), session.deviceNumber());
            return;
        }
        try {
            UpgradeState state = new UpgradeState(session, image, UpgradeKind.NEW, new CompletableFuture<>());
            upgrades.put(channelId, state);
            log.info("物理 ID 0x{}, 设备编号={} 要求重发 0xFA 触发（result={}）",
                    Long.toHexString(session.physicalId()), session.deviceNumber(), response.result());
            state.sendTrigger();
        } catch (RuntimeException e) {
            log.warn("物理 ID 0x{}, 设备编号={} 无法重发 0xFA 触发",
                    Long.toHexString(session.physicalId()), session.deviceNumber(), e);
        }
    }

    private FirmwareImage loadFirmware(DeviceSession session) {
        try {
            Optional<FirmwareImage> image = firmwareProvider.find(session.physicalId(), session.lastHeartbeat());
            if (image.isEmpty()) {
                return null;
            }
            return image.get();
        } catch (RuntimeException e) {
            log.warn("为物理 ID 0x{}, 设备编号={} 选择固件时发生异常",
                    Long.toHexString(session.physicalId()), session.deviceNumber(), e);
            return null;
        }
    }

    private enum UpgradeKind {
        NEW, LEGACY
    }

    private enum UpgradePhase {
        WAITING_TRIGGER_ACK, WAITING_PACKET_ACK, FINISHED
    }

    private final class UpgradeState {
        private final DeviceSession session;
        private final byte[] firmware;
        private final UpgradeKind kind;
        private final CompletableFuture<Void> future;
        private final int chunkSize;
        private final int totalPackets;
        private final int packetRetryLimit;

        private UpgradePhase phase = UpgradePhase.WAITING_TRIGGER_ACK;
        private int currentPacket = 1;
        private int packetRetriesSent;
        private int triggerRetriesSent;
        private DnyFrame currentFrame;
        private ScheduledFuture<?> timeoutTask;

        private UpgradeState(DeviceSession session, FirmwareImage image, UpgradeKind kind,
                             CompletableFuture<Void> future) {
            this.session = session;
            this.firmware = image.content();
            this.kind = kind;
            this.future = future;
            this.chunkSize = kind == UpgradeKind.NEW ? NEW_CHUNK_SIZE : LEGACY_CHUNK_SIZE;
            long total = (firmware.length + (long) chunkSize - 1) / chunkSize;
            if (total < 1 || total > 0xFFFF) {
                throw new IllegalArgumentException("firmware needs " + total + " packets; maximum is 65535");
            }
            this.totalPackets = (int) total;
            this.packetRetryLimit = kind == UpgradeKind.NEW
                    ? config.firmwareRetries() : config.legacyFirmwareRetries();
        }

        private void sendTrigger() {
            cancelTimeout();
            phase = UpgradePhase.WAITING_TRIGGER_ACK;
            triggerRetriesSent = 0;
            int messageId = session.nextMessageId();
            currentFrame = new DnyFrame(session.physicalId(), messageId, Command.UPGRADE.code(), new byte[0]);
            session.send(currentFrame);
            log.info("物理 ID 0x{}, 设备编号={} 发送 0xFA 升级触发命令（消息 ID 0x{}）",
                    Long.toHexString(session.physicalId()), session.deviceNumber(), Integer.toHexString(messageId));
            scheduleTimeout(config.commandTimeout().toNanos(), this::onTriggerTimeout);
        }

        private void onTriggerRejected() {
            if (phase == UpgradePhase.FINISHED) {
                return;
            }
            if (phase != UpgradePhase.WAITING_TRIGGER_ACK || currentFrame == null
                    || currentFrame.command() != Command.UPGRADE.code()
                    || currentFrame.data().length != 0) {
                // A late "trigger rejected" message must not turn a data-packet retransmission
                // into a trigger retransmission. The packet timeout still protects progress.
                log.warn("物理 ID 0x{}, 设备编号={} 在阶段 {} 报告 0xFA 触发被拒绝，已忽略",
                        Long.toHexString(session.physicalId()), session.deviceNumber(), phase);
                return;
            }
            cancelTimeout();
            if (triggerRetriesSent >= config.commandRetries()) {
                fail(new TimeoutException("host rejected the 0xFA trigger too many times"));
                return;
            }
            triggerRetriesSent++;
            session.send(currentFrame);
            log.warn("物理 ID 0x{}, 设备编号={} 的 0xFA 触发被拒绝，重发第 {} 次（消息 ID 0x{}）",
                    Long.toHexString(session.physicalId()), session.deviceNumber(), triggerRetriesSent,
                    Integer.toHexString(currentFrame.messageId()));
            scheduleTimeout(config.commandTimeout().toNanos(), this::onTriggerTimeout);
        }

        private void onTriggerTimeout() {
            if (phase != UpgradePhase.WAITING_TRIGGER_ACK) {
                return;
            }
            if (!session.isActive()) {
                fail(new IOException("device connection closed"));
                return;
            }
            if (triggerRetriesSent >= config.commandRetries()) {
                fail(new TimeoutException("no answer to 0xFA trigger"));
                return;
            }
            triggerRetriesSent++;
            session.send(currentFrame);
            log.warn("物理 ID 0x{}, 设备编号={} 的 0xFA 触发超时，重发第 {} 次（消息 ID 0x{}）",
                    Long.toHexString(session.physicalId()), session.deviceNumber(), triggerRetriesSent,
                    Integer.toHexString(currentFrame.messageId()));
            scheduleTimeout(config.commandTimeout().toNanos(), this::onTriggerTimeout);
        }

        private void startFirstPacket() {
            cancelTimeout();
            currentPacket = 1;
            packetRetriesSent = 0;
            sendCurrentPacket();
        }

        private void sendCurrentPacket() {
            cancelTimeout();
            phase = UpgradePhase.WAITING_PACKET_ACK;
            int messageId = session.nextMessageId();
            byte[] chunk = new byte[chunkSize];
            Arrays.fill(chunk, config.firmwarePadding());
            int offset = (currentPacket - 1) * chunkSize;
            int remaining = Math.min(chunkSize, firmware.length - offset);
            System.arraycopy(firmware, offset, chunk, 0, remaining);
            byte[] data = PayloadCodec.encodeUpgradePacket(
                    new UpgradePacket(totalPackets, currentPacket, chunk));
            int commandCode = kind == UpgradeKind.NEW
                    ? Command.UPGRADE.code() : Command.LEGACY_UPGRADE_DATA.code();
            currentFrame = new DnyFrame(session.physicalId(), messageId, commandCode, data);
            session.send(currentFrame);
            log.info("物理 ID 0x{}, 设备编号={} 发送升级包 {}/{}（命令 0x{}，消息 ID 0x{}，{} 字节）",
                    Long.toHexString(session.physicalId()), session.deviceNumber(),
                    currentPacket, totalPackets,
                    Integer.toHexString(commandCode), Integer.toHexString(messageId), data.length);
            scheduleTimeout(config.firmwareTimeout().toNanos(), this::onPacketTimeout);
        }

        private void onPacketAnswer(UpgradeResponse response) {
            if (phase != UpgradePhase.WAITING_PACKET_ACK) {
                log.debug("物理 ID 0x{}, 设备编号={} 的升级包应答出现在阶段 {}，已忽略",
                        Long.toHexString(session.physicalId()), session.deviceNumber(), phase);
                return;
            }
            if (currentFrame.command() != (kind == UpgradeKind.NEW
                    ? Command.UPGRADE.code() : Command.LEGACY_UPGRADE_DATA.code())) {
                return;
            }
            if (response.currentPacket() < currentPacket) {
                // Duplicate acknowledgement of an older packet.
                return;
            }
            if (response.currentPacket() != currentPacket) {
                log.debug("物理 ID 0x{}, 设备编号={} 应答的包号 {} 与当前包 {} 不一致，继续等待/重发",
                        Long.toHexString(session.physicalId()), session.deviceNumber(),
                        response.currentPacket(), currentPacket);
                return;
            }
            cancelTimeout();
            if (response.success()) {
                if (currentPacket == totalPackets) {
                    finish();
                    return;
                }
                currentPacket++;
                packetRetriesSent = 0;
                sendCurrentPacket();
                return;
            }

            if (packetRetriesSent >= packetRetryLimit) {
                fail(new IllegalStateException("host reported packet " + currentPacket + " failed"));
                return;
            }
            packetRetriesSent++;
            session.send(currentFrame);
            log.warn("物理 ID 0x{}, 设备编号={} 报告升级包 {}/{} 失败，重发第 {} 次（消息 ID 0x{}）",
                    Long.toHexString(session.physicalId()), session.deviceNumber(),
                    currentPacket, totalPackets, packetRetriesSent,
                    Integer.toHexString(currentFrame.messageId()));
            scheduleTimeout(config.firmwareTimeout().toNanos(), this::onPacketTimeout);
        }

        private void onPacketTimeout() {
            if (phase != UpgradePhase.WAITING_PACKET_ACK) {
                return;
            }
            if (!session.isActive()) {
                fail(new IOException("device connection closed"));
                return;
            }
            if (packetRetriesSent >= packetRetryLimit) {
                fail(new TimeoutException("no acknowledgement for upgrade packet "
                        + currentPacket + "/" + totalPackets));
                return;
            }
            packetRetriesSent++;
            session.send(currentFrame);
            log.warn("物理 ID 0x{}, 设备编号={} 的升级包 {}/{} 应答超时，重发第 {} 次（消息 ID 0x{}）",
                    Long.toHexString(session.physicalId()), session.deviceNumber(),
                    currentPacket, totalPackets, packetRetriesSent,
                    Integer.toHexString(currentFrame.messageId()));
            scheduleTimeout(config.firmwareTimeout().toNanos(), this::onPacketTimeout);
        }

        private void finish() {
            if (phase == UpgradePhase.FINISHED) {
                return;
            }
            phase = UpgradePhase.FINISHED;
            cancelTimeout();
            upgrades.remove(session.channel().id(), this);
            future.complete(null);
            log.info("物理 ID 0x{}, 设备编号={} 的升级完成，共 {} 包，{} 字节固件",
                    Long.toHexString(session.physicalId()), session.deviceNumber(),
                    totalPackets, firmware.length);
        }

        private void fail(Throwable failure) {
            if (phase == UpgradePhase.FINISHED) {
                return;
            }
            phase = UpgradePhase.FINISHED;
            cancelTimeout();
            upgrades.remove(session.channel().id(), this);
            future.completeExceptionally(failure);
            log.warn("物理 ID 0x{}, 设备编号={} 的升级失败，当前包 {}/{}: {}",
                    Long.toHexString(session.physicalId()), session.deviceNumber(),
                    currentPacket, totalPackets, failure.getMessage());
        }

        private void scheduleTimeout(long delayNanos, Runnable action) {
            cancelTimeout();
            timeoutTask = session.channel().eventLoop().schedule(action, delayNanos, TimeUnit.NANOSECONDS);
        }

        private void cancelTimeout() {
            if (timeoutTask != null) {
                timeoutTask.cancel(false);
                timeoutTask = null;
            }
        }
    }
}
