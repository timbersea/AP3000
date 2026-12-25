package com.ap3000.protocol.model;

/**
 * Payload of command 0x11 (host state heartbeat).
 * <p>
 * The document's example carries only 32 data bytes (no IMEI and no module version);
 * the complete table carries 71 data bytes. Both shapes are accepted by the payload codec.
 */
public record HostHeartbeat(
        int firmwareVersion,
        int rtcModule,
        long hostTimestamp,
        int signalStrength,
        int commModuleType,
        String simCard,
        int hostType,
        int frequency,
        String imei,
        String moduleVersion
) {

    public HostHeartbeat {
        simCard = simCard == null ? "" : simCard;
        imei = imei == null ? "" : imei;
        moduleVersion = moduleVersion == null ? "" : moduleVersion;
    }

    /**
     * Signal values above 100 mean the module itself added 100; the effective range is
     * then 0..97. 99 is the explicit abnormal value and 0..31 is the normal range.
     */
    public int effectiveSignalStrength() {
        return signalStrength > 100 ? signalStrength - 100 : signalStrength;
    }

    public String moduleTypeLabel() {
        return ModuleType.labelOf(commModuleType);
    }

    public String hostTypeLabel() {
        return HostType.labelOf(hostType);
    }

    public String rtcLabel() {
        return switch (rtcModule) {
            case 0 -> "无 RTC";
            case 1 -> "SD2068";
            case 2 -> "BM8563";
            default -> "未知 RTC(" + rtcModule + ")";
        };
    }
}
