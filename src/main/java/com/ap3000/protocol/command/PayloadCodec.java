package com.ap3000.protocol.command;

import com.ap3000.protocol.model.CommandAck;
import com.ap3000.protocol.model.DeviceVersionUpload;
import com.ap3000.protocol.model.FskHostConfig;
import com.ap3000.protocol.model.HostHeartbeat;
import com.ap3000.protocol.model.HostStatusReport;
import com.ap3000.protocol.model.NetworkConfig;
import com.ap3000.protocol.model.SubDeviceVersion;
import com.ap3000.protocol.model.UpgradePacket;
import com.ap3000.protocol.model.UpgradeResponse;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Payload codecs for all commands in the supplied protocol document.
 * All multi-byte values are little-endian.
 */
public final class PayloadCodec {

    private static final int HEARTBEAT_MIN_LENGTH = 32;
    private static final int HEARTBEAT_FULL_LENGTH = 71;
    private static final int STATUS_LENGTH = 23;
    private static final int ICCID_WIDTH = 20;
    private static final int IMEI_WIDTH = 15;
    private static final int MODULE_VERSION_WIDTH = 24;
    private static final int NETWORK_ADDRESS_WIDTH = 46;

    private PayloadCodec() {
    }

    // ------------------------------------------------------------------ generic one-byte results

    public static byte[] encodeCommandAck(int result) {
        requireRange("result", result, 0xFF);
        return new byte[]{(byte) result};
    }

    public static CommandAck decodeCommandAck(byte[] data) {
        PayloadReader reader = new PayloadReader(requireNonNull(data, "command ack"));
        int result = reader.u8();
        reader.requireEnd("command ack");
        return new CommandAck(result);
    }

    // ------------------------------------------------------------------ 0x12 server time

    public static byte[] encodeTimeSync(long epochSeconds) {
        requireRange("epochSeconds", epochSeconds, 0xFFFF_FFFFL);
        return new PayloadWriter().u32(epochSeconds).toByteArray();
    }

    public static long decodeTimeSync(byte[] data) {
        PayloadReader reader = new PayloadReader(requireNonNull(data, "time sync"));
        long timestamp = reader.u32();
        reader.requireEnd("time sync");
        return timestamp;
    }

    // ------------------------------------------------------------------ 0x11 host heartbeat

    public static byte[] encodeHostHeartbeat(HostHeartbeat heartbeat) {
        requireNonNull(heartbeat, "host heartbeat");
        requireRange("firmwareVersion", heartbeat.firmwareVersion(), 0xFFFF);
        requireRange("rtcModule", heartbeat.rtcModule(), 0xFF);
        requireRange("hostTimestamp", heartbeat.hostTimestamp(), 0xFFFF_FFFFL);
        requireRange("signalStrength", heartbeat.signalStrength(), 0xFF);
        requireRange("commModuleType", heartbeat.commModuleType(), 0xFF);
        requireRange("hostType", heartbeat.hostType(), 0xFF);
        requireRange("frequency", heartbeat.frequency(), 0xFFFF);
        requireAsciiLength("simCard", heartbeat.simCard(), ICCID_WIDTH);
        requireAsciiLength("imei", heartbeat.imei(), IMEI_WIDTH);
        requireAsciiLength("moduleVersion", heartbeat.moduleVersion(), MODULE_VERSION_WIDTH);

        return new PayloadWriter()
                .u16(heartbeat.firmwareVersion())
                .u8(heartbeat.rtcModule())
                .u32(heartbeat.hostTimestamp())
                .u8(heartbeat.signalStrength())
                .u8(heartbeat.commModuleType())
                .ascii(heartbeat.simCard(), ICCID_WIDTH)
                .u8(heartbeat.hostType())
                .u16(heartbeat.frequency())
                .ascii(heartbeat.imei(), IMEI_WIDTH)
                .ascii(heartbeat.moduleVersion(), MODULE_VERSION_WIDTH)
                .toByteArray();
    }

