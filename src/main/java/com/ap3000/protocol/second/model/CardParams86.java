package com.ap3000.protocol.second.model;

import java.util.Arrays;
import java.util.HexFormat;

/**
 * 0x86 setting and 0x93 query payload (user card parameters).
 */
public record CardParams86(int sector, byte[] userPassword, byte[] newCardPassword) {

    private static final byte[] DEFAULT_USER_PASSWORD = HexFormat.of().parseHex("159185191880");
    private static final byte[] DEFAULT_NEW_CARD_PASSWORD = HexFormat.of().parseHex("FFFFFFFFFFFF");

    public CardParams86 {
        if (sector < 0 || sector > 0xFF) {
            throw new IllegalArgumentException("sector must be 0..255");
        }
        requirePassword("userPassword", userPassword);
        requirePassword("newCardPassword", newCardPassword);
        userPassword = userPassword.clone();
        newCardPassword = newCardPassword.clone();
    }

    public static CardParams86 defaults() {
        return new CardParams86(0, DEFAULT_USER_PASSWORD, DEFAULT_NEW_CARD_PASSWORD);
    }

    public static CardParams86 ofHex(int sector, String userPasswordHex, String newCardPasswordHex) {
        return new CardParams86(sector, parseHex("userPasswordHex", userPasswordHex),
                parseHex("newCardPasswordHex", newCardPasswordHex));
    }

    private static void requirePassword(String name, byte[] password) {
        if (password == null || password.length != 6) {
            throw new IllegalArgumentException(name + " must be exactly 6 bytes");
        }
    }

    private static byte[] parseHex(String name, String hex) {
        if (hex == null) {
            throw new IllegalArgumentException(name + " must not be null");
        }
        byte[] bytes;
        try {
            bytes = HexFormat.of().parseHex(hex.replaceAll("\\s+", ""));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("invalid hex for " + name, e);
        }
        requirePassword(name, bytes);
        return bytes;
    }

    @Override
    public byte[] userPassword() {
        return userPassword.clone();
    }

    @Override
    public byte[] newCardPassword() {
        return newCardPassword.clone();
    }

    public String userPasswordHex() {
        return HexFormat.of().withUpperCase().formatHex(userPassword);
    }

    public String newCardPasswordHex() {
        return HexFormat.of().withUpperCase().formatHex(newCardPassword);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof CardParams86 that
                && sector == that.sector
                && Arrays.equals(userPassword, that.userPassword)
                && Arrays.equals(newCardPassword, that.newCardPassword);
    }

    @Override
    public int hashCode() {
        int result = Integer.hashCode(sector);
        result = 31 * result + Arrays.hashCode(userPassword);
        return 31 * result + Arrays.hashCode(newCardPassword);
    }
}
