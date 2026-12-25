package com.ap3000.protocol;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

/**
 * Small helpers shared by tests.
 */
public final class TestSupport {

    private TestSupport() {
    }

    public static byte[] hex(String text) {
        String normalized = text.replaceAll("\\s+", "");
        return HexFormat.of().parseHex(normalized);
    }

    public static String spacedHex(byte[] bytes) {
        String plain = HexFormat.of().withUpperCase().formatHex(bytes);
        StringBuilder result = new StringBuilder(plain.length() + bytes.length);
        for (int i = 0; i < plain.length(); i += 2) {
            if (i > 0) {
                result.append(' ');
            }
            result.append(plain, i, i + 2);
        }
        return result.toString();
    }

    public static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }
}