    public static HostHeartbeat decodeHostHeartbeat(byte[] data) {
        requireNonNull(data, "host heartbeat");
        if (data.length != HEARTBEAT_MIN_LENGTH && data.length != HEARTBEAT_FULL_LENGTH) {
            throw new ProtocolDataException("0x11 data length must be " + HEARTBEAT_MIN_LENGTH
                    + " (document example) or " + HEARTBEAT_FULL_LENGTH
                    + " bytes, got " + data.length);
        }

        PayloadReader reader = new PayloadReader(data);
        int firmwareVersion = reader.u16();
        int rtcModule = reader.u8();
        long hostTimestamp = reader.u32();
        int signalStrength = reader.u8();
        int commModuleType = reader.u8();
        String simCard = reader.ascii(ICCID_WIDTH);
        int hostType = reader.u8();
        int frequency = reader.u16();

        String imei = "";
        String moduleVersion = "";
        if (data.length == HEARTBEAT_FULL_LENGTH) {
            imei = reader.ascii(IMEI_WIDTH);
            moduleVersion = reader.ascii(MODULE_VERSION_WIDTH);
        }
        reader.requireEnd("host heartbeat");
        return new HostHeartbeat(firmwareVersion, rtcModule, hostTimestamp, signalStrength,
                commModuleType, simCard, hostType, frequency, imei, moduleVersion);
    }

    // ------------------------------------------------------------------ 0x17 host status report

    public static byte[] encodeHostStatusReport(HostStatusReport report) {
        requireNonNull(report, "host status report");
        requireRange("switchState", report.switchState(), 0xFF);
        requireRange("currentTemperature", report.currentTemperature(), 0xFF);
        requireRange("currentVoltage", report.currentVoltage(), 0xFFFF);
        requireRange("currentCurrent", report.currentCurrent(), 0xFFFF);
        requireRange("cumulativeEnergy", report.cumulativeEnergy(), 0xFFFF_FFFFL);
        requireRange("meterCurrent", report.meterCurrent(), 0xFFFF);
        requireRange("meterEnergy", report.meterEnergy(), 0xFFFF_FFFFL);
        requireRange("smokeAlarm", report.smokeAlarm(), 0xFF);
        requireRange("alarmRelay", report.alarmRelay(), 0xFF);
        requireRange("leakageCurrent", report.leakageCurrent(), 0xFF);
        requireRange("liveWireTemperature", report.liveWireTemperature(), 0xFF);
        requireRange("neutralWireTemperature", report.neutralWireTemperature(), 0xFF);
        requireRange("lockState", report.lockState(), 0xFF);
        requireRange("breakerStyle", report.breakerStyle(), 0xFF);

        return new PayloadWriter()
                .u8(report.switchState())
                .u8(report.currentTemperature())
                .u16(report.currentVoltage())
                .u16(report.currentCurrent())
                .u32(report.cumulativeEnergy())
                .u16(report.meterCurrent())
                .u32(report.meterEnergy())
                .u8(report.smokeAlarm())
                .u8(report.alarmRelay())
                .u8(report.leakageCurrent())
                .u8(report.liveWireTemperature())
                .u8(report.neutralWireTemperature())
                .u8(report.lockState())
                .u8(report.breakerStyle())
                .toByteArray();
    }

    public static HostStatusReport decodeHostStatusReport(byte[] data) {
        requireNonNull(data, "host status report");
        requireExactLength(data, STATUS_LENGTH, "host status report");
        PayloadReader reader = new PayloadReader(data);
        HostStatusReport report = new HostStatusReport(
                reader.u8(),
                reader.u8(),
                reader.u16(),
                reader.u16(),
                reader.u32(),
                reader.u16(),
                reader.u32(),
                reader.u8(),
                reader.u8(),
                reader.u8(),
                reader.u8(),
                reader.u8(),
                reader.u8(),
                reader.u8());
        reader.requireEnd("host status report");
        return report;
    }

    // ------------------------------------------------------------------ 0x35 sub-device versions

