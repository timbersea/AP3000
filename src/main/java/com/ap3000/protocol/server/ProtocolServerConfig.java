package com.ap3000.protocol.server;

import com.ap3000.protocol.frame.FrameConstants;

import java.time.Clock;
import java.time.Duration;
import java.util.Objects;

/**
 * Tunable server behavior. The defaults follow the timing rules in the protocol document.
 */
public final class ProtocolServerConfig {

    public static final int DEFAULT_PORT = 8888;
    public static final int DEFAULT_MAX_BODY_LENGTH = FrameConstants.DEFAULT_MAX_BODY_LENGTH;
    public static final Duration DEFAULT_SEND_INTERVAL = Duration.ofMillis(500);
    public static final Duration DEFAULT_COMMAND_TIMEOUT = Duration.ofSeconds(15);
    public static final int DEFAULT_COMMAND_RETRIES = 1;
    public static final Duration DEFAULT_FIRMWARE_TIMEOUT = Duration.ofSeconds(30);
    public static final int DEFAULT_FIRMWARE_RETRIES = 3;
    public static final int DEFAULT_LEGACY_FIRMWARE_RETRIES = 2;
    public static final byte DEFAULT_FIRMWARE_PADDING = (byte) 0xFF;
    public static final Duration DEFAULT_SECOND_HEARTBEAT_INTERVAL = Duration.ofMinutes(3);
    public static final Duration DEFAULT_THIRD_HEARTBEAT_INTERVAL = Duration.ofMinutes(30);
    public static final int DEFAULT_HEARTBEAT_MISSED = 2;
    public static final Duration DEFAULT_HEARTBEAT_GRACE = Duration.ofSeconds(30);

    private final int port;
    private final int maxBodyLength;
    private final Duration sendInterval;
    private final Duration commandTimeout;
    private final int commandRetries;
    private final Duration firmwareTimeout;
    private final int firmwareRetries;
    private final int legacyFirmwareRetries;
    private final byte firmwarePadding;
    private final Clock clock;
    private final HeartbeatPolicy heartbeatPolicy;

    private ProtocolServerConfig(Builder builder) {
        this.port = builder.port;
        this.maxBodyLength = builder.maxBodyLength;
        this.sendInterval = builder.sendInterval;
        this.commandTimeout = builder.commandTimeout;
        this.commandRetries = builder.commandRetries;
        this.firmwareTimeout = builder.firmwareTimeout;
        this.firmwareRetries = builder.firmwareRetries;
        this.legacyFirmwareRetries = builder.legacyFirmwareRetries;
        this.firmwarePadding = builder.firmwarePadding;
        this.clock = builder.clock;
        this.heartbeatPolicy = new HeartbeatPolicy(builder.secondHeartbeatInterval,
                builder.thirdHeartbeatInterval, builder.heartbeatMissed, builder.heartbeatGrace);
    }

    public static Builder builder() {
        return new Builder();
    }

    public int port() {
        return port;
    }

    public int maxBodyLength() {
        return maxBodyLength;
    }

    public Duration sendInterval() {
        return sendInterval;
    }

    public Duration commandTimeout() {
        return commandTimeout;
    }

    public int commandRetries() {
        return commandRetries;
    }

    public Duration firmwareTimeout() {
        return firmwareTimeout;
    }

    public int firmwareRetries() {
        return firmwareRetries;
    }

    public int legacyFirmwareRetries() {
        return legacyFirmwareRetries;
    }

    public byte firmwarePadding() {
        return firmwarePadding;
    }

    public Clock clock() {
        return clock;
    }

    public HeartbeatPolicy heartbeatPolicy() {
        return heartbeatPolicy;
    }

