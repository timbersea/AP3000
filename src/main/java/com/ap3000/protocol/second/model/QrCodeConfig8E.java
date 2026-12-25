package com.ap3000.protocol.second.model;

/**
 * Server downlink 0x8E (QR code content and main-screen type).
 */
public record QrCodeConfig8E(int uiType, String qrData) {

    public QrCodeConfig8E {
        if (uiType < 0 || uiType > 1) {
            throw new IllegalArgumentException("uiType must be 0 or 1");
        }
        if (qrData == null) {
            throw new IllegalArgumentException("qrData must not be null");
        }
        if (qrData.length() > 71) {
            throw new IllegalArgumentException("qrData must not exceed 71 ASCII characters");
        }
        for (int i = 0; i < qrData.length(); i++) {
            char c = qrData.charAt(i);
            if (c < 0x20 || c > 0x7E) {
                throw new IllegalArgumentException("qrData must contain printable ASCII characters only");
            }
        }
    }
}
