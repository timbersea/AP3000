package com.ap3000.protocol.second.model;

/**
 * 0x84 setting and 0x91 query payload (runtime parameters 1.2).
 */
public record RuntimeParams12(
        int dynamicOverloadPower,
        int dynamicOverloadRecognitionTime,
        int dynamicOverloadStartTime,
        int pullOutInterferencePower,
        int pullOutInterferenceTime,
        int floatSecondTimePoint,
        int floatSecondRecognitionTime,
        int minimumPower,
        int minimumPowerTimePoint,
        int secondMaxPowerTimePoint,
        int ambientAlarmTemperature,
        int portAlarmTemperature,
        int optoUnplugDetection,
        int qrLight
) {

    public static RuntimeParams12 defaults() {
        return new RuntimeParams12(
                800, 30, 1800, 10, 300,
                10800, 300, 300, 1800, 300,
                80, 80, 0, 1);
    }
}
