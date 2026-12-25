package com.ap3000.protocol.model;

/**
 * Payload of command 0x34 (remote server address change).
 */
public record NetworkConfig(int port, int moduleType, boolean socketBEnabled, String address) {

    public NetworkConfig {
        if (port < 1 || port > 0xFFFF) {
            throw new IllegalArgumentException("port must be 1..65535");
        }
        if (moduleType < 1 || moduleType > 3) {
            throw new IllegalArgumentException("moduleType must be 1(WIFI), 2(2G) or 3(4G)");
        }
        if (address == null || address.isEmpty()) {
            throw new IllegalArgumentException("address must not be empty");
        }
        if (address.length() > 45) {
            throw new IllegalArgumentException("address must not exceed 45 ASCII characters");
        }
        for (int i = 0; i < address.length(); i++) {
            char c = address.charAt(i);
            if (c < 0x20 || c > 0x7E) {
                throw new IllegalArgumentException("address must contain printable ASCII characters only");
            }
        }
    }
}