    public static final class Builder {
        private int port = DEFAULT_PORT;
        private int maxBodyLength = DEFAULT_MAX_BODY_LENGTH;
        private Duration sendInterval = DEFAULT_SEND_INTERVAL;
        private Duration commandTimeout = DEFAULT_COMMAND_TIMEOUT;
        private int commandRetries = DEFAULT_COMMAND_RETRIES;
        private Duration firmwareTimeout = DEFAULT_FIRMWARE_TIMEOUT;
        private int firmwareRetries = DEFAULT_FIRMWARE_RETRIES;
        private int legacyFirmwareRetries = DEFAULT_LEGACY_FIRMWARE_RETRIES;
        private byte firmwarePadding = DEFAULT_FIRMWARE_PADDING;
        private Clock clock = Clock.systemUTC();
        private Duration secondHeartbeatInterval = DEFAULT_SECOND_HEARTBEAT_INTERVAL;
        private Duration thirdHeartbeatInterval = DEFAULT_THIRD_HEARTBEAT_INTERVAL;
        private int heartbeatMissed = DEFAULT_HEARTBEAT_MISSED;
        private Duration heartbeatGrace = DEFAULT_HEARTBEAT_GRACE;

        private Builder() {
        }

        private static Duration requirePositive(Duration duration, String name) {
            Objects.requireNonNull(duration, name);
            if (duration.isZero() || duration.isNegative()) {
                throw new IllegalArgumentException(name + " must be positive");
            }
            return duration;
        }

        private static int requireRetries(int retries, String name) {
            if (retries < 0) {
                throw new IllegalArgumentException(name + " must not be negative");
            }
            return retries;
        }

        public Builder port(int port) {
            if (port < 0 || port > 0xFFFF) {
                throw new IllegalArgumentException("port must be 0..65535");
            }
            this.port = port;
            return this;
        }

        public Builder maxBodyLength(int maxBodyLength) {
            if (maxBodyLength < FrameConstants.BODY_MIN_LENGTH) {
                throw new IllegalArgumentException("maxBodyLength is smaller than the DNY minimum body");
            }
            this.maxBodyLength = maxBodyLength;
            return this;
        }

        public Builder sendInterval(Duration sendInterval) {
            Objects.requireNonNull(sendInterval, "sendInterval");
            if (sendInterval.isNegative()) {
                throw new IllegalArgumentException("sendInterval must not be negative");
            }
            this.sendInterval = sendInterval;
            return this;
        }

        public Builder commandTimeout(Duration commandTimeout) {
            this.commandTimeout = requirePositive(commandTimeout, "commandTimeout");
            return this;
        }

        public Builder commandRetries(int commandRetries) {
            this.commandRetries = requireRetries(commandRetries, "commandRetries");
            return this;
        }

        public Builder firmwareTimeout(Duration firmwareTimeout) {
            this.firmwareTimeout = requirePositive(firmwareTimeout, "firmwareTimeout");
            return this;
        }

        public Builder firmwareRetries(int firmwareRetries) {
            this.firmwareRetries = requireRetries(firmwareRetries, "firmwareRetries");
            return this;
        }

        public Builder legacyFirmwareRetries(int legacyFirmwareRetries) {
            this.legacyFirmwareRetries = requireRetries(legacyFirmwareRetries, "legacyFirmwareRetries");
            return this;
        }

        public Builder firmwarePadding(byte firmwarePadding) {
            this.firmwarePadding = firmwarePadding;
            return this;
        }

        public Builder clock(Clock clock) {
            this.clock = Objects.requireNonNull(clock, "clock");
            return this;
        }

        public Builder secondEditionHeartbeatInterval(Duration interval) {
            this.secondHeartbeatInterval = requirePositive(interval, "secondEditionHeartbeatInterval");
            return this;
        }

        public Builder thirdEditionHeartbeatInterval(Duration interval) {
            this.thirdHeartbeatInterval = requirePositive(interval, "thirdEditionHeartbeatInterval");
            return this;
        }

        public Builder heartbeatMissed(int missedHeartbeats) {
            if (missedHeartbeats < 1) {
                throw new IllegalArgumentException("heartbeatMissed must be at least 1");
            }
            this.heartbeatMissed = missedHeartbeats;
            return this;
        }

        public Builder heartbeatGrace(Duration grace) {
            Objects.requireNonNull(grace, "heartbeatGrace");
            if (grace.isNegative()) {
                throw new IllegalArgumentException("heartbeatGrace must not be negative");
            }
            this.heartbeatGrace = grace;
            return this;
        }

        public ProtocolServerConfig build() {
            return new ProtocolServerConfig(this);
        }
    }
}
