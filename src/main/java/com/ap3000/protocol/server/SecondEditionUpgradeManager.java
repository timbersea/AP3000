package com.ap3000.protocol.server;

import com.ap3000.protocol.command.Command;
import com.ap3000.protocol.command.PayloadCodec;
import com.ap3000.protocol.command.ProtocolDataException;
import com.ap3000.protocol.frame.DnyFrame;
import com.ap3000.protocol.model.UpgradePacket;
import com.ap3000.protocol.model.UpgradeResponse;
import com.ap3000.protocol.second.codec.SecondEditionPayloadCodec;
import io.netty.channel.ChannelId;
import io.netty.util.concurrent.ScheduledFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * E0/E1/E2/F8 firmware transfer for the second-edition protocol.
 * E0-family packets use 200-byte chunks and may append the documented 200-byte checksum
 * packet; F8 uses 256-byte chunks without that checksum packet.
 */
public final class SecondEditionUpgradeManager {

    private static final Logger log = LoggerFactory.getLogger(SecondEditionUpgradeManager.class);

    private static final int E0_CHUNK_SIZE = 200;
    private static final int F8_CHUNK_SIZE = 256;

    private final SecondEditionFirmwareProvider firmwareProvider;
    private final ProtocolServerConfig config;
    private final ConcurrentMap<ChannelId, UpgradeState> upgrades = new ConcurrentHashMap<>();

    public SecondEditionUpgradeManager(SecondEditionFirmwareProvider firmwareProvider,
                                       ProtocolServerConfig config) {
        this.firmwareProvider = firmwareProvider;
        this.config = config;
    }

    private static boolean requestMatches(Command requestCommand, Command upgradeCommand) {
        if (requestCommand == Command.REQUEST_LEGACY_UPGRADE_05) {
            return upgradeCommand == Command.UPGRADE_LEGACY_F8;
        }
        if (requestCommand == Command.UPGRADE_SUB_DEVICE_E0
                || requestCommand == Command.UPGRADE_POWER_BOARD_E1
                || requestCommand == Command.UPGRADE_HOST_E2) {
            return upgradeCommand == Command.UPGRADE_SUB_DEVICE_E0
                    || upgradeCommand == Command.UPGRADE_POWER_BOARD_E1
                    || upgradeCommand == Command.UPGRADE_HOST_E2;
        }
        return false;
    }

