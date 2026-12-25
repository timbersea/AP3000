package com.ap3000.protocol.model;

/**
 * Communication module types from note 13 of command 0x11.
 */
public enum ModuleType {
    WIFI_B2(1, "WIFI(B2)"),
    GPRS_2G_GM3(2, "2G(GM3)"),
    LTE_4G_T5S(3, "4G(T5S/G405)"),
    GPRS_2G_GM35(4, "2G(GM35)"),
    NB_M5311(5, "NB(M5311)"),
    LTE_4G_CAT1_GM5(6, "4G-CAT1(GM5)"),
    LTE_4G_CAT1_GM5_OPENCPU(7, "OpenCPU 4G-CAT1(GM5)"),
    LTE_4G_CAT1_GM6(8, "4G-CAT1(GM6)");

    private final int code;
    private final String label;

    ModuleType(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static String labelOf(int code) {
        for (ModuleType type : values()) {
            if (type.code == code) {
                return type.label;
            }
        }
        return "未知通讯模块(" + code + ")";
    }

    public int code() {
        return code;
    }

    public String label() {
        return label;
    }
}
