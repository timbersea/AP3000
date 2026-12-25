package com.ap3000.protocol.second.codec;

import com.ap3000.protocol.TestSupport;
import com.ap3000.protocol.command.PayloadCodec;
import com.ap3000.protocol.command.ProtocolDataException;
import com.ap3000.protocol.frame.DnyFrame;
import com.ap3000.protocol.frame.DnyFrameCodec;
import com.ap3000.protocol.second.model.CabinetStopAck72;
import com.ap3000.protocol.second.model.CardParams86;
import com.ap3000.protocol.second.model.CardSwipe02;
import com.ap3000.protocol.second.model.CardSwipeResponse;
import com.ap3000.protocol.second.model.ChargeCommand;
import com.ap3000.protocol.second.model.ChargeCommandAck;
import com.ap3000.protocol.second.model.ChargeComplete43;
import com.ap3000.protocol.second.model.DeviceHeartbeat01;
import com.ap3000.protocol.second.model.DeviceHeartbeat21;
import com.ap3000.protocol.second.model.DeviceRegistration20;
import com.ap3000.protocol.second.model.EepromReadResponse8B;
import com.ap3000.protocol.second.model.MaxChargeParams85;
import com.ap3000.protocol.second.model.ModifyCharge8A;
import com.ap3000.protocol.second.model.OrderConfirm04;
import com.ap3000.protocol.second.model.OrderNumber;
import com.ap3000.protocol.second.model.PowerHeartbeat06;
import com.ap3000.protocol.second.model.RuntimeParams11;
import com.ap3000.protocol.second.model.RuntimeParams12;
import com.ap3000.protocol.second.model.Settlement03;
import com.ap3000.protocol.second.model.VoiceCommand89;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecondEditionPayloadCodecTest {

    private static final String HEARTBEAT_01 = "44 4E 59 1D 00 3B 37 AB 04 B9 00 01 7E 00 8C 08 02 00 03 "
            + "00 00 E4 00 00 00 3B 02 29 07 02 20 00 6D 05";
    private static final String REGISTER_20 = "44 4E 59 13 00 3B 37 AB 04 B9 00 20 7E 00 02 14 21 00 00 00 E4 00 91 04";
    private static final String HEARTBEAT_21 = "44 4E 59 10 00 3B 37 AB 04 01 00 21 98 08 02 00 00 09 05 EE 02";
    private static final String CARD_REQUEST = "44 4E 59 11 00 3B 37 AB 04 01 00 02 7A 8D 05 DD 00 01 00 00 0A 04";
    private static final String CARD_RESPONSE = "44 4E 59 14 00 3B 37 AB 04 01 00 02 7A 8D 05 DD 00 00 10 27 00 00 01" +
            " 44 04";
    private static final String SETTLEMENT = "44 4E 59 28 00 3B 37 AB 04 01 00 03 10 0E E8 03 30 00 01 01 "
            + "00 00 00 00 01 20 19 09 01 18 00 00 13 00 30 38 01 02 03 04 05 E8 03 44 05";
    private static final String POWER_HEARTBEAT = "44 4E 59 32 00 3B 37 AB 04 0A 00 06 01 01 10 0E 30 00 01 "
            + "E8 03 B0 04 20 03 E8 03 20 19 09 01 18 00 00 13 00 30 38 01 02 03 04 05 01 00 E8 03 98 08 C7 01 55 00 " +
            "DA 08";
    private static final String CHARGE_COMMAND_LEGACY = "44 4E 59 26 00 3B 37 AB 04 02 00 82 00 64 01 00 00 01 01 "
            + "00 00 12 34 56 78 12 34 56 78 12 34 56 78 12 34 56 78 80 70 88 13 F8 08";
    private static final String CHARGE_ACK = "44 4E 59 1D 00 3B 37 AB 04 02 00 82 00 "
            + "12 34 56 78 12 34 56 78 12 34 56 78 12 34 56 78 01 00 00 FE 06";
    private static final String MAX_CHARGE_COMMAND = "44 4E 59 0D 00 3B 37 AB 04 02 00 85 A0 8C 20 4E 3A 04";
    private static final String CARD_PARAMS_COMMAND = "44 4E 59 16 00 3B 37 AB 04 02 00 86 00 15 91 85 19 18 80 "
            + "FF FF FF FF FF FF 80 0A";
    private static final String MODIFY_CHARGE_COMMAND = "44 4E 59 0D 00 3B 37 AB 04 02 00 8A 00 01 80 70 96 03";

    private static byte[] concat(byte[] first, byte[] second) {
        byte[] result = new byte[first.length + second.length];
        System.arraycopy(first, 0, result, 0, first.length);
        System.arraycopy(second, 0, result, first.length, second.length);
        return result;
    }

    @Test
    void decodesTheDocument01Heartbeat() {
        DnyFrame frame = DnyFrameCodec.decode(TestSupport.hex(HEARTBEAT_01));
        DeviceHeartbeat01 heartbeat = SecondEditionPayloadCodec.decodeDeviceHeartbeat01(frame.data());

        assertEquals(126, heartbeat.firmwareVersion());
        assertEquals(2188, heartbeat.voltage());
        assertEquals(2, heartbeat.portCount());
        assertEquals(List.of(0, 3), heartbeat.portStates());
        assertEquals(List.of(0, 228), heartbeat.currentPower());
        assertEquals(List.of(0, 571), heartbeat.peakPower());
        assertEquals(0x29, heartbeat.virtualId());
        assertEquals(7, heartbeat.signalStrength());
        assertEquals(2, heartbeat.deviceType());
        assertEquals(32, heartbeat.ambientTemperature());
        assertEquals(0, heartbeat.workMode());
        assertTrue(heartbeat.hasWorkMode());
    }

    @Test
    void acceptsTheDocumentV86HeartbeatWithoutWorkMode() {
        byte[] data = TestSupport.hex("7E 00 8C 08 01 01 00 00 00 00 29 07 02 20");
        DeviceHeartbeat01 heartbeat = SecondEditionPayloadCodec.decodeDeviceHeartbeat01(data);

        assertEquals(1, heartbeat.portCount());
        assertEquals(List.of(1), heartbeat.portStates());
        assertEquals(List.of(0), heartbeat.currentPower());
        assertEquals(List.of(0), heartbeat.peakPower());
        assertEquals(0x29, heartbeat.virtualId());
        assertEquals(-1, heartbeat.workMode());
        assertFalse(heartbeat.hasWorkMode());
    }

    @Test
    void decodesTheDocument20RegistrationAndKeepsExtraBytes() {
        DnyFrame frame = DnyFrameCodec.decode(TestSupport.hex(REGISTER_20));
        DeviceRegistration20 registration = SecondEditionPayloadCodec.decodeDeviceRegistration20(frame.data());

        assertEquals(126, registration.firmwareVersion());
        assertEquals(2, registration.portCount());
        assertEquals(0x14, registration.virtualId());
        assertEquals(0x21, registration.deviceType());
        assertEquals(0, registration.workMode());
        assertEquals(0, registration.powerBoardVersion());
        assertArrayEquals(TestSupport.hex("E4 00"), registration.extension());
    }

    @Test
    void encodesTheEightByteRegistrationTableShape() {
        DeviceRegistration20 registration = new DeviceRegistration20(126, 2, 0x14, 0x21, 0, 228, new byte[0]);
        byte[] data = SecondEditionPayloadCodec.encodeDeviceRegistration20(registration);

        assertEquals(8, data.length);
        assertEquals(registration, SecondEditionPayloadCodec.decodeDeviceRegistration20(data));
    }

    @Test
    void decodesTheDocument21Heartbeat() {
        DnyFrame frame = DnyFrameCodec.decode(TestSupport.hex(HEARTBEAT_21));
        DeviceHeartbeat21 heartbeat = SecondEditionPayloadCodec.decodeDeviceHeartbeat21(frame.data());

        assertEquals(2200, heartbeat.voltage());
        assertEquals(2, heartbeat.portCount());
        assertEquals(List.of(0, 0), heartbeat.portStates());
        assertEquals(9, heartbeat.signalStrength());
        assertEquals(5, heartbeat.ambientTemperature());
        assertEquals(-60.0, heartbeat.ambientTemperatureCelsius(), 0.0001);
    }

    @Test
    void decodesTheOlderEightByteCardSwipe() {
        DnyFrame frame = DnyFrameCodec.decode(TestSupport.hex(CARD_REQUEST));
        CardSwipe02 swipe = SecondEditionPayloadCodec.decodeCardSwipe02(frame.data());

        assertEquals(0xDD058D7AL, swipe.cardId());
        assertEquals(0, swipe.cardKind());
        assertEquals(1, swipe.port());
        assertEquals(0, swipe.balanceCardAmount());
        assertEquals(0, swipe.timestamp());
    }

    @Test
    void decodesTheDocumentCardAnswer() {
        DnyFrame frame = DnyFrameCodec.decode(TestSupport.hex(CARD_RESPONSE));
        CardSwipeResponse response = SecondEditionPayloadCodec.decodeCardSwipeResponse(frame.data());

        assertEquals(0xDD058D7AL, response.cardId());
        assertEquals(0, response.accountStatus());
        assertEquals(0, response.feeMode());
        assertEquals(10000, response.balanceOrValidity());
        assertEquals(1, response.port());
        assertTrue(response.success());
    }

    @Test
    void decodesTheDocumentSettlementExample() {
        DnyFrame frame = DnyFrameCodec.decode(TestSupport.hex(SETTLEMENT));
        Settlement03 settlement = SecondEditionPayloadCodec.decodeSettlement03(frame.data());

        assertEquals(3600, settlement.chargeDuration());
        assertEquals(1000, settlement.maxPower());
        assertEquals(48, settlement.energy());
        assertEquals(1, settlement.port());
        assertEquals(1, settlement.startMethod());
        assertEquals(0, settlement.cardOrCode());
        assertEquals(1, settlement.stopReason());
        assertEquals("20190901180000130030380102030405", settlement.orderNumber().toHex());
        assertEquals(1000, settlement.secondMaxPower());
        assertEquals(0, settlement.timestamp());
        assertEquals(0, settlement.occupancyDuration());
    }

    @Test
    void supportsCurrentSettlementAndPowerHeartbeatFields() {
        OrderNumber order = OrderNumber.fromHex("00112233445566778899AABBCCDDEEFF");
        Settlement03 settlement = new Settlement03(3600, 1000, 48, 1, 1, 0, 1,
                order, 1000, 1604934878L, 120);
        byte[] settlementData = SecondEditionPayloadCodec.encodeSettlement03(settlement);
        assertEquals(37, settlementData.length);
        assertEquals(settlement, SecondEditionPayloadCodec.decodeSettlement03(settlementData));

        PowerHeartbeat06 heartbeat = new PowerHeartbeat06(1, 1, 3600, 48, 1,
                1000, 1200, 800, 1000, order, 1, 1000, 2200, 455, 85, 0,
                1604934878L, 120);
        byte[] heartbeatData = SecondEditionPayloadCodec.encodePowerHeartbeat06(heartbeat);
        assertEquals(47, heartbeatData.length);
        assertEquals(heartbeat, SecondEditionPayloadCodec.decodePowerHeartbeat06(heartbeatData));
    }

    @Test
    void decodesTheDocumentPowerHeartbeatExample() {
        DnyFrame frame = DnyFrameCodec.decode(TestSupport.hex(POWER_HEARTBEAT));
        PowerHeartbeat06 heartbeat = SecondEditionPayloadCodec.decodePowerHeartbeat06(frame.data());

        assertEquals(1, heartbeat.port());
        assertEquals(1, heartbeat.portStatus());
        assertEquals(3600, heartbeat.chargeDuration());
        assertEquals(48, heartbeat.cumulativeEnergy());
        assertEquals(1000, heartbeat.realtimePower());
        assertEquals(1200, heartbeat.intervalMaxPower());
        assertEquals(800, heartbeat.intervalMinPower());
        assertEquals(1000, heartbeat.intervalAveragePower());
        assertEquals("20190901180000130030380102030405", heartbeat.orderNumber().toHex());
        assertEquals(1, heartbeat.intervalEnergy());
        assertEquals(1000, heartbeat.peakPower());
        assertEquals(2200, heartbeat.voltage());
        assertEquals(455, heartbeat.current());
        assertEquals(0.455, heartbeat.currentAmperes(), 0.0001);
        assertEquals(85, heartbeat.ambientTemperature());
        assertEquals(20.0, heartbeat.ambientTemperatureCelsius(), 0.0001);
        assertEquals(0, heartbeat.portTemperature());
        assertEquals(0, heartbeat.timestamp());
        assertEquals(0, heartbeat.occupancyDuration());
    }

    @Test
    void encodesBaseAndExtendedChargeCommands() {
        OrderNumber order = OrderNumber.fromHex("12345678123456781234567812345678");
        ChargeCommand base = new ChargeCommand(0, 356, 1, 1, 0, order,
                28800, 5000, 1, 0, 0, 0, null, null);
        ChargeCommand extended = new ChargeCommand(0, 356, 1, 1, 0, order,
                28800, 5000, 1, 0, 0, 0, 1, 1);

        assertEquals(34, SecondEditionPayloadCodec.encodeChargeCommand82(base).length);
        assertEquals(36, SecondEditionPayloadCodec.encodeChargeCommand82(extended).length);
        assertEquals(base, SecondEditionPayloadCodec.decodeChargeCommand82(
                SecondEditionPayloadCodec.encodeChargeCommand82(base)));
        assertEquals(extended, SecondEditionPayloadCodec.decodeChargeCommand82(
                SecondEditionPayloadCodec.encodeChargeCommand82(extended)));
        assertTrue(extended.hasExtendedFlags());
    }

    @Test
    void decodesTheClearlyOlderDocumentChargeCommandExample() {
        DnyFrame frame = DnyFrameCodec.decode(TestSupport.hex(CHARGE_COMMAND_LEGACY));
        ChargeCommand command = SecondEditionPayloadCodec.decodeChargeCommand82(frame.data());

        assertEquals(0, command.feeMode());
        assertEquals(356, command.balanceOrValidity());
        assertEquals(1, command.port());
        assertEquals(1, command.chargeCommand());
        assertEquals(0, command.chargeDurationOrEnergy());
        assertEquals("12345678123456781234567812345678", command.orderNumber().toHex());
        assertEquals(28800, command.maxChargeDuration());
        assertEquals(5000, command.maxChargePower());
        assertEquals(0, command.qrLight());
        assertEquals(0, command.longChargeMode());
        assertEquals(0, command.extraFloatTime());
        assertEquals(0, command.skipShortCircuitCheck());
        assertFalse(command.hasExtendedFlags());
    }

    @Test
    void decodesTheDocumentChargeAnswer() {
        DnyFrame frame = DnyFrameCodec.decode(TestSupport.hex(CHARGE_ACK));
        ChargeCommandAck answer = SecondEditionPayloadCodec.decodeChargeCommandAck82(frame.data());

        assertTrue(answer.success());
        assertEquals("12345678123456781234567812345678", answer.orderNumber().toHex());
        assertEquals(1, answer.port());
        assertEquals(0, answer.pendingPorts());
    }

    @Test
    void encodesRuntimeParameterDefaultsAndDocumentExamples() {
        RuntimeParams11 params11 = RuntimeParams11.defaults();
        byte[] data11 = SecondEditionPayloadCodec.encodeRuntimeParams11(params11);
        assertEquals(11, data11.length);
        assertEquals(params11, SecondEditionPayloadCodec.decodeRuntimeParams11(data11));

        RuntimeParams12 params12 = RuntimeParams12.defaults();
        byte[] data12 = SecondEditionPayloadCodec.encodeRuntimeParams12(params12);
        assertEquals(23, data12.length);
        assertEquals(params12, SecondEditionPayloadCodec.decodeRuntimeParams12(data12));

        DnyFrame maxCharge = DnyFrameCodec.decode(TestSupport.hex(MAX_CHARGE_COMMAND));
        MaxChargeParams85 maxParams = SecondEditionPayloadCodec.decodeMaxChargeParams85(maxCharge.data());
        assertEquals(36000, maxParams.maxChargeTime());
        assertEquals(20000, maxParams.maxChargePower());
        assertArrayEquals(TestSupport.hex("A0 8C 20 4E"),
                SecondEditionPayloadCodec.encodeMaxChargeParams85(maxParams));

        DnyFrame cardParamsFrame = DnyFrameCodec.decode(TestSupport.hex(CARD_PARAMS_COMMAND));
        CardParams86 cardParams = SecondEditionPayloadCodec.decodeCardParams86(cardParamsFrame.data());
        assertEquals(CardParams86.defaults(), cardParams);
        assertArrayEquals(TestSupport.hex("00 15 91 85 19 18 80 FF FF FF FF FF FF"),
                SecondEditionPayloadCodec.encodeCardParams86(cardParams));

        DnyFrame modifyFrame = DnyFrameCodec.decode(TestSupport.hex(MODIFY_CHARGE_COMMAND));
        ModifyCharge8A modify = SecondEditionPayloadCodec.decodeModifyCharge8A(modifyFrame.data());
        assertEquals(new ModifyCharge8A(0, 1, 0x7080), modify);
        assertArrayEquals(TestSupport.hex("00 01 80 70"),
                SecondEditionPayloadCodec.encodeModifyCharge8A(modify));
    }

    @Test
    void roundTripsQrCodeEepromCabinetAndLocatePayloads() {
        var qr = new com.ap3000.protocol.second.model.QrCodeConfig8E(1, "http://example.test/qr");
        byte[] qrData = SecondEditionPayloadCodec.encodeQrCodeConfig8E(qr);
        assertEquals(76, qrData.length);
        assertEquals(qr, SecondEditionPayloadCodec.decodeQrCodeConfig8E(qrData));

        assertArrayEquals(TestSupport.hex("34 12 20"),
                SecondEditionPayloadCodec.encodeReadEeprom8B(0x1234, 32));
        EepromReadResponse8B read = new EepromReadResponse8B(0, new byte[]{1, 2, 3});
        assertEquals(read.success(), SecondEditionPayloadCodec.decodeEepromReadResponse8B(
                SecondEditionPayloadCodec.encodeReadEepromAnswer8B(read)).success());
        assertArrayEquals(new byte[]{1, 2, 3}, SecondEditionPayloadCodec.decodeEepromReadResponse8B(
                SecondEditionPayloadCodec.encodeReadEepromAnswer8B(read)).data());

        byte[] writeData = SecondEditionPayloadCodec.encodeWriteEeprom8C(0x1234, new byte[]{1, 2, 3});
        assertArrayEquals(TestSupport.hex("34 12 03 01 02 03"), writeData);

        OrderNumber order = OrderNumber.fromHex("000102030405060708090A0B0C0D0E0F");
        assertArrayEquals(concat(TestSupport.hex("01"), order.bytes()),
                SecondEditionPayloadCodec.encodeCabinetStop72(1, order));
        CabinetStopAck72 cabinetAck = SecondEditionPayloadCodec.decodeCabinetStopAck72(
                concat(TestSupport.hex("00"), order.bytes()));
        assertEquals(0, cabinetAck.result());
        assertEquals(order, cabinetAck.orderNumber());

        byte[] tempQr = new byte[200];
        tempQr[0] = 'h';
        tempQr[1] = 'i';
        assertArrayEquals(tempQr, SecondEditionPayloadCodec.encodeTemporaryQr95(new byte[]{'h', 'i'}));
        assertEquals(5, SecondEditionPayloadCodec.decodeLocateDevice96(
                SecondEditionPayloadCodec.encodeLocateDevice96(5)));
    }

    @Test
    void roundTripsVoiceAndOrderConfirmations() {
        VoiceCommand89 voice = new VoiceCommand89(true, new byte[]{1, 2, 3});
        byte[] encoded = SecondEditionPayloadCodec.encodeVoiceCommand89(voice);
        assertArrayEquals(TestSupport.hex("01 03 01 02 03"), encoded);
        assertEquals(voice, SecondEditionPayloadCodec.decodeVoiceCommand89(encoded));

        OrderNumber order = OrderNumber.fromHex("00112233445566778899AABBCCDDEEFF");
        OrderConfirm04 confirm = new OrderConfirm04(1, 1, 0x11223344L, 3600, order);
        byte[] data = SecondEditionPayloadCodec.encodeOrderConfirm04(confirm);
        assertEquals(24, data.length);
        assertEquals(confirm, SecondEditionPayloadCodec.decodeOrderConfirm04(data));
    }

    @Test
    void buildsTheOptionalE0ChecksumPacket() {
        byte[] firmware = {1, 2, 3, 4, (byte) 0xFF};
        byte[] checksum = SecondEditionPayloadCodec.buildUpgradeChecksumPacket(firmware, 0x21, 0x0102);

        assertEquals(200, checksum.length);
        assertTrue(SecondEditionPayloadCodec.isChecksumPacket(checksum));
        assertArrayEquals(TestSupport.hex("A1 A2 A3 A4 A5 A6 A7 A8"), java.util.Arrays.copyOf(checksum, 8));
        long expectedSum = 1 + 2 + 3 + 4 + 0xFF;
        long actualSum = (checksum[8] & 0xFFL)
                | ((checksum[9] & 0xFFL) << 8)
                | ((checksum[10] & 0xFFL) << 16)
                | ((checksum[11] & 0xFFL) << 24);
        assertEquals(expectedSum, actualSum);
        assertEquals(0x21, checksum[12] & 0xFF);
        assertEquals(0x02, checksum[13] & 0xFF);
        assertEquals(0x01, checksum[14] & 0xFF);
        for (int i = 15; i < checksum.length; i++) {
            assertEquals(0, checksum[i]);
        }
    }

    @Test
    void decodesTheDocument81QueryAnd22Time() {
        assertArrayEquals(new byte[0], DnyFrameCodec.decode(TestSupport.hex(
                "44 4E 59 09 00 3B 37 AB 04 01 00 81 97 02")).data());
        DnyFrame timeRequest = DnyFrameCodec.decode(TestSupport.hex(
                "44 4E 59 09 00 3B 37 AB 04 B9 00 22 F0 02"));
        assertEquals(0, timeRequest.data().length);
        DnyFrame timeAnswer = DnyFrameCodec.decode(TestSupport.hex(
                "44 4E 59 0D 00 3B 37 AB 04 B9 00 22 09 0E A9 5F 13 04"));
        assertEquals(0x5FA90E09L, PayloadCodec.decodeTimeSync(timeAnswer.data()));
    }

    @Test
    void rejectsAFrameWithBadSecondEditionDataLength() {
        assertThrows(ProtocolDataException.class,
                () -> SecondEditionPayloadCodec.decodeDeviceHeartbeat21(new byte[1]));
    }
}