    public CompletableFuture<Void> start(DeviceSession session, SecondEditionUpgradeSpec spec) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        session.channel().eventLoop().execute(() -> {
            if (!session.isActive()) {
                future.completeExceptionally(new IOException("device is not connected"));
                return;
            }
            if (upgrades.containsKey(session.channel().id())) {
                future.completeExceptionally(new IllegalStateException("an upgrade is already in progress"));
                return;
            }
            try {
                UpgradeState state = new UpgradeState(session, spec, future);
                upgrades.put(session.channel().id(), state);
                log.info("物理 ID 0x{}, 设备编号={} 开始第二版固件升级：命令 0x{}，{} 字节，{} 包",
                        Long.toHexString(session.physicalId()), session.deviceNumber(),
                        Integer.toHexString(spec.upgradeCommand().code()), spec.image().size(), state.totalPackets);
                state.sendCurrentPacket();
            } catch (RuntimeException e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    /**
     * Handles 0x05 or an empty E0/E1/E2 request from the device.
     */
    public void onRequest(DeviceSession session, Command requestCommand) {
        session.channel().eventLoop().execute(() -> {
            if (!session.isActive()) {
                return;
            }
            UpgradeState active = upgrades.get(session.channel().id());
            if (active != null) {
                if (active.restartMatches(requestCommand)) {
                    active.restartFromFirstPacket();
                    log.info("物理 ID 0x{}, 设备编号={} 通过命令 0x{} 请求从第 1 包重发",
                            Long.toHexString(session.physicalId()), session.deviceNumber(),
                            Integer.toHexString(requestCommand.code()));
                } else {
                    log.warn("物理 ID 0x{}, 设备编号={} 升级进行中（0x{}），收到不匹配的重发请求 0x{}",
                            Long.toHexString(session.physicalId()), session.deviceNumber(),
                            Integer.toHexString(active.spec.upgradeCommand().code()),
                            Integer.toHexString(requestCommand.code()));
                }
                return;
            }
            Optional<SecondEditionUpgradeSpec> spec;
            try {
                spec = firmwareProvider.find(session, requestCommand);
            } catch (RuntimeException e) {
                log.warn("物理 ID 0x{}, 设备编号={} 选择第二版升级固件失败",
                        Long.toHexString(session.physicalId()), session.deviceNumber(), e);
                return;
            }
            if (spec == null || spec.isEmpty()) {
                log.warn("物理 ID 0x{}, 设备编号={} 请求 0x{} 升级，但没有配置第二版升级固件",
                        Long.toHexString(session.physicalId()), session.deviceNumber(),
                        Integer.toHexString(requestCommand.code()));
                return;
            }
            if (!requestMatches(requestCommand, spec.get().upgradeCommand())) {
                log.warn("物理 ID 0x{}, 设备编号={} 请求 0x{}，但配置的升级命令是 0x{}",
                        Long.toHexString(session.physicalId()), session.deviceNumber(),
                        Integer.toHexString(requestCommand.code()),
                        Integer.toHexString(spec.get().upgradeCommand().code()));
                return;
            }
            try {
                UpgradeState state = new UpgradeState(session, spec.get(), new CompletableFuture<>());
                upgrades.put(session.channel().id(), state);
                log.info("物理 ID 0x{}, 设备编号={} 请求第二版升级，使用命令 0x{}，开始发送第 1 包",
                        Long.toHexString(session.physicalId()), session.deviceNumber(),
                        Integer.toHexString(spec.get().upgradeCommand().code()));
                state.sendCurrentPacket();
            } catch (RuntimeException e) {
                log.warn("物理 ID 0x{}, 设备编号={} 无法启动第二版升级",
                        Long.toHexString(session.physicalId()), session.deviceNumber(), e);
            }
        });
    }

    public void onAck(DeviceSession session, DnyFrame frame) {
        UpgradeResponse response;
        try {
            response = PayloadCodec.decodeUpgradeResponse(frame.data());
        } catch (ProtocolDataException e) {
            log.warn("物理 ID 0x{}, 设备编号={} 的第二版升级应答格式错误: {}",
                    Long.toHexString(session.physicalId()), session.deviceNumber(), e.getMessage());
            return;
        }
        UpgradeState state = upgrades.get(session.channel().id());
        if (state == null) {
            log.debug("物理 ID 0x{}, 设备编号={} 收到无匹配升级会话的应答 0x{}",
                    Long.toHexString(session.physicalId()), session.deviceNumber(),
                    Integer.toHexString(frame.command()));
            return;
        }
        if (frame.command() != state.spec.upgradeCommand().code()) {
            log.debug("物理 ID 0x{}, 设备编号={} 的第二版升级应答命令 0x{} 与当前升级命令 0x{} 不匹配",
                    Long.toHexString(session.physicalId()), session.deviceNumber(),
                    Integer.toHexString(frame.command()),
                    Integer.toHexString(state.spec.upgradeCommand().code()));
            return;
        }
        state.onAnswer(response);
    }

    public void onChannelClosed(DeviceSession session) {
        UpgradeState state = upgrades.remove(session.channel().id());
        if (state != null) {
            state.fail(new IOException("device connection closed during firmware upgrade"));
        }
    }

    private enum Kind {
        E0_FAMILY, F8
    }

    private final class UpgradeState {
        private final DeviceSession session;
        private final SecondEditionUpgradeSpec spec;
        private final CompletableFuture<Void> future;
        private final Kind kind;
        private final byte[] firmware;
        private final int chunkSize;
        private final int firmwarePackets;
        private final int totalPackets;
        private final int retryLimit;

        private int currentPacket = 1;
        private int retriesSent;
        private DnyFrame currentFrame;
        private ScheduledFuture<?> timeoutTask;
        private boolean finished;

        private UpgradeState(DeviceSession session, SecondEditionUpgradeSpec spec,
                             CompletableFuture<Void> future) {
            this.session = session;
            this.spec = spec;
            this.future = future;
            this.firmware = spec.image().content();
            this.kind = spec.e0Family() ? Kind.E0_FAMILY : Kind.F8;
            this.chunkSize = kind == Kind.E0_FAMILY ? E0_CHUNK_SIZE : F8_CHUNK_SIZE;
            long count = (firmware.length + (long) chunkSize - 1) / chunkSize;
            if (count < 1 || count > 0xFFFF) {
                throw new IllegalArgumentException("firmware needs an unsupported number of packets: " + count);
            }
            this.firmwarePackets = (int) count;
            long total = count + (spec.includeChecksumPacket() ? 1 : 0);
            if (total > 0xFFFF) {
                throw new IllegalArgumentException("firmware including checksum packet exceeds 65535 packets");
            }
            this.totalPackets = (int) total;
            this.retryLimit = kind == Kind.E0_FAMILY
                    ? config.firmwareRetries() : config.legacyFirmwareRetries();
        }

        private boolean restartMatches(Command requestCommand) {
            if (requestCommand == Command.REQUEST_LEGACY_UPGRADE_05) {
                return kind == Kind.F8;
            }
            if (requestCommand == Command.UPGRADE_SUB_DEVICE_E0
                    || requestCommand == Command.UPGRADE_POWER_BOARD_E1
                    || requestCommand == Command.UPGRADE_HOST_E2) {
                return kind == Kind.E0_FAMILY;
            }
            return false;
        }

        private void restartFromFirstPacket() {
            cancelTimeout();
            currentPacket = 1;
            retriesSent = 0;
            sendCurrentPacket();
        }

        private void sendCurrentPacket() {
            cancelTimeout();
            byte[] data;
            if (currentPacket <= firmwarePackets) {
                byte[] chunk = new byte[chunkSize];
                Arrays.fill(chunk, config.firmwarePadding());
                int offset = (currentPacket - 1) * chunkSize;
                int remaining = Math.min(chunkSize, firmware.length - offset);
                System.arraycopy(firmware, offset, chunk, 0, remaining);
                data = PayloadCodec.encodeUpgradePacket(
                        new UpgradePacket(totalPackets, currentPacket, chunk));
            } else {
                byte[] checksumField = SecondEditionPayloadCodec.buildUpgradeChecksumPacket(
                        firmware, spec.deviceType(), spec.firmwareVersion());
                data = PayloadCodec.encodeUpgradePacket(
                        new UpgradePacket(totalPackets, currentPacket, checksumField));
            }
            int messageId = session.nextMessageId();
            currentFrame = new DnyFrame(session.physicalId(), messageId,
                    spec.upgradeCommand().code(), data);
            session.send(currentFrame);
            log.info("物理 ID 0x{}, 设备编号={} 发送第二版升级包 {}/{}（命令 0x{}，消息 ID 0x{}，{} 字节）",
                    Long.toHexString(session.physicalId()), session.deviceNumber(),
                    currentPacket, totalPackets, Integer.toHexString(spec.upgradeCommand().code()),
                    Integer.toHexString(messageId), data.length);
            scheduleTimeout();
        }

        private void onAnswer(UpgradeResponse response) {
            if (finished) {
                return;
            }
            if (response.currentPacket() < currentPacket) {
                return; // duplicate acknowledgement of an older packet
            }
            if (response.currentPacket() != currentPacket) {
                log.debug("物理 ID 0x{}, 设备编号={} 应答包号 {} 与当前包 {} 不一致",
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
                retriesSent = 0;
                sendCurrentPacket();
                return;
            }
            retryCurrentPacket("设备报告当前包失败");
        }

        private void onTimeout() {
            if (finished) {
                return;
            }
            if (!session.isActive()) {
                fail(new IOException("device connection closed"));
                return;
            }
            retryCurrentPacket("等待应答超时");
        }

        private void retryCurrentPacket(String reason) {
            if (retriesSent >= retryLimit) {
                fail(new TimeoutException("no successful acknowledgement for upgrade packet "
                        + currentPacket + "/" + totalPackets + " (" + reason + ")"));
                return;
            }
            retriesSent++;
            session.send(currentFrame);
            log.warn("物理 ID 0x{}, 设备编号={} 的第二版升级包 {}/{} {}，重发第 {} 次（消息 ID 0x{}）",
                    Long.toHexString(session.physicalId()), session.deviceNumber(),
                    currentPacket, totalPackets, reason, retriesSent,
                    Integer.toHexString(currentFrame.messageId()));
            scheduleTimeout();
        }

        private void scheduleTimeout() {
            cancelTimeout();
            timeoutTask = session.channel().eventLoop().schedule(
                    this::onTimeout, config.firmwareTimeout().toNanos(), TimeUnit.NANOSECONDS);
        }

        private void cancelTimeout() {
            if (timeoutTask != null) {
                timeoutTask.cancel(false);
                timeoutTask = null;
            }
        }

        private void finish() {
            if (finished) {
                return;
            }
            finished = true;
            cancelTimeout();
            upgrades.remove(session.channel().id(), this);
            future.complete(null);
            log.info("物理 ID 0x{}, 设备编号={} 的第二版升级完成，共 {} 包，{} 字节固件",
                    Long.toHexString(session.physicalId()), session.deviceNumber(),
                    totalPackets, firmware.length);
        }

        private void fail(Throwable error) {
            if (finished) {
                return;
            }
            finished = true;
            cancelTimeout();
            upgrades.remove(session.channel().id(), this);
            future.completeExceptionally(error);
            log.warn("物理 ID 0x{}, 设备编号={} 的第二版升级失败，当前包 {}/{}: {}",
                    Long.toHexString(session.physicalId()), session.deviceNumber(),
                    currentPacket, totalPackets, error.getMessage());
        }
    }
}
