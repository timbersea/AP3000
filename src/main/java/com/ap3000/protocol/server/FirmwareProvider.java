package com.ap3000.protocol.server;

import com.ap3000.protocol.model.HostHeartbeat;

import java.util.Optional;

/**
 * Supplies the image for a host. The document does not prescribe how a server selects
 * firmware, so this extension point can use the heartbeat's host type/version or return
 * one fixed image.
 */
@FunctionalInterface
public interface FirmwareProvider {

    static FirmwareProvider empty() {
        return (physicalId, heartbeat) -> Optional.empty();
    }

    static FirmwareProvider fixed(FirmwareImage image) {
        if (image == null) {
            throw new IllegalArgumentException("image must not be null");
        }
        return (physicalId, heartbeat) -> Optional.of(image);
    }

    Optional<FirmwareImage> find(long physicalId, HostHeartbeat heartbeat);
}
