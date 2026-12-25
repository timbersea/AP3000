package com.ap3000.protocol.server;

import com.ap3000.protocol.frame.DnyFrame;
import com.ap3000.protocol.model.DeviceIdentity;
import com.ap3000.protocol.model.DeviceVersionUpload;
import com.ap3000.protocol.model.FskHostConfig;
import com.ap3000.protocol.model.HostHeartbeat;
import com.ap3000.protocol.model.HostStatusReport;
import com.ap3000.protocol.second.model.AlarmPush42;
import com.ap3000.protocol.second.model.CabinetHeartbeat41;
import com.ap3000.protocol.second.model.CardSwipe02;
import com.ap3000.protocol.second.model.ChargeComplete43;
import com.ap3000.protocol.second.model.DeviceHeartbeat01;
import com.ap3000.protocol.second.model.DeviceHeartbeat21;
import com.ap3000.protocol.second.model.DeviceRegistration20;
import com.ap3000.protocol.second.model.OrderConfirm04;
import com.ap3000.protocol.second.model.PortPush44;
import com.ap3000.protocol.second.model.PowerHeartbeat06;
import com.ap3000.protocol.second.model.Settlement03;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.util.concurrent.ScheduledFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * State of one TCP connection. All outbound commands go through {@link #send(DnyFrame)} so
 * that commands to the same host are separated by the protocol's 0.5 second gap.
 */
public final class DeviceSession {

    private static final Logger log = LoggerFactory.getLogger(DeviceSession.class);

    private final Channel channel;
    private final long sendIntervalNanos;
    private final HeartbeatPolicy heartbeatPolicy;
    private final AtomicInteger messageIdSequence =
            new AtomicInteger(ThreadLocalRandom.current().nextInt(0x10000));
    private final AtomicLong lastSeenNanos = new AtomicLong(System.nanoTime());

    private volatile String iccid;
    private volatile long physicalId = -1;
    private volatile DeviceIdentity deviceIdentity;
    private volatile HostHeartbeat lastHeartbeat;
    private volatile HostStatusReport lastStatusReport;
    private volatile DeviceVersionUpload lastDeviceVersionUpload;
    private volatile FskHostConfig lastFskConfig;

    private volatile DeviceHeartbeat01 lastDeviceHeartbeat01;
    private volatile DeviceRegistration20 lastDeviceRegistration20;
    private volatile DeviceHeartbeat21 lastDeviceHeartbeat21;
    private volatile CardSwipe02 lastCardSwipe02;
    private volatile Settlement03 lastSettlement03;
    private volatile OrderConfirm04 lastOrderConfirm04;
    private volatile PowerHeartbeat06 lastPowerHeartbeat06;
    private volatile CabinetHeartbeat41 lastCabinetHeartbeat41;
    private volatile AlarmPush42 lastAlarmPush42;
    private volatile ChargeComplete43 lastChargeComplete43;
    private volatile PortPush44 lastPortPush44;

    /**
     * Only touched on the channel event loop.
     */
    private long nextSendSlotNanos = System.nanoTime();

    private volatile long lastHeartbeatNanos = System.nanoTime();
    private volatile HeartbeatEdition heartbeatEdition;
    private volatile Duration secondEditionHeartbeatInterval;
    private volatile boolean heartbeatTimedOut;
    /**
     * Only touched on the channel event loop.
     */
    private ScheduledFuture<?> heartbeatTimeoutTask;

    DeviceSession(Channel channel, long sendIntervalNanos, HeartbeatPolicy heartbeatPolicy) {
        this.channel = channel;
        this.sendIntervalNanos = sendIntervalNanos;
        this.heartbeatPolicy = Objects.requireNonNull(heartbeatPolicy, "heartbeatPolicy");
        this.secondEditionHeartbeatInterval = heartbeatPolicy.secondEditionInterval();
        rescheduleHeartbeatTimeout();
    }

    public Channel channel() {
        return channel;
    }

    public boolean isActive() {
        return channel.isActive();
    }

    public long physicalId() {
        return physicalId;
    }

    public void assignPhysicalId(long physicalId) {
        this.physicalId = physicalId;
        this.deviceIdentity = DeviceIdentity.fromPhysicalId(physicalId);
    }

    public DeviceIdentity deviceIdentity() {
        return deviceIdentity;
    }

    /**
     * 24-bit QR device number, or {@code -1} before the first physical id is known.
     */
    public int deviceNumber() {
        DeviceIdentity identity = deviceIdentity;
        return identity == null ? -1 : identity.deviceNumber();
    }

    public String iccid() {
        return iccid;
    }

    public void setIccid(String iccid) {
        this.iccid = iccid;
    }

    public HostHeartbeat lastHeartbeat() {
        return lastHeartbeat;
    }

    public void setLastHeartbeat(HostHeartbeat lastHeartbeat) {
        this.lastHeartbeat = lastHeartbeat;
    }

    public HostStatusReport lastStatusReport() {
        return lastStatusReport;
    }

    public void setLastStatusReport(HostStatusReport lastStatusReport) {
        this.lastStatusReport = lastStatusReport;
    }

    public DeviceVersionUpload lastDeviceVersionUpload() {
        return lastDeviceVersionUpload;
    }

    public void setLastDeviceVersionUpload(DeviceVersionUpload lastDeviceVersionUpload) {
        this.lastDeviceVersionUpload = lastDeviceVersionUpload;
    }

    public FskHostConfig lastFskConfig() {
        return lastFskConfig;
    }

    public void setLastFskConfig(FskHostConfig lastFskConfig) {
        this.lastFskConfig = lastFskConfig;
    }

    public DeviceHeartbeat01 lastDeviceHeartbeat01() {
        return lastDeviceHeartbeat01;
    }

    public void setLastDeviceHeartbeat01(DeviceHeartbeat01 lastDeviceHeartbeat01) {
        this.lastDeviceHeartbeat01 = lastDeviceHeartbeat01;
    }

    public DeviceRegistration20 lastDeviceRegistration20() {
        return lastDeviceRegistration20;
    }

    public void setLastDeviceRegistration20(DeviceRegistration20 lastDeviceRegistration20) {
        this.lastDeviceRegistration20 = lastDeviceRegistration20;
    }

    public DeviceHeartbeat21 lastDeviceHeartbeat21() {
        return lastDeviceHeartbeat21;
    }

    public void setLastDeviceHeartbeat21(DeviceHeartbeat21 lastDeviceHeartbeat21) {
        this.lastDeviceHeartbeat21 = lastDeviceHeartbeat21;
    }

    public CardSwipe02 lastCardSwipe02() {
        return lastCardSwipe02;
    }

    public void setLastCardSwipe02(CardSwipe02 lastCardSwipe02) {
        this.lastCardSwipe02 = lastCardSwipe02;
    }

    public Settlement03 lastSettlement03() {
        return lastSettlement03;
    }

    public void setLastSettlement03(Settlement03 lastSettlement03) {
        this.lastSettlement03 = lastSettlement03;
    }

    public OrderConfirm04 lastOrderConfirm04() {
        return lastOrderConfirm04;
    }

    public void setLastOrderConfirm04(OrderConfirm04 lastOrderConfirm04) {
        this.lastOrderConfirm04 = lastOrderConfirm04;
    }

    public PowerHeartbeat06 lastPowerHeartbeat06() {
        return lastPowerHeartbeat06;
    }

    public void setLastPowerHeartbeat06(PowerHeartbeat06 lastPowerHeartbeat06) {
        this.lastPowerHeartbeat06 = lastPowerHeartbeat06;
    }

    public CabinetHeartbeat41 lastCabinetHeartbeat41() {
        return lastCabinetHeartbeat41;
    }

    public void setLastCabinetHeartbeat41(CabinetHeartbeat41 lastCabinetHeartbeat41) {
        this.lastCabinetHeartbeat41 = lastCabinetHeartbeat41;
    }

    public AlarmPush42 lastAlarmPush42() {
        return lastAlarmPush42;
    }

    public void setLastAlarmPush42(AlarmPush42 lastAlarmPush42) {
        this.lastAlarmPush42 = lastAlarmPush42;
    }

    public ChargeComplete43 lastChargeComplete43() {
        return lastChargeComplete43;
    }

    public void setLastChargeComplete43(ChargeComplete43 lastChargeComplete43) {
        this.lastChargeComplete43 = lastChargeComplete43;
    }

    public PortPush44 lastPortPush44() {
        return lastPortPush44;
    }

    public void setLastPortPush44(PortPush44 lastPortPush44) {
        this.lastPortPush44 = lastPortPush44;
    }

    public void touch() {
        lastSeenNanos.set(System.nanoTime());
    }

    public long lastSeenNanos() {
        return lastSeenNanos.get();
    }

    /**
     * Records a heartbeat/liveness message and restarts the connection heartbeat deadline.
     * {@code edition} is the protocol edition inferred from the command; link heartbeats
     * pass their current edition so they never switch a connection to another edition.
     */
    public void markHeartbeat(HeartbeatEdition edition) {
        if (!channel.eventLoop().inEventLoop()) {
            channel.eventLoop().execute(() -> markHeartbeat(edition));
            return;
        }
        if (edition != null) {
            this.heartbeatEdition = edition;
        }
        lastHeartbeatNanos = System.nanoTime();
        rescheduleHeartbeatTimeout();
    }

    /**
     * The ASCII {@code link} token always counts as a heartbeat.
     */
    public void markLinkHeartbeat() {
        if (!channel.eventLoop().inEventLoop()) {
            channel.eventLoop().execute(this::markLinkHeartbeat);
            return;
        }
        lastHeartbeatNanos = System.nanoTime();
        rescheduleHeartbeatTimeout();
    }

    /**
     * Applies a heartbeat interval learned from a successful 0x83 set or 0x90 query.
     * A zero value is ignored because it cannot define a meaningful deadline.
     */
    public void setSecondEditionHeartbeatInterval(Duration interval) {
        if (interval == null || interval.isZero() || interval.isNegative()) {
            return;
        }
        secondEditionHeartbeatInterval = interval;
        if (heartbeatEdition == null || heartbeatEdition == HeartbeatEdition.SECOND) {
            if (!channel.eventLoop().inEventLoop()) {
                channel.eventLoop().execute(this::rescheduleHeartbeatTimeout);
            } else {
                rescheduleHeartbeatTimeout();
            }
        }
    }

    public long lastHeartbeatNanos() {
        return lastHeartbeatNanos;
    }

    public HeartbeatEdition heartbeatEdition() {
        return heartbeatEdition;
    }

    public Duration secondEditionHeartbeatInterval() {
        return secondEditionHeartbeatInterval;
    }

    public boolean heartbeatTimedOut() {
        return heartbeatTimedOut;
    }

    /**
     * Cancels the heartbeat watchdog; called when the channel becomes inactive.
     */
    public void stopHeartbeatWatchdog() {
        if (heartbeatTimeoutTask != null) {
            heartbeatTimeoutTask.cancel(false);
            heartbeatTimeoutTask = null;
        }
    }

    private void rescheduleHeartbeatTimeout() {
        if (!channel.isActive()) {
            return;
        }
        if (heartbeatTimeoutTask != null) {
            heartbeatTimeoutTask.cancel(false);
            heartbeatTimeoutTask = null;
        }
        Duration timeout = currentHeartbeatTimeout();
        heartbeatTimeoutTask = channel.eventLoop().schedule(
                this::onHeartbeatTimeout, timeout.toNanos(), TimeUnit.NANOSECONDS);
    }

    private Duration currentHeartbeatTimeout() {
        HeartbeatEdition edition = heartbeatEdition;
        if (edition == HeartbeatEdition.THIRD) {
            return heartbeatPolicy.thirdEditionTimeout();
        }
        // Before the edition is known (and for all second-edition connections), use the
        // shorter second-edition interval. Link heartbeats keep third-edition devices alive
        // until their first 0x11/0x17 frame identifies the edition.
        return heartbeatPolicy.timeout(secondEditionHeartbeatInterval);
    }

    private void onHeartbeatTimeout() {
        if (!channel.isActive()) {
            return;
        }
        Duration timeout = currentHeartbeatTimeout();
        long elapsedNanos = System.nanoTime() - lastHeartbeatNanos;
        if (elapsedNanos < timeout.toNanos()) {
            // A heartbeat may have been recorded by another task; use the remaining time.
            long remaining = timeout.toNanos() - elapsedNanos;
            heartbeatTimeoutTask = channel.eventLoop().schedule(
                    this::onHeartbeatTimeout, remaining, TimeUnit.NANOSECONDS);
            return;
        }
        heartbeatTimedOut = true;
        log.warn("设备心跳超时，关闭连接: 物理 ID 0x{}, 设备编号={}, ICCID={}, 版本={}, 超时={}ms, 最后心跳={}ms 前",
                Long.toHexString(Math.max(0, physicalId)), deviceNumber(), iccid,
                heartbeatEdition == null ? "UNKNOWN" : heartbeatEdition.name(),
                timeout.toMillis(), TimeUnit.NANOSECONDS.toMillis(elapsedNanos));
        channel.close();
    }

    /**
     * Returns the next 16-bit message id for a server-originated command.
     */
    public int nextMessageId() {
        return messageIdSequence.getAndUpdate(value -> (value + 1) & 0xFFFF);
    }

    /**
     * Queues a frame on the event loop and reserves an outbound slot. The first command may
     * leave immediately; later commands are written at least {@code sendInterval} apart.
     */
    public void send(DnyFrame frame) {
        if (!channel.isActive()) {
            log.debug("物理 ID 0x{}, 设备编号={} 的连接已关闭，忽略发送命令 0x{}",
                    Long.toHexString(Math.max(0, physicalId)), deviceNumber(), Integer.toHexString(frame.command()));
            return;
        }
        channel.eventLoop().execute(() -> {
            if (!channel.isActive()) {
                return;
            }
            long now = System.nanoTime();
            long slot = Math.max(now, nextSendSlotNanos);
            nextSendSlotNanos = slot + sendIntervalNanos;
            long delay = slot - now;
            if (delay <= 0) {
                write(frame);
            } else {
                channel.eventLoop().schedule(() -> write(frame), delay, TimeUnit.NANOSECONDS);
            }
        });
    }

    private void write(DnyFrame frame) {
        if (!channel.isActive()) {
            return;
        }
        ChannelFuture future = channel.writeAndFlush(frame);
        future.addListener(result -> {
            if (!result.isSuccess()) {
                log.warn("向物理 ID 0x{}, 设备编号={} 发送命令 0x{} 失败",
                        Long.toHexString(Math.max(0, physicalId)), deviceNumber(),
                        Integer.toHexString(frame.command()), result.cause());
            }
        });
    }
}
