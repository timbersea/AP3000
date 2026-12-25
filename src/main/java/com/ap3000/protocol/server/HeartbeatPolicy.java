package com.ap3000.protocol.server;

import java.time.Duration;
import java.util.Objects;

/**
 * Computes the device heartbeat deadline as
 * {@code interval * missedHeartbeats + grace}. The second-edition interval may be changed
 * at runtime by command 0x83; the third-edition interval is fixed by configuration.
 */
public final class HeartbeatPolicy {

    private final Duration secondEditionInterval;
    private final Duration thirdEditionInterval;
    private final int missedHeartbeats;
    private final Duration grace;

    public HeartbeatPolicy(Duration secondEditionInterval,
                           Duration thirdEditionInterval,
                           int missedHeartbeats,
                           Duration grace) {
        this.secondEditionInterval = requirePositive(secondEditionInterval, "secondEditionInterval");
        this.thirdEditionInterval = requirePositive(thirdEditionInterval, "thirdEditionInterval");
        if (missedHeartbeats < 1) {
            throw new IllegalArgumentException("missedHeartbeats must be at least 1");
        }
        this.missedHeartbeats = missedHeartbeats;
        this.grace = requireNonNegative(grace, "grace");
    }

    private static Duration requirePositive(Duration value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(name + " must be positive");
        }
        return value;
    }

    private static Duration requireNonNegative(Duration value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isNegative()) {
            throw new IllegalArgumentException(name + " must not be negative");
        }
        return value;
    }

    public Duration secondEditionInterval() {
        return secondEditionInterval;
    }

    public Duration thirdEditionInterval() {
        return thirdEditionInterval;
    }

    public int missedHeartbeats() {
        return missedHeartbeats;
    }

    public Duration grace() {
        return grace;
    }

    public Duration timeout(Duration interval) {
        requirePositive(interval, "interval");
        return interval.multipliedBy(missedHeartbeats).plus(grace);
    }

    public Duration secondEditionTimeout() {
        return timeout(secondEditionInterval);
    }

    public Duration thirdEditionTimeout() {
        return timeout(thirdEditionInterval);
    }
}
