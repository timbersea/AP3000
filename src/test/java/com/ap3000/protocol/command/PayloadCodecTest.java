package com.ap3000.protocol.command;

import com.ap3000.protocol.TestSupport;
import com.ap3000.protocol.frame.DnyFrame;
import com.ap3000.protocol.frame.DnyFrameCodec;
import com.ap3000.protocol.model.CommandAck;
import com.ap3000.protocol.model.DeviceVersionUpload;
import com.ap3000.protocol.model.FskHostConfig;
import com.ap3000.protocol.model.HostHeartbeat;
import com.ap3000.protocol.model.HostStatusReport;
import com.ap3000.protocol.model.ModuleType;
import com.ap3000.protocol.model.NetworkConfig;
import com.ap3000.protocol.model.SubDeviceVersion;
import com.ap3000.protocol.model.UpgradePacket;
import com.ap3000.protocol.model.UpgradeResponse;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PayloadCodecTest {

    private static final String HEARTBEAT_DATA =
            "65 00 01 5C 5C A9 5F 1F 06 "
                    + "38 39 38 36 30 34 31 33 31 36 31 38 39 32 30 30 39 32 37 35 "
                    + "50 D8 01";

    @Test
    void decodesTheHeartbeatExamplePayload() {
        HostHeartbeat heartbeat = PayloadCodec.decodeHostHeartbeat(TestSupport.hex(HEARTBEAT_DATA));

        assertEquals(101, heartbeat.firmwareVersion());
        assertEquals(1, heartbeat.rtcModule());
        assertEquals("SD2068", heartbeat.rtcLabel());
        assertEquals(1604934748L, heartbeat.hostTimestamp());
        assertEquals(31, heartbeat.signalStrength());
        assertEquals(31, heartbeat.effectiveSignalStrength());
        assertEquals(6, heartbeat.commModuleType());
        assertEquals("4G-CAT1(GM5)", heartbeat.moduleTypeLabel());
        assertEquals("89860413161892009275", heartbeat.simCard());
        assertEquals(0x50, heartbeat.hostType());
        assertEquals("AP262 合装主机", heartbeat.hostTypeLabel());
        assertEquals(472, heartbeat.frequency());
        assertEquals("", heartbeat.imei());
        assertEquals("", heartbeat.moduleVersion());
    }

    @Test
    void roundTripsTheFullHeartbeatWithImeiAndModuleVersion() {
        HostHeartbeat heartbeat = new HostHeartbeat(
                0x0102, 2, 1604934878L, 131, 8,
                "89860413161892009275", 0x51, 470,
                "123456789012345", "GM6_V1.2.3");
        byte[] data = PayloadCodec.encodeHostHeartbeat(heartbeat);

        assertEquals(71, data.length);
        assertEquals(31, heartbeat.effectiveSignalStrength());
        assertEquals(heartbeat, PayloadCodec.decodeHostHeartbeat(data));
    }

    @Test
    void rejectsUnknownHeartbeatLengths() {
        assertThrows(ProtocolDataException.class,
                () -> PayloadCodec.decodeHostHeartbeat(new byte[33]));
    }

    @Test
    void timeSyncIsLittleEndianAndUnsigned32Bit() {
        assertArrayEquals(TestSupport.hex("DE 5C A9 5F"), PayloadCodec.encodeTimeSync(1604934878L));
        assertEquals(1604934878L, PayloadCodec.decodeTimeSync(TestSupport.hex("DE 5C A9 5F")));
    }

    @Test
    void commandAckIsExactlyOneByte() {
        CommandAck ack = PayloadCodec.decodeCommandAck(PayloadCodec.encodeCommandAck(0));
        assertTrue(ack.success());
        assertFalse(PayloadCodec.decodeCommandAck(new byte[]{1}).success());
        assertThrows(ProtocolDataException.class,
                () -> PayloadCodec.decodeCommandAck(new byte[]{0, 0}));
    }

    @Test
    void statusReportUsesTheDocumentFieldOrderAndUnits() {
        HostStatusReport report = new HostStatusReport(
                1, 25, 2212, 2345, 135, 1000, 200, 0, 1, 30, 31, 30, 1, 2);
        byte[] data = PayloadCodec.encodeHostStatusReport(report);

        assertEquals(23, data.length);
        assertArrayEquals(TestSupport.hex(
                "01 19 A4 08 29 09 87 00 00 00 E8 03 C8 00 00 00 00 01 1E 1F 1E 01 02"), data);
        assertEquals(report, PayloadCodec.decodeHostStatusReport(data));
        assertEquals(221.2, report.voltageVolts(), 0.0001);
        assertEquals(23.45, report.currentAmperes(), 0.0001);
        assertEquals(1.35, report.cumulativeEnergyKwh(), 0.0001);
        assertTrue(report.switchClosed());
        assertTrue(report.alarmRelayClosed());
        assertTrue(report.lockEngaged());
    }

    @Test
    void uploadedSubDeviceVersionsRoundTrip() {
        DeviceVersionUpload upload = new DeviceVersionUpload(List.of(
                new SubDeviceVersion(0x21, 0, 0x0102, 0xFFFF_FFFFL),
                new SubDeviceVersion(0x22, 0, 0x0200, 123456789L)));
        byte[] data = PayloadCodec.encodeDeviceVersionUpload(upload);

        assertEquals(1 + 2 * 8, data.length);
        assertEquals(upload, PayloadCodec.decodeDeviceVersionUpload(data));
    }

    @Test
    void rejectedSubDeviceVersionPayloadWithMismatchedCount() {
        assertThrows(ProtocolDataException.class,
                () -> PayloadCodec.decodeDeviceVersionUpload(TestSupport.hex("02 " + "21 00 02 01 01 00 00 00")));
    }

    @Test
    void fskConfigAndRequestUseTheDocumentedLayout() {
        FskHostConfig config = new FskHostConfig(470, List.of(1001L, 1002L));
        byte[] data = PayloadCodec.encodeFskHostConfig(config);

        assertEquals(6 + 4 * 2, data.length);
        assertArrayEquals(TestSupport.hex("D6 01 00 00 00 02 E9 03 00 00 EA 03 00 00"), data);
        assertEquals(config, PayloadCodec.decodeFskHostConfig(data));
        assertEquals(470, PayloadCodec.decodeFskFrequencyRequest(
                PayloadCodec.encodeFskFrequencyRequest(470)));
    }

    @Test
    void networkConfigMatchesTheDocumentExample() {
        NetworkConfig config = new NetworkConfig(8888, 3, true, "baidu.com");
        byte[] data = PayloadCodec.encodeNetworkConfig(config);

        assertEquals(50, data.length);
        assertEquals(config, PayloadCodec.decodeNetworkConfig(data));

        DnyFrame frame = new DnyFrame(0x76BE0870L, 0, 0x34, data);
        byte[] encoded = DnyFrameCodec.encode(frame);
        byte[] expected = new byte[64];
        byte[] prefix = TestSupport.hex(
                "44 4E 59 3B 00 70 08 BE 76 00 00 34 B8 22 03 01 62 61 69 64 75 2E 63 6F 6D");
        System.arraycopy(prefix, 0, expected, 0, prefix.length);
        expected[62] = 0x56;
        expected[63] = 0x07;

        assertEquals(64, encoded.length);
        assertArrayEquals(expected, encoded);
    }

    @Test
    void networkConfigRejectsAnUnterminatedOrNonZeroPaddedAddressField() {
        byte[] data = PayloadCodec.encodeNetworkConfig(new NetworkConfig(8888, 3, true, "a"));
        data[data.length - 1] = 1;
        assertThrows(ProtocolDataException.class, () -> PayloadCodec.decodeNetworkConfig(data));

        byte[] full = PayloadCodec.encodeNetworkConfig(new NetworkConfig(8888, 3, true, "a"));
        // 46-byte field starts at data index 4. Byte 4 is 'a'; index 5 must stay zero.
        full[5] = 0;
        full[6] = 1;
        assertThrows(ProtocolDataException.class, () -> PayloadCodec.decodeNetworkConfig(full));

        assertThrows(IllegalArgumentException.class,
                () -> new NetworkConfig(8888, 4, true, "a"));
        assertThrows(IllegalArgumentException.class,
                () -> new NetworkConfig(8888, 3, true, "x".repeat(46)));
    }

    @Test
    void upgradePacketsAndResponsesRoundTrip() {
        UpgradeResponse response = new UpgradeResponse(0, 2);
        assertArrayEquals(TestSupport.hex("00 02 00"), PayloadCodec.encodeUpgradeResponse(0, 2));
        assertEquals(response, PayloadCodec.decodeUpgradeResponse(TestSupport.hex("00 02 00")));
        assertTrue(response.success());
        assertFalse(response.isUpgradeRequest());

        byte[] chunk = new byte[200];
        for (int i = 0; i < chunk.length; i++) {
            chunk[i] = (byte) i;
        }
        byte[] data = PayloadCodec.encodeUpgradePacket(3, 1, chunk);
        assertEquals(204, data.length);
        UpgradePacket decoded = PayloadCodec.decodeUpgradePacket(data, 200);
        assertEquals(3, decoded.totalPackets());
        assertEquals(1, decoded.currentPacket());
        assertArrayEquals(chunk, decoded.firmwareChunk());
    }

    @Test
    void moduleTypeLabelsFollowTheDocument() {
        assertEquals("WIFI(B2)", ModuleType.labelOf(1));
        assertEquals("4G-CAT1(GM6)", ModuleType.labelOf(8));
        assertEquals("未知通讯模块(99)", ModuleType.labelOf(99));
    }
}
