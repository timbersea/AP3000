package com.ap3000.protocol.second.model;

/**
 * 0x83 setting and 0x90 query payload (runtime parameters 1.1).
 */
public record RuntimeParams11(
        int pullOutPower,
        int pullOutRecognitionTime,
        int floatPercent,
        int floatStateRecognitionTime,
        int floatTime,
        int heartbeatInterval
) {

    public static RuntimeParams11 defaults() {
        return new RuntimeParams11(3, 10, 20, 1800, 3600, 180);
    }
}
