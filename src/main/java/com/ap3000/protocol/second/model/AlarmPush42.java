package com.ap3000.protocol.second.model;

/**
 * Alarm push 0x42. Push type: 1 power failure, 2 water immersion, 3 hot-melt glue trigger.
 */
public record AlarmPush42(int pushType) {
}
