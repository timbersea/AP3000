package com.ap3000.protocol.server;

import com.ap3000.protocol.TestSupport;
import com.ap3000.protocol.command.Command;
import com.ap3000.protocol.command.PayloadCodec;
import com.ap3000.protocol.frame.DnyFrame;
import com.ap3000.protocol.frame.DnyFrameCodec;
import com.ap3000.protocol.model.CommandAck;
import com.ap3000.protocol.model.UpgradePacket;
import com.ap3000.protocol.second.codec.SecondEditionPayloadCodec;
import com.ap3000.protocol.second.model.AlarmPush42;
import com.ap3000.protocol.second.model.CabinetHeartbeat41;
import com.ap3000.protocol.second.model.CabinetStopAck72;
import com.ap3000.protocol.second.model.CardSwipe02;
import com.ap3000.protocol.second.model.CardSwipeResponse;
import com.ap3000.protocol.second.model.ChargeCommand;
import com.ap3000.protocol.second.model.ChargeCommandAck;
import com.ap3000.protocol.second.model.ChargeComplete43;
import com.ap3000.protocol.second.model.DeviceHeartbeat01;
import com.ap3000.protocol.second.model.DeviceRegistration20;
import com.ap3000.protocol.second.model.EepromReadResponse8B;
import com.ap3000.protocol.second.model.OrderNumber;
import com.ap3000.protocol.second.model.PortPush44;
import com.ap3000.protocol.second.model.PowerHeartbeat06;
import com.ap3000.protocol.second.model.RuntimeParams11;
import com.ap3000.protocol.second.model.Settlement03;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecondEditionIntegrationTest {

    private static final long PHYSICAL_ID = 0x04AB373BL;
    private static final Instant FIXED_NOW = Instant.ofEpochSecond(1604934878L);

    private static final String HEARTBEAT_01 = "44 4E 59 1D 00 3B 37 AB 04 B9 00 01 7E 00 8C 08 02 00 03 "
            + "00 00 E4 00 00 00 3B 02 29 07 02 20 00 6D 05";
    private static final String REGISTER_20 = "44 4E 59 13 00 3B 37 AB 04 B9 00 20 7E 00 02 14 21 00 00 00 E4 00 91 04";
    private static final String HEARTBEAT_21 = "44 4E 59 10 00 3B 37 AB 04 01 00 21 98 08 02 00 00 09 05 EE 02";
    private static final String SETTLEMENT_03 = "44 4E 59 28 00 3B 37 AB 04 01 00 03 10 0E E8 03 30 00 01 01 "
            + "00 00 00 00 01 20 19 09 01 18 00 00 13 00 30 38 01 02 03 04 05 E8 03 44 05";
    private static final String POWER_HEARTBEAT_06 = "44 4E 59 32 00 3B 37 AB 04 0A 00 06 01 01 10 0E 30 00 01 "
            + "E8 03 B0 04 20 03 E8 03 20 19 09 01 18 00 00 13 00 30 38 01 02 03 04 05 01 00 E8 03 98 08 C7 01 55 00 " +
            "DA 08";
    private static final String TIME_REQUEST_22 = "44 4E 59 09 00 3B 37 AB 04 B9 00 22 F0 02";

    private static ProtocolServer newServer(CardSwipeHandler cardHandler,
                                            SecondEditionFirmwareProvider firmwareProvider) {
        return newServer(cardHandler, firmwareProvider, Duration.ofSeconds(2));
    }

    private static ProtocolServer newServer(CardSwipeHandler cardHandler,
                                            SecondEditionFirmwareProvider firmwareProvider,
                                            Duration firmwareTimeout) {
        ProtocolServerConfig config = ProtocolServerConfig.builder()
                .port(0)
                .sendInterval(Duration.ZERO)
                .commandTimeout(Duration.ofSeconds(2))
                .commandRetries(1)
                .firmwareTimeout(firmwareTimeout)
                .firmwareRetries(2)
                .legacyFirmwareRetries(2)
                .clock(Clock.fixed(FIXED_NOW, ZoneOffset.UTC))
                .build();
        return new ProtocolServer(config, FirmwareProvider.empty(), FskConfigProvider.empty(),
                cardHandler, firmwareProvider).start();
    }

    private static void register(DeviceTestClient client) throws Exception {
        client.write(TestSupport.ascii("89860413161892009275"));
        client.write(TestSupport.hex(TIME_REQUEST_22));
        DnyFrame timeAnswer = client.readFrame();
        assertEquals(Command.GET_SERVER_TIME_22.code(), timeAnswer.command());
        assertEquals(1604934878L, PayloadCodec.decodeTimeSync(timeAnswer.data()));
    }

    private static void assertAck(DnyFrame ack, Command expectedCommand, int expectedMessageId) {
        assertEquals(expectedCommand.code(), ack.command());
        assertEquals(expectedMessageId, ack.messageId());
        assertArrayEquals(new byte[]{0}, ack.data());
    }

    private static DnyFrame upgradeAck(DnyFrame packetFrame, int packetNumber) {
        return new DnyFrame(packetFrame.physicalId(), packetFrame.messageId(), packetFrame.command(),
                SecondEditionPayloadCodec.encodeUpgradeResponse(0, packetNumber));
    }

    private static byte[] pattern(int length) {
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++) {
            bytes[i] = (byte) (i * 17 + 3);
        }
        return bytes;
    }

    private static byte[] expectedChunk(byte[] firmware, int packetNumber, int chunkSize, byte padding) {
        byte[] chunk = new byte[chunkSize];
        Arrays.fill(chunk, padding);
        int offset = (packetNumber - 1) * chunkSize;
        int remaining = Math.min(chunkSize, firmware.length - offset);
        if (remaining > 0) {
            System.arraycopy(firmware, offset, chunk, 0, remaining);
        }
        return chunk;
    }

    private static byte[] concat(byte[] first, byte[] second) {
        byte[] result = new byte[first.length + second.length];
        System.arraycopy(first, 0, result, 0, first.length);
        System.arraycopy(second, 0, result, first.length, second.length);
        return result;
    }

    @Test
    void repliesToTheSecondEditionHeartbeatsRegistrationAndTime() throws Exception {
        try (ProtocolServer server = newServer(CardSwipeHandler.denyAll(), SecondEditionFirmwareProvider.empty());
             DeviceTestClient client = new DeviceTestClient(server.port())) {
            client.write(TestSupport.ascii("89860413161892009275"));

            DnyFrame heartbeatFrame = DnyFrameCodec.decode(TestSupport.hex(HEARTBEAT_01));
            client.send(heartbeatFrame);
            assertAck(client.readFrame(), Command.DEVICE_HEARTBEAT_01, heartbeatFrame.messageId());

            DnyFrame registrationFrame = DnyFrameCodec.decode(TestSupport.hex(REGISTER_20));
            client.send(registrationFrame);
            assertAck(client.readFrame(), Command.DEVICE_REGISTER_20, registrationFrame.messageId());

            DnyFrame heartbeat21Frame = DnyFrameCodec.decode(TestSupport.hex(HEARTBEAT_21));
            client.send(heartbeat21Frame);
            assertAck(client.readFrame(), Command.DEVICE_HEARTBEAT_21, heartbeat21Frame.messageId());

            client.write(TestSupport.hex(TIME_REQUEST_22));
            DnyFrame timeAnswer = client.readFrame();
            assertEquals(Command.GET_SERVER_TIME_22.code(), timeAnswer.command());
            assertEquals(1604934878L, PayloadCodec.decodeTimeSync(timeAnswer.data()));

            DeviceSession session = server.findSession(PHYSICAL_ID).orElseThrow();
            DeviceHeartbeat01 heartbeat = session.lastDeviceHeartbeat01();
            assertEquals(126, heartbeat.firmwareVersion());
            assertEquals(List.of(0, 3), heartbeat.portStates());
            DeviceRegistration20 registration = session.lastDeviceRegistration20();
            assertEquals(0x21, registration.deviceType());
            assertArrayEquals(TestSupport.hex("E4 00"), registration.extension());
            assertEquals(2200, session.lastDeviceHeartbeat21().voltage());
        }
    }

    @Test
    void answersCardSwipeWithTheConfiguredBusinessPolicy() throws Exception {
        CardSwipeHandler handler = (session, swipe) -> new CardSwipeResponse(
                swipe.cardId(), 0, 2, 12345, swipe.port());
        try (ProtocolServer server = newServer(handler, SecondEditionFirmwareProvider.empty());
             DeviceTestClient client = new DeviceTestClient(server.port())) {
            client.write(TestSupport.ascii("89860413161892009275"));

            CardSwipe02 swipe = new CardSwipe02(0x11223344L, 1, 3, 0, 1604934878L);
            DnyFrame request = new DnyFrame(PHYSICAL_ID, 0x1234, Command.CARD_SWIPE_02.code(),
                    SecondEditionPayloadCodec.encodeCardSwipe02(swipe));
            client.send(request);
            DnyFrame answer = client.readFrame();
            assertEquals(Command.CARD_SWIPE_02.code(), answer.command());
            assertEquals(request.messageId(), answer.messageId());
            CardSwipeResponse response = SecondEditionPayloadCodec.decodeCardSwipeResponse(answer.data());
            assertTrue(response.success());
            assertEquals(swipe.cardId(), response.cardId());
            assertEquals(2, response.feeMode());
            assertEquals(12345, response.balanceOrValidity());
            assertEquals(3, response.port());
        }
    }

    @Test
    void acksSettlementAndOrderConfirmationAndIgnoresTheNoResponseUploads() throws Exception {
        try (ProtocolServer server = newServer(CardSwipeHandler.denyAll(), SecondEditionFirmwareProvider.empty());
             DeviceTestClient client = new DeviceTestClient(server.port())) {
            client.write(TestSupport.ascii("89860413161892009275"));

            DnyFrame settlementFrame = DnyFrameCodec.decode(TestSupport.hex(SETTLEMENT_03));
            client.send(settlementFrame);
            DnyFrame settlementAck = client.readFrame();
            assertEquals(Command.SETTLEMENT_03.code(), settlementAck.command());
            assertArrayEquals(new byte[]{0}, settlementAck.data());

            OrderNumber order = OrderNumber.fromHex("00112233445566778899AABBCCDDEEFF");
            DnyFrame confirmation = new DnyFrame(PHYSICAL_ID, 0x0102, Command.ORDER_CONFIRM_04.code(),
                    SecondEditionPayloadCodec.encodeOrderConfirm04(
                            new com.ap3000.protocol.second.model.OrderConfirm04(2, 1, 0x11223344L, 120, order)));
            client.send(confirmation);
            DnyFrame confirmationAck = client.readFrame();
            assertEquals(Command.ORDER_CONFIRM_04.code(), confirmationAck.command());
            assertArrayEquals(new byte[]{2, 0}, confirmationAck.data());

            client.send(DnyFrameCodec.decode(TestSupport.hex(POWER_HEARTBEAT_06)));
            client.send(new DnyFrame(PHYSICAL_ID, 0x0103, Command.CABINET_HEARTBEAT_41.code(),
                    SecondEditionPayloadCodec.encodeCabinetHeartbeat41(
                            new CabinetHeartbeat41(2, 0x01020304L, 0x0A0B0C0DL))));
            client.send(new DnyFrame(PHYSICAL_ID, 0x0104, Command.ALARM_PUSH_42.code(),
                    SecondEditionPayloadCodec.encodeAlarmPush42(new AlarmPush42(1))));
            client.send(new DnyFrame(PHYSICAL_ID, 0x0105, Command.CHARGE_COMPLETE_43.code(),
                    SecondEditionPayloadCodec.encodeChargeComplete43(
                            new ChargeComplete43(3600, 1000, 48, 1, 1, 0, 1, order))));
            client.send(new DnyFrame(PHYSICAL_ID, 0x0106, Command.PORT_PUSH_44.code(),
                    SecondEditionPayloadCodec.encodePortPush44(new PortPush44(1, 2, order))));
            client.expectNoData(250);

            client.write(TestSupport.hex(TIME_REQUEST_22));
            assertEquals(Command.GET_SERVER_TIME_22.code(), client.readFrame().command());
            DeviceSession session = server.findSession(PHYSICAL_ID).orElseThrow();
            assertEquals(3600, session.lastSettlement03().chargeDuration());
            assertEquals(3600, session.lastPowerHeartbeat06().chargeDuration());
            assertEquals(0x01020304L, session.lastCabinetHeartbeat41().doorStatus());
            assertEquals(1, session.lastAlarmPush42().pushType());
            assertEquals(2, session.lastPortPush44().port());
        }
    }

    @Test
    void sendsChargeQueryAndEepromCommandsAndDecodesComplexAnswers() throws Exception {
        try (ProtocolServer server = newServer(CardSwipeHandler.denyAll(), SecondEditionFirmwareProvider.empty());
             DeviceTestClient client = new DeviceTestClient(server.port())) {
            register(client);

            OrderNumber order = OrderNumber.fromHex("12345678123456781234567812345678");
            ChargeCommand command = new ChargeCommand(0, 356, 1, 1, 0, order,
                    28800, 5000, 1, 0, 0, 0, 1, 1);
            CompletableFuture<ChargeCommandAck> chargeFuture =
                    server.control().byPhysicalId(PHYSICAL_ID).charge(command);
            DnyFrame chargeFrame = client.readFrame();
            assertEquals(Command.CHARGE_CONTROL_82.code(), chargeFrame.command());
            assertEquals(36, chargeFrame.data().length);
            assertEquals(command, SecondEditionPayloadCodec.decodeChargeCommand82(chargeFrame.data()));
            ChargeCommandAck chargeAnswer = new ChargeCommandAck(0, order, 1, 0);
            client.send(new DnyFrame(chargeFrame.physicalId(), chargeFrame.messageId(),
                    chargeFrame.command(), SecondEditionPayloadCodec.encodeChargeCommandAck82(chargeAnswer)));
            assertEquals(chargeAnswer, chargeFuture.get(2, TimeUnit.SECONDS));

            CompletableFuture<RuntimeParams11> queryFuture =
                    server.control().byPhysicalId(PHYSICAL_ID).queryRuntimeParams11();
            DnyFrame queryFrame = client.readFrame();
            assertEquals(Command.QUERY_RUNTIME_PARAMS_11_90.code(), queryFrame.command());
            RuntimeParams11 params = RuntimeParams11.defaults();
            client.send(new DnyFrame(queryFrame.physicalId(), queryFrame.messageId(), queryFrame.command(),
                    SecondEditionPayloadCodec.encodeRuntimeParams11(params)));
            assertEquals(params, queryFuture.get(2, TimeUnit.SECONDS));

            CompletableFuture<EepromReadResponse8B> eepromFuture =
                    server.control().byPhysicalId(PHYSICAL_ID).readEeprom(0x1234, 2);
            DnyFrame eepromFrame = client.readFrame();
            assertEquals(Command.READ_EEPROM_8B.code(), eepromFrame.command());
            assertArrayEquals(TestSupport.hex("34 12 02"), eepromFrame.data());
            EepromReadResponse8B readAnswer = new EepromReadResponse8B(0, new byte[]{(byte) 0xAA, (byte) 0xBB});
            client.send(new DnyFrame(eepromFrame.physicalId(), eepromFrame.messageId(), eepromFrame.command(),
                    SecondEditionPayloadCodec.encodeReadEepromAnswer8B(readAnswer)));
            EepromReadResponse8B actual = eepromFuture.get(2, TimeUnit.SECONDS);
            assertTrue(actual.success());
            assertArrayEquals(new byte[]{(byte) 0xAA, (byte) 0xBB}, actual.data());

            server.control().byPhysicalId(PHYSICAL_ID).queryDeviceStatus();
            assertEquals(Command.QUERY_DEVICE_STATUS_81.code(), client.readFrame().command());
        }
    }

    @Test
    void sendsE0UpgradeWithOptionalChecksumPacket() throws Exception {
        byte[] firmware = pattern(250);
        SecondEditionUpgradeSpec spec = SecondEditionUpgradeSpec.e0(
                new FirmwareImage("sub.bin", firmware), 0x21, 0x0102, true);
        try (ProtocolServer server = newServer(CardSwipeHandler.denyAll(), SecondEditionFirmwareProvider.empty());
             DeviceTestClient client = new DeviceTestClient(server.port())) {
            register(client);

            CompletableFuture<Void> upgrade =
                    server.control().byPhysicalId(PHYSICAL_ID).startSecondEditionUpgrade(spec);
            for (int packetNumber = 1; packetNumber <= 3; packetNumber++) {
                DnyFrame packetFrame = client.readFrame();
                assertEquals(Command.UPGRADE_SUB_DEVICE_E0.code(), packetFrame.command());
                assertEquals(204, packetFrame.data().length);
                UpgradePacket packet = PayloadCodec.decodeUpgradePacket(packetFrame.data(), 200);
                assertEquals(3, packet.totalPackets());
                assertEquals(packetNumber, packet.currentPacket());
                if (packetNumber <= 2) {
                    assertArrayEquals(expectedChunk(firmware, packetNumber, 200, (byte) 0xFF),
                            packet.firmwareChunk());
                } else {
                    assertTrue(SecondEditionPayloadCodec.isChecksumPacket(packet.firmwareChunk()));
                    assertArrayEquals(SecondEditionPayloadCodec.buildUpgradeChecksumPacket(
                            firmware, 0x21, 0x0102), packet.firmwareChunk());
                }
                client.send(upgradeAck(packetFrame, packetNumber));
            }
            upgrade.get(3, TimeUnit.SECONDS);
            client.expectNoData(250);
        }
    }

    @Test
    void startsF8UpgradeWhenTheDeviceSends05AndUsesTheConfiguredProvider() throws Exception {
        byte[] firmware = pattern(300);
        SecondEditionUpgradeSpec spec = SecondEditionUpgradeSpec.f8(new FirmwareImage("legacy.bin", firmware));
        try (ProtocolServer server = newServer(CardSwipeHandler.denyAll(), SecondEditionFirmwareProvider.fixed(spec));
             DeviceTestClient client = new DeviceTestClient(server.port())) {
            register(client);

            client.send(new DnyFrame(PHYSICAL_ID, 0x7777, Command.REQUEST_LEGACY_UPGRADE_05.code(), new byte[0]));
            for (int packetNumber = 1; packetNumber <= 2; packetNumber++) {
                DnyFrame packetFrame = client.readFrame();
                assertEquals(Command.UPGRADE_LEGACY_F8.code(), packetFrame.command());
                assertEquals(260, packetFrame.data().length);
                UpgradePacket packet = PayloadCodec.decodeUpgradePacket(packetFrame.data(), 256);
                assertEquals(2, packet.totalPackets());
                assertEquals(packetNumber, packet.currentPacket());
                assertArrayEquals(expectedChunk(firmware, packetNumber, 256, (byte) 0xFF),
                        packet.firmwareChunk());
                client.send(upgradeAck(packetFrame, packetNumber));
            }
            client.expectNoData(250);
        }
    }

    @Test
    void resolvesControlTargetsByQrDeviceNumberAndIdentificationCode() throws Exception {
        try (ProtocolServer server = newServer(CardSwipeHandler.denyAll(), SecondEditionFirmwareProvider.empty());
             DeviceTestClient client = new DeviceTestClient(server.port())) {
            register(client);

            // Physical id 0x04AB373B has device number 0xAB373B = 11220795.
            DeviceControl byNumber = server.control().byDeviceNumber(11_220_795);
            assertEquals(PHYSICAL_ID, byNumber.physicalId());
            assertEquals(0x04, byNumber.identity().identificationCode());
            CompletableFuture<CommandAck> reset = byNumber.resetDevice();
            DnyFrame resetCommand = client.readFrame();
            assertEquals(Command.RESET_DEVICE_87.code(), resetCommand.command());
            client.send(new DnyFrame(resetCommand.physicalId(), resetCommand.messageId(),
                    resetCommand.command(), PayloadCodec.encodeCommandAck(0)));
            assertTrue(reset.get(2, TimeUnit.SECONDS).success());

            // A different identification code with the same 24-bit QR number.
            try (DeviceTestClient collisionClient = new DeviceTestClient(server.port())) {
                DnyFrame sample = DnyFrameCodec.decode(TestSupport.hex(REGISTER_20));
                DnyFrame collision = new DnyFrame(0x09AB373BL, 0x4321, sample.command(), sample.data());
                collisionClient.send(collision);
                assertEquals(Command.DEVICE_REGISTER_20.code(), collisionClient.readFrame().command());

                assertThrows(IllegalStateException.class,
                        () -> server.control().byDeviceNumber(11_220_795));
                assertEquals(2, server.control().findAllByDeviceNumber(11_220_795).size());

                CompletableFuture<CommandAck> typedReset =
                        server.control().byDeviceNumber(11_220_795, 0x04).resetDevice();
                DnyFrame typedCommand = client.readFrame();
                assertEquals(Command.RESET_DEVICE_87.code(), typedCommand.command());
                client.send(new DnyFrame(typedCommand.physicalId(), typedCommand.messageId(),
                        typedCommand.command(), PayloadCodec.encodeCommandAck(0)));
                assertTrue(typedReset.get(2, TimeUnit.SECONDS).success());
            }
        }
    }

    @Test
    void sendsRuntimeParameterAndCabinetStopCommands() throws Exception {
        try (ProtocolServer server = newServer(CardSwipeHandler.denyAll(), SecondEditionFirmwareProvider.empty());
             DeviceTestClient client = new DeviceTestClient(server.port())) {
            register(client);

            RuntimeParams11 params = RuntimeParams11.defaults();
            CompletableFuture<CommandAck> paramsFuture =
                    server.control().byPhysicalId(PHYSICAL_ID).setRuntimeParams11(params);
            DnyFrame paramsFrame = client.readFrame();
            assertEquals(Command.SET_RUNTIME_PARAMS_11_83.code(), paramsFrame.command());
            assertArrayEquals(SecondEditionPayloadCodec.encodeRuntimeParams11(params), paramsFrame.data());
            client.send(new DnyFrame(paramsFrame.physicalId(), paramsFrame.messageId(),
                    paramsFrame.command(), PayloadCodec.encodeCommandAck(0)));
            assertTrue(paramsFuture.get(2, TimeUnit.SECONDS).success());

            OrderNumber order = OrderNumber.fromHex("00112233445566778899AABBCCDDEEFF");
            CompletableFuture<CabinetStopAck72> stopFuture =
                    server.control().byPhysicalId(PHYSICAL_ID).stopCabinetCharge(2, order);
            DnyFrame stopFrame = client.readFrame();
            assertEquals(Command.CABINET_STOP_72.code(), stopFrame.command());
            assertArrayEquals(SecondEditionPayloadCodec.encodeCabinetStop72(2, order), stopFrame.data());
            client.send(new DnyFrame(stopFrame.physicalId(), stopFrame.messageId(), stopFrame.command(),
                    concat(TestSupport.hex("00"), order.bytes())));
            assertTrue(stopFuture.get(2, TimeUnit.SECONDS).success());
        }
    }

    @Test
    void defaultCardPolicyDeniesAnUnknownCard() throws Exception {
        try (ProtocolServer server = newServer(CardSwipeHandler.denyAll(), SecondEditionFirmwareProvider.empty());
             DeviceTestClient client = new DeviceTestClient(server.port())) {
            client.write(TestSupport.ascii("89860413161892009275"));
            CardSwipe02 swipe = new CardSwipe02(0xCAFEBABEL, 1, 0xFF, 0, 1604934878L);
            DnyFrame request = new DnyFrame(PHYSICAL_ID, 0x2222, Command.CARD_SWIPE_02.code(),
                    SecondEditionPayloadCodec.encodeCardSwipe02(swipe));
            client.send(request);
            CardSwipeResponse response = SecondEditionPayloadCodec.decodeCardSwipeResponse(
                    client.readFrame().data());
            assertFalse(response.success());
            assertEquals(1, response.accountStatus());
            assertEquals(0xFF, response.port());
        }
    }

    @Test
    void retriesAnUnacknowledgedE0PacketWithTheSameMessageId() throws Exception {
        byte[] firmware = pattern(250);
        SecondEditionUpgradeSpec spec = SecondEditionUpgradeSpec.e0(
                new FirmwareImage("retry.bin", firmware), 0x21, 0x0102, false);
        try (ProtocolServer server = newServer(CardSwipeHandler.denyAll(),
                SecondEditionFirmwareProvider.empty(), Duration.ofMillis(150));
             DeviceTestClient client = new DeviceTestClient(server.port())) {
            register(client);

            CompletableFuture<Void> upgrade =
                    server.control().byPhysicalId(PHYSICAL_ID).startSecondEditionUpgrade(spec);
            DnyFrame first = client.readFrame();
            DnyFrame retry = client.readFrame();
            assertEquals(Command.UPGRADE_SUB_DEVICE_E0.code(), retry.command());
            assertEquals(first.messageId(), retry.messageId());
            assertArrayEquals(first.data(), retry.data());
            client.send(upgradeAck(retry, 1));

            DnyFrame second = client.readFrame();
            UpgradePacket packet = PayloadCodec.decodeUpgradePacket(second.data(), 200);
            assertEquals(2, packet.totalPackets());
            assertEquals(2, packet.currentPacket());
            client.send(upgradeAck(second, 2));
            upgrade.get(3, TimeUnit.SECONDS);
        }
    }
}
