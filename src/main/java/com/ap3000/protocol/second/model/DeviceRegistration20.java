package com.ap3000.protocol.second.model;

import java.util.Arrays;

/**
 * Second-edition registration packet 0x20.
 * <p>
 * The field table defines 8 data bytes. The document example contains two additional bytes;
 * those are preserved in {@link #extension()} rather than guessed into a named field.
 */
public record DeviceRegistration20(
        int firmwareVersion,
        int portCount,
        int virtualId,
        int deviceType,
        int workMode,
        int powerBoardVersion,
        byte[] extension
) {

    public DeviceRegistration20 {
        extension = extension == null ? new byte[0] : extension.clone();
        if (extension.length != 0 && extension.length != 2) {
            throw new IllegalArgumentException("registration extension must be empty or two bytes");
        }
    }

    @Override
    public byte[] extension() {
        return extension.clone();
    }

    public boolean hasExtension() {
        return extension.length == 2;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof DeviceRegistration20 that
                && firmwareVersion == that.firmwareVersion
                && portCount == that.portCount
                && virtualId == that.virtualId
                && deviceType == that.deviceType
                && workMode == that.workMode
                && powerBoardVersion == that.powerBoardVersion
                && Arrays.equals(extension, that.extension);
    }

    @Override
    public int hashCode() {
        int result = Integer.hashCode(firmwareVersion);
        result = 31 * result + Integer.hashCode(portCount);
        result = 31 * result + Integer.hashCode(virtualId);
        result = 31 * result + Integer.hashCode(deviceType);
        result = 31 * result + Integer.hashCode(workMode);
        result = 31 * result + Integer.hashCode(powerBoardVersion);
        return 31 * result + Arrays.hashCode(extension);
    }
}
