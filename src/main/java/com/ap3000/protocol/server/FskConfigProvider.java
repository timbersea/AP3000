package com.ap3000.protocol.server;

import com.ap3000.protocol.model.FskHostConfig;

import java.util.Optional;

/**
 * Supplies command 0x3A data when a host asks for its FSK configuration via 0x3B.
 */
@FunctionalInterface
public interface FskConfigProvider {

    static FskConfigProvider empty() {
        return (physicalId, requestedFrequency) -> Optional.empty();
    }

    static FskConfigProvider fixed(FskHostConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("config must not be null");
        }
        return (physicalId, requestedFrequency) -> Optional.of(config);
    }

    Optional<FskHostConfig> find(long physicalId, int requestedFrequency);
}
