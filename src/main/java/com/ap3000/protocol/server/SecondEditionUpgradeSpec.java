package com.ap3000.protocol.server;

import com.ap3000.protocol.command.Command;

/**
 * Firmware target for second-edition E0/E1/E2/F8 upgrades.
 */
public record SecondEditionUpgradeSpec(
        Command upgradeCommand,
        FirmwareImage image,
        int deviceType,
        int firmwareVersion,
        boolean includeChecksumPacket
) {

    public SecondEditionUpgradeSpec {
        if (upgradeCommand == null) {
            throw new IllegalArgumentException("upgradeCommand must not be null");
        }
        if (upgradeCommand != Command.UPGRADE_SUB_DEVICE_E0
                && upgradeCommand != Command.UPGRADE_POWER_BOARD_E1
                && upgradeCommand != Command.UPGRADE_HOST_E2
                && upgradeCommand != Command.UPGRADE_LEGACY_F8) {
            throw new IllegalArgumentException("upgradeCommand must be E0, E1, E2 or F8");
        }
        if (image == null) {
            throw new IllegalArgumentException("image must not be null");
        }
        if (deviceType < 0 || deviceType > 0xFF) {
            throw new IllegalArgumentException("deviceType must be 0..255");
        }
        if (firmwareVersion < 0 || firmwareVersion > 0xFFFF) {
            throw new IllegalArgumentException("firmwareVersion must be 0..65535");
        }
        if (upgradeCommand == Command.UPGRADE_LEGACY_F8 && includeChecksumPacket) {
            throw new IllegalArgumentException("F8 does not define the optional checksum packet");
        }
    }

    public static SecondEditionUpgradeSpec e0(FirmwareImage image, int deviceType,
                                              int firmwareVersion, boolean checksumPacket) {
        return new SecondEditionUpgradeSpec(Command.UPGRADE_SUB_DEVICE_E0, image,
                deviceType, firmwareVersion, checksumPacket);
    }

    public static SecondEditionUpgradeSpec e1(FirmwareImage image, int deviceType,
                                              int firmwareVersion, boolean checksumPacket) {
        return new SecondEditionUpgradeSpec(Command.UPGRADE_POWER_BOARD_E1, image,
                deviceType, firmwareVersion, checksumPacket);
    }

    public static SecondEditionUpgradeSpec e2(FirmwareImage image, int deviceType,
                                              int firmwareVersion, boolean checksumPacket) {
        return new SecondEditionUpgradeSpec(Command.UPGRADE_HOST_E2, image,
                deviceType, firmwareVersion, checksumPacket);
    }

    public static SecondEditionUpgradeSpec f8(FirmwareImage image) {
        return new SecondEditionUpgradeSpec(Command.UPGRADE_LEGACY_F8, image, 0, 0, false);
    }

    public boolean e0Family() {
        return upgradeCommand == Command.UPGRADE_SUB_DEVICE_E0
                || upgradeCommand == Command.UPGRADE_POWER_BOARD_E1
                || upgradeCommand == Command.UPGRADE_HOST_E2;
    }
}
