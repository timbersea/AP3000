package com.ap3000.protocol.model;

import java.util.HexFormat;

/**
 * Decoded AP3000 physical-id identity: one identification-code byte and a 24-bit device
 * number. The physical id is exchanged little-endian inside the frame; the QR/barcode hex
 * text is those four physical-id bytes in the same little-endian order.
 */
public record DeviceIdentity(int identificationCode, int deviceNumber) {

    public DeviceIdentity {
        if (identificationCode < 0 || identificationCode > 0xFF) {
            throw new IllegalArgumentException("identificationCode must be 0..255");
        }
        if (deviceNumber < 0 || deviceNumber > 0xFF_FFFF) {
            throw new IllegalArgumentException("deviceNumber must be 0..16777215");
        }
    }

    public static DeviceIdentity fromPhysicalId(long physicalId) {
        if (physicalId < 0 || physicalId > 0xFFFF_FFFFL) {
            throw new IllegalArgumentException("physicalId must be an unsigned 32-bit value");
        }
        return new DeviceIdentity((int) ((physicalId >>> 24) & 0xFF), (int) (physicalId & 0xFF_FFFFL));
    }

    /**
     * Parses the QR/barcode text form, for example {@code 40aace04} -> physical id
     * {@code 0x04CEAA40} -> identification code 04 and device number 13544000.
     */
    public static DeviceIdentity fromQrCodeHex(String qrCodeHex) {
        if (qrCodeHex == null) {
            throw new IllegalArgumentException("qrCodeHex must not be null");
        }
        String normalized = qrCodeHex.replaceAll("\\s+", "");
        byte[] bytes = HexFormat.of().parseHex(normalized);
        if (bytes.length != 4) {
            throw new IllegalArgumentException("QR code content must be exactly 4 bytes (8 hex digits)");
        }
        long physicalId = (bytes[0] & 0xFFL)
                | ((bytes[1] & 0xFFL) << 8)
                | ((bytes[2] & 0xFFL) << 16)
                | ((bytes[3] & 0xFFL) << 24);
        return fromPhysicalId(physicalId);
    }

    public long toPhysicalId() {
        return ((long) identificationCode << 24) | deviceNumber;
    }

    /**
     * The QR/barcode hex text: four physical-id bytes in little-endian order.
     */
    public String qrCodeHex() {
        long physicalId = toPhysicalId();
        byte[] bytes = {
                (byte) physicalId,
                (byte) (physicalId >>> 8),
                (byte) (physicalId >>> 16),
                (byte) (physicalId >>> 24)
        };
        return HexFormat.of().withUpperCase().formatHex(bytes);
    }

    public String identificationCodeHex() {
        return HexFormat.of().withUpperCase().formatHex(new byte[]{(byte) identificationCode});
    }

    public String identificationLabel() {
        return switch (identificationCode) {
            case 0x03 -> "单路插座";
            case 0x04 -> "双路插座";
            case 0x05 -> "10 路充电桩";
            case 0x06 -> "16 路充电桩";
            case 0x07 -> "12 路充电桩";
            case 0x09 -> "主机";
            case 0x0A -> "漏保主机";
            default -> "未知识别码";
        };
    }

    @Override
    public String toString() {
        return "DeviceIdentity{physicalId=0x" + Long.toHexString(toPhysicalId())
                + ", identificationCode=0x" + identificationCodeHex()
                + "(" + identificationLabel() + "), deviceNumber=" + deviceNumber
                + ", qrCodeHex=" + qrCodeHex() + '}';
    }
}
