package com.ap3000.protocol.server;

import com.ap3000.protocol.command.Command;

import java.util.Optional;

/**
 * Selects firmware when a second-edition device asks for an upgrade (0x05 or empty
 * E0/E1/E2). Server API callers can also pass a spec directly and do not need this provider.
 */
@FunctionalInterface
public interface SecondEditionFirmwareProvider {

    static SecondEditionFirmwareProvider empty() {
        return (session, requestCommand) -> Optional.empty();
    }

    static SecondEditionFirmwareProvider fixed(SecondEditionUpgradeSpec spec) {
        if (spec == null) {
            throw new IllegalArgumentException("spec must not be null");
        }
        return (session, requestCommand) -> Optional.of(spec);
    }

    Optional<SecondEditionUpgradeSpec> find(DeviceSession session, Command requestCommand);
}
