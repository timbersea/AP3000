package com.ap3000.protocol.server;

import com.ap3000.protocol.model.DeviceIdentity;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

/**
 * Resolves connected devices and creates per-device control facades. Keeping this machinery
 * out of {@link ProtocolServer} leaves the server responsible for transport and lifecycle.
 */
public final class DeviceControlService {

    private final DeviceSessionRegistry registry;
    private final PendingRequestManager pendingRequests;
    private final FirmwareUpgradeManager firmwareUpgrades;
    private final SecondEditionProtocolService secondEdition;

    DeviceControlService(DeviceSessionRegistry registry,
                         PendingRequestManager pendingRequests,
                         FirmwareUpgradeManager firmwareUpgrades,
                         SecondEditionProtocolService secondEdition) {
        this.registry = registry;
        this.pendingRequests = pendingRequests;
        this.firmwareUpgrades = firmwareUpgrades;
        this.secondEdition = secondEdition;
    }

    private static void validateDeviceNumber(int deviceNumber) {
        if (deviceNumber < 0 || deviceNumber > 0xFF_FFFF) {
            throw new IllegalArgumentException("deviceNumber must be 0..16777215");
        }
    }

    private static String candidates(List<DeviceSession> sessions) {
        StringBuilder result = new StringBuilder();
        for (DeviceSession session : sessions) {
            if (!result.isEmpty()) {
                result.append(", ");
            }
            DeviceIdentity identity = session.deviceIdentity();
            result.append("0x").append(Long.toHexString(session.physicalId()))
                    .append("(code=0x").append(identity.identificationCodeHex()).append(')');
        }
        return result.toString();
    }

    public DeviceControl byPhysicalId(long physicalId) {
        DeviceSession session = registry.findByPhysicalId(physicalId)
                .orElseThrow(() -> new NoSuchElementException(
                        "device physical id 0x" + Long.toHexString(physicalId) + " is not connected"));
        return new DeviceControl(session, pendingRequests, firmwareUpgrades, secondEdition);
    }

    /**
     * Resolves by the 24-bit QR device number. If several connected devices share that
     * number with different identification codes, this method throws and the caller should
     * use {@link #byDeviceNumber(int, int)}.
     */
    public DeviceControl byDeviceNumber(int deviceNumber) {
        validateDeviceNumber(deviceNumber);
        List<DeviceSession> matches = registry.findByDeviceNumber(deviceNumber);
        if (matches.isEmpty()) {
            throw new NoSuchElementException("device number " + deviceNumber + " is not connected");
        }
        if (matches.size() > 1) {
            throw new IllegalStateException("device number " + deviceNumber
                    + " is ambiguous; specify the identification code. Candidates: "
                    + candidates(matches));
        }
        return new DeviceControl(matches.get(0), pendingRequests, firmwareUpgrades, secondEdition);
    }

    public DeviceControl byDeviceNumber(int deviceNumber, int identificationCode) {
        validateDeviceNumber(deviceNumber);
        DeviceIdentity identity = new DeviceIdentity(identificationCode, deviceNumber);
        return byPhysicalId(identity.toPhysicalId());
    }

    public Optional<DeviceControl> findPhysicalId(long physicalId) {
        return registry.findByPhysicalId(physicalId)
                .map(session -> new DeviceControl(session, pendingRequests, firmwareUpgrades, secondEdition));
    }

    public List<DeviceControl> findAllByDeviceNumber(int deviceNumber) {
        validateDeviceNumber(deviceNumber);
        return registry.findByDeviceNumber(deviceNumber).stream()
                .map(session -> new DeviceControl(session, pendingRequests, firmwareUpgrades, secondEdition))
                .toList();
    }
}
