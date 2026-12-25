package com.ap3000.protocol.server;

import com.ap3000.protocol.model.DeviceIdentity;
import io.netty.channel.Channel;
import io.netty.channel.ChannelId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Tracks connected hosts by TCP channel and by physical id.
 */
public final class DeviceSessionRegistry {

    private static final Logger log = LoggerFactory.getLogger(DeviceSessionRegistry.class);

    private final ConcurrentMap<ChannelId, DeviceSession> byChannel = new ConcurrentHashMap<>();
    private final ConcurrentMap<Long, DeviceSession> byPhysicalId = new ConcurrentHashMap<>();

    public DeviceSession register(Channel channel, Duration sendInterval, HeartbeatPolicy heartbeatPolicy) {
        DeviceSession session = new DeviceSession(channel, sendInterval.toNanos(), heartbeatPolicy);
        byChannel.put(channel.id(), session);
        return session;
    }

    /**
     * Binds the frame's physical id. A newer connection for the same physical id replaces
     * the routing entry but does not forcibly close the previous TCP connection.
     */
    public void assignPhysicalId(DeviceSession session, long physicalId) {
        long previousId = session.physicalId();
        if (previousId >= 0 && previousId != physicalId) {
            byPhysicalId.remove(previousId, session);
        }
        session.assignPhysicalId(physicalId);
        DeviceSession previous = byPhysicalId.put(physicalId, session);
        if (previous != null && previous != session) {
            log.warn("物理 ID 0x{}, 设备编号={} 出现新连接，路由已切换到新连接",
                    Long.toHexString(physicalId), DeviceIdentity.fromPhysicalId(physicalId).deviceNumber());
        }
    }

    public Optional<DeviceSession> findByPhysicalId(long physicalId) {
        return Optional.ofNullable(byPhysicalId.get(physicalId));
    }

    /**
     * Returns every connected physical id whose low 24 bits equal {@code deviceNumber}.
     * More than one result is possible because the high byte (identification code) is not
     * part of the QR device number.
     */
    public List<DeviceSession> findByDeviceNumber(int deviceNumber) {
        if (deviceNumber < 0 || deviceNumber > 0xFF_FFFF) {
            return List.of();
        }
        return byPhysicalId.values().stream()
                .filter(session -> session.deviceIdentity() != null
                        && session.deviceIdentity().deviceNumber() == deviceNumber)
                .distinct()
                .toList();
    }

    public Optional<DeviceSession> findByChannel(Channel channel) {
        return Optional.ofNullable(byChannel.get(channel.id()));
    }

    public Collection<DeviceSession> allSessions() {
        return byChannel.values();
    }

    public void remove(DeviceSession session) {
        byChannel.remove(session.channel().id(), session);
        if (session.physicalId() >= 0) {
            byPhysicalId.remove(session.physicalId(), session);
        }
    }
}
