package com.ap3000.protocol.model;

/**
 * Host types from the table of command 0x11.
 */
public enum HostType {
    OLD_485(0x00, "旧款 485（无类型值）"),
    OLD_485_TYPED(0x01, "旧款 485"),
    OLD_LORA(0x02, "旧款 lora"),
    NEW_LORA(0x03, "新款 lora"),
    WIRELESS_433(0x04, "433 无线"),
    AP262_LORA(0x05, "AP262 LORA"),
    AP262_COMBINED(0x50, "AP262 合装主机"),
    LEAKAGE_PROTECTION(0x51, "漏保主机");

    private final int code;
    private final String label;

    HostType(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static String labelOf(int code) {
        for (HostType type : values()) {
            if (type.code == code) {
                return type.label;
            }
        }
        return "未知主机类型(" + code + ")";
    }

    public int code() {
        return code;
    }

    public String label() {
        return label;
    }
}
