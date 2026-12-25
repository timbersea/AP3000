package com.ap3000.protocol.second.model;

import java.util.Arrays;
import java.util.HexFormat;

/**
 * Fixed 16-byte order number used by the second-edition protocol.
 */
public final class OrderNumber {

    public static final int LENGTH = 16;
    private static final OrderNumber ZERO = new OrderNumber(new byte[LENGTH]);

    private final byte[] value;

    private OrderNumber(byte[] value) {
        this.value = value.clone();
    }

    public static OrderNumber of(byte[] value) {
        if (value == null || value.length != LENGTH) {
            throw new IllegalArgumentException("order number must be exactly " + LENGTH + " bytes");
        }
        return new OrderNumber(value);
    }

    public static OrderNumber zero() {
        return ZERO;
    }

    public static OrderNumber fromHex(String hex) {
        if (hex == null) {
            throw new IllegalArgumentException("hex order number must not be null");
        }
        String normalized = hex.replaceAll("\\s+", "");
        byte[] bytes;
        try {
            bytes = HexFormat.of().parseHex(normalized);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("invalid hex order number", e);
        }
        return of(bytes);
    }

    public byte[] bytes() {
        return value.clone();
    }

    public String toHex() {
        return HexFormat.of().withUpperCase().formatHex(value);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof OrderNumber that && Arrays.equals(value, that.value);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(value);
    }

    @Override
    public String toString() {
        return toHex();
    }
}