    public static byte[] encodeDeviceVersionUpload(DeviceVersionUpload upload) {
        requireNonNull(upload, "device version upload");
        if (upload.devices().size() > 255) {
            throw new ProtocolDataException("too many sub-device entries");
        }
        PayloadWriter writer = new PayloadWriter().u8(upload.devices().size());
        for (SubDeviceVersion device : upload.devices()) {
            requireRange("deviceType", device.deviceType(), 0xFF);
            requireRange("reserved", device.reserved(), 0xFF);
            requireRange("minimumVersion", device.minimumVersion(), 0xFFFF);
            requireRange("physicalId", device.physicalId(), 0xFFFF_FFFFL);
            writer.u8(device.deviceType())
                    .u8(device.reserved())
                    .u16(device.minimumVersion())
                    .u32(device.physicalId());
        }
        return writer.toByteArray();
    }

    public static DeviceVersionUpload decodeDeviceVersionUpload(byte[] data) {
        PayloadReader reader = new PayloadReader(requireNonNull(data, "device version upload"));
        int count = reader.u8();
        if (reader.remaining() != count * 8) {
            throw new ProtocolDataException("0x35 data length does not match count " + count
                    + ": " + reader.remaining() + " bytes remain");
        }
        List<SubDeviceVersion> devices = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            devices.add(new SubDeviceVersion(
                    reader.u8(),
                    reader.u8(),
                    reader.u16(),
                    reader.u32()));
        }
        reader.requireEnd("device version upload");
        return new DeviceVersionUpload(devices);
    }

    // ------------------------------------------------------------------ 0x3A / 0x3B FSK configuration

    public static byte[] encodeFskHostConfig(FskHostConfig config) {
        requireNonNull(config, "FSK host config");
        PayloadWriter writer = new PayloadWriter()
                .u16(config.hostFrequency())
                .u8(0).u8(0).u8(0)
                .u8(config.subDeviceIds().size());
        for (Long id : config.subDeviceIds()) {
            writer.u32(id);
        }
        return writer.toByteArray();
    }

    public static FskHostConfig decodeFskHostConfig(byte[] data) {
        PayloadReader reader = new PayloadReader(requireNonNull(data, "FSK host config"));
        int frequency = reader.u16();
        reader.bytes(3);
        int count = reader.u8();
        if (reader.remaining() != count * 4) {
            throw new ProtocolDataException("0x3A data length does not match sub-device count " + count
                    + ": " + reader.remaining() + " bytes remain");
        }
        List<Long> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ids.add(reader.u32());
        }
        reader.requireEnd("FSK host config");
        return new FskHostConfig(frequency, ids);
    }

    public static byte[] encodeFskFrequencyRequest(int frequency) {
        requireRange("frequency", frequency, 0xFFFF);
        return new PayloadWriter().u16(frequency).toByteArray();
    }

    public static int decodeFskFrequencyRequest(byte[] data) {
        PayloadReader reader = new PayloadReader(requireNonNull(data, "0x3B host frequency"));
        int frequency = reader.u16();
        reader.requireEnd("0x3B host frequency");
        return frequency;
    }

    // ------------------------------------------------------------------ 0x34 network configuration

    public static byte[] encodeNetworkConfig(NetworkConfig config) {
        requireNonNull(config, "network config");
        byte[] address = config.address().getBytes(StandardCharsets.US_ASCII);
        if (address.length > 45) {
            throw new ProtocolDataException("address exceeds 45 ASCII bytes");
        }
        byte[] addressField = new byte[NETWORK_ADDRESS_WIDTH];
        System.arraycopy(address, 0, addressField, 0, address.length);
        // Index 45 is fixed to 0x00, and every unused byte stays 0x00.
        return new PayloadWriter()
                .u16(config.port())
                .u8(config.moduleType())
                .u8(config.socketBEnabled() ? 1 : 0)
                .bytes(addressField)
                .toByteArray();
    }

    public static NetworkConfig decodeNetworkConfig(byte[] data) {
        PayloadReader reader = new PayloadReader(requireNonNull(data, "network config"));
        int port = reader.u16();
        int moduleType = reader.u8();
        int socketB = reader.u8();
        byte[] addressField = reader.bytes(NETWORK_ADDRESS_WIDTH);
        reader.requireEnd("network config");

        if (socketB != 0 && socketB != 1) {
            throw new ProtocolDataException("0x34 Socket B flag must be 0 or 1, got " + socketB);
        }
        if (addressField[NETWORK_ADDRESS_WIDTH - 1] != 0) {
            throw new ProtocolDataException("0x34 address field must end with 0x00");
        }
        int end = 0;
        while (end < addressField.length && addressField[end] != 0) {
            end++;
        }
        for (int i = end; i < addressField.length; i++) {
            if (addressField[i] != 0) {
                throw new ProtocolDataException("0x34 address field is not zero padded after the terminator");
            }
        }
        String address = new String(addressField, 0, end, StandardCharsets.US_ASCII);
        return new NetworkConfig(port, moduleType, socketB == 1, address);
    }

    // ------------------------------------------------------------------ 0xFA / 0xF9 firmware upgrade

    public static byte[] encodeUpgradeResponse(int result, int currentPacket) {
        requireRange("result", result, 0xFF);
        requireRange("currentPacket", currentPacket, 0xFFFF);
        return new PayloadWriter().u8(result).u16(currentPacket).toByteArray();
    }

    public static UpgradeResponse decodeUpgradeResponse(byte[] data) {
        PayloadReader reader = new PayloadReader(requireNonNull(data, "upgrade response"));
        int result = reader.u8();
        int currentPacket = reader.u16();
        reader.requireEnd("upgrade response");
        return new UpgradeResponse(result, currentPacket);
    }

    public static byte[] encodeUpgradePacket(int totalPackets, int currentPacket, byte[] firmwareChunk) {
        return encodeUpgradePacket(new UpgradePacket(totalPackets, currentPacket, firmwareChunk));
    }

    public static byte[] encodeUpgradePacket(UpgradePacket packet) {
        requireNonNull(packet, "upgrade packet");
        byte[] chunk = packet.firmwareChunk();
        return new PayloadWriter()
                .u16(packet.totalPackets())
                .u16(packet.currentPacket())
                .bytes(chunk)
                .toByteArray();
    }

    public static UpgradePacket decodeUpgradePacket(byte[] data, int chunkSize) {
        requireNonNull(data, "upgrade packet");
        if (chunkSize < 0) {
            throw new ProtocolDataException("chunkSize must not be negative");
        }
        requireExactLength(data, 4 + chunkSize, "upgrade packet");
        PayloadReader reader = new PayloadReader(data);
        int totalPackets = reader.u16();
        int currentPacket = reader.u16();
        byte[] chunk = reader.bytes(chunkSize);
        reader.requireEnd("upgrade packet");
        return new UpgradePacket(totalPackets, currentPacket, chunk);
    }

    // ------------------------------------------------------------------ helpers

    private static byte[] requireNonNull(byte[] data, String name) {
        if (data == null) {
            throw new ProtocolDataException(name + " payload must not be null");
        }
        return data;
    }

    private static <T> T requireNonNull(T value, String name) {
        if (value == null) {
            throw new ProtocolDataException(name + " must not be null");
        }
        return value;
    }

    private static void requireExactLength(byte[] data, int expected, String name) {
        if (data.length != expected) {
            throw new ProtocolDataException(name + " data length must be " + expected
                    + " bytes, got " + data.length);
        }
    }

    private static void requireRange(String name, long value, long max) {
        if (value < 0 || value > max) {
            throw new ProtocolDataException(name + " must be in 0.." + max + ", got " + value);
        }
    }

    private static void requireAsciiLength(String name, String value, int maximum) {
        if (value == null) {
            return;
        }
        byte[] bytes = value.getBytes(StandardCharsets.US_ASCII);
        if (bytes.length > maximum) {
            throw new ProtocolDataException(name + " exceeds " + maximum + " ASCII bytes");
        }
    }
}
