package com.ap3000.protocol.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DeviceIdentityTest {

    @Test
    void decodesTheDocumentExample() {
        // QR 40aace04 -> big-endian bytes 04ceaa40 -> code 04, device number 13544000
        DeviceIdentity identity = DeviceIdentity.fromQrCodeHex("40aace04");

        assertEquals(0x04, identity.identificationCode());
        assertEquals(13_544_000, identity.deviceNumber());
        assertEquals(0x04CEAA40L, identity.toPhysicalId());
        assertEquals("双路插座", identity.identificationLabel());
        assertEquals("04", identity.identificationCodeHex());
        assertEquals("40AACE04", identity.qrCodeHex());
        assertEquals(identity, DeviceIdentity.fromPhysicalId(0x04CEAA40L));
    }

    @Test
    void decodesTheSecondEditionSamplePhysicalId() {
        DeviceIdentity identity = DeviceIdentity.fromPhysicalId(0x04AB373BL);

        assertEquals(0x04, identity.identificationCode());
        assertEquals(11_220_795, identity.deviceNumber());
        assertEquals("双路插座", identity.identificationLabel());
        assertEquals("3B37AB04", identity.qrCodeHex());
    }

    @Test
    void decodesTheThirdEditionSamplePhysicalId() {
        DeviceIdentity identity = DeviceIdentity.fromPhysicalId(0x09D62684L);

        assertEquals(0x09, identity.identificationCode());
        assertEquals(14_034_564, identity.deviceNumber());
        assertEquals("主机", identity.identificationLabel());
        assertEquals("8426D609", identity.qrCodeHex());
    }

    @Test
    void labelsIdentificationCodes() {
        assertEquals("单路插座", DeviceIdentity.fromPhysicalId(0x03_000001L).identificationLabel());
        assertEquals("10 路充电桩", new DeviceIdentity(0x05, 1).identificationLabel());
        assertEquals("16 路充电桩", new DeviceIdentity(0x06, 1).identificationLabel());
        assertEquals("12 路充电桩", new DeviceIdentity(0x07, 1).identificationLabel());
        assertEquals("主机", new DeviceIdentity(0x09, 1).identificationLabel());
        assertEquals("漏保主机", new DeviceIdentity(0x0A, 1).identificationLabel());
        assertEquals("未知识别码", new DeviceIdentity(0x01, 1).identificationLabel());
    }

    @Test
    void rejectsInvalidValues() {
        assertThrows(IllegalArgumentException.class, () -> new DeviceIdentity(-1, 1));
        assertThrows(IllegalArgumentException.class, () -> new DeviceIdentity(256, 1));
        assertThrows(IllegalArgumentException.class, () -> new DeviceIdentity(4, 0x100_0000));
        assertThrows(IllegalArgumentException.class, () -> DeviceIdentity.fromPhysicalId(0x1_0000_0000L));
        assertThrows(IllegalArgumentException.class, () -> DeviceIdentity.fromQrCodeHex("1234"));
        assertThrows(IllegalArgumentException.class, () -> DeviceIdentity.fromQrCodeHex("ZZZZZZZZ"));
    }
}
