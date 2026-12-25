package com.ap3000.protocol.second.codec;

import com.ap3000.protocol.command.PayloadCodec;
import com.ap3000.protocol.command.PayloadReader;
import com.ap3000.protocol.command.PayloadWriter;
import com.ap3000.protocol.command.ProtocolDataException;
import com.ap3000.protocol.second.model.AlarmPush42;
import com.ap3000.protocol.second.model.CabinetHeartbeat41;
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
import com.ap3000.protocol.second.model.PortPush44;
import com.ap3000.protocol.second.model.PowerHeartbeat06;
import com.ap3000.protocol.second.model.QrCodeConfig8E;
import com.ap3000.protocol.second.model.RuntimeParams11;
import com.ap3000.protocol.second.model.RuntimeParams12;
import com.ap3000.protocol.second.model.Settlement03;
import com.ap3000.protocol.second.model.VoiceCommand89;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Payload codecs for the second-edition (AP3000 V8.6) protocol.
 * <p>
 * Where the supplied document mixes newer tables with older examples, decoding accepts both
 * the table shape and the example shape and records the extra bytes/optional fields.
 */
public final class SecondEditionPayloadCodec {

    private SecondEditionPayloadCodec() {
    }

    // ------------------------------------------------------------------ 0x01 old heartbeat

    public static DeviceHeartbeat01 decodeDeviceHeartbeat01(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x01 device heartbeat"));
        int firmwareVersion = reader.u16();
        int voltage = reader.u16();
        int portCount = reader.u8();
        List<Integer> states = readU8List(reader, portCount);
        List<Integer> currentPower = readU16List(reader, portCount);
        List<Integer> peakPower = readU16List(reader, portCount);
        int virtualId = reader.u8();
        int signalStrength = reader.u8();
        int deviceType = reader.u8();
        int ambientTemperature = reader.u8();
        int workMode = -1;
        if (reader.remaining() == 1) {
            workMode = reader.u8();
        } else if (reader.remaining() != 0) {
            throw new ProtocolDataException("0x01 has unexpected trailing bytes: " + reader.remaining());
        }
        return new DeviceHeartbeat01(firmwareVersion, voltage, portCount, states, currentPower,
                peakPower, virtualId, signalStrength, deviceType, ambientTemperature, workMode);
    }

    public static byte[] encodeDeviceHeartbeat01(DeviceHeartbeat01 heartbeat) {
        requireNonNull(heartbeat, "0x01 device heartbeat");
        requireRange("firmwareVersion", heartbeat.firmwareVersion(), 0xFFFF);
        requireRange("voltage", heartbeat.voltage(), 0xFFFF);
        requireRange("portCount", heartbeat.portCount(), 0xFF);
        PayloadWriter writer = new PayloadWriter()
                .u16(heartbeat.firmwareVersion())
                .u16(heartbeat.voltage())
                .u8(heartbeat.portCount());
        writeU8List(writer, heartbeat.portStates());
        writeU16List(writer, heartbeat.currentPower());
        writeU16List(writer, heartbeat.peakPower());
        writer.u8(heartbeat.virtualId())
                .u8(heartbeat.signalStrength())
                .u8(heartbeat.deviceType())
                .u8(heartbeat.ambientTemperature());
        if (heartbeat.hasWorkMode()) {
            writer.u8(heartbeat.workMode());
        }
        return writer.toByteArray();
    }

    // ------------------------------------------------------------------ 0x20 registration

    public static DeviceRegistration20 decodeDeviceRegistration20(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x20 device registration"));
        if (data.length != 8 && data.length != 10) {
            throw new ProtocolDataException("0x20 data length must be 8 or 10 bytes, got " + data.length);
        }
        int firmwareVersion = reader.u16();
        int portCount = reader.u8();
        int virtualId = reader.u8();
        int deviceType = reader.u8();
        int workMode = reader.u8();
        int powerBoardVersion = reader.u16();
        byte[] extension = data.length == 10 ? reader.bytes(2) : new byte[0];
        reader.requireEnd("0x20 device registration");
        return new DeviceRegistration20(firmwareVersion, portCount, virtualId, deviceType,
                workMode, powerBoardVersion, extension);
    }

    public static byte[] encodeDeviceRegistration20(DeviceRegistration20 registration) {
        requireNonNull(registration, "0x20 device registration");
        requireRange("firmwareVersion", registration.firmwareVersion(), 0xFFFF);
        requireRange("portCount", registration.portCount(), 0xFF);
        requireRange("virtualId", registration.virtualId(), 0xFF);
        requireRange("deviceType", registration.deviceType(), 0xFF);
        requireRange("workMode", registration.workMode(), 0xFF);
        requireRange("powerBoardVersion", registration.powerBoardVersion(), 0xFFFF);
        return new PayloadWriter()
                .u16(registration.firmwareVersion())
                .u8(registration.portCount())
                .u8(registration.virtualId())
                .u8(registration.deviceType())
                .u8(registration.workMode())
                .u16(registration.powerBoardVersion())
                .bytes(registration.extension())
                .toByteArray();
    }

    // ------------------------------------------------------------------ 0x21 new heartbeat

    public static DeviceHeartbeat21 decodeDeviceHeartbeat21(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x21 device heartbeat"));
        int voltage = reader.u16();
        int portCount = reader.u8();
        List<Integer> states = readU8List(reader, portCount);
        int signalStrength = reader.u8();
        int ambientTemperature = reader.u8();
        reader.requireEnd("0x21 device heartbeat");
        return new DeviceHeartbeat21(voltage, portCount, states, signalStrength, ambientTemperature);
    }

    public static byte[] encodeDeviceHeartbeat21(DeviceHeartbeat21 heartbeat) {
        requireNonNull(heartbeat, "0x21 device heartbeat");
        requireRange("voltage", heartbeat.voltage(), 0xFFFF);
        requireRange("portCount", heartbeat.portCount(), 0xFF);
        PayloadWriter writer = new PayloadWriter()
                .u16(heartbeat.voltage())
                .u8(heartbeat.portCount());
        writeU8List(writer, heartbeat.portStates());
        return writer.u8(heartbeat.signalStrength())
                .u8(heartbeat.ambientTemperature())
                .toByteArray();
    }

    // ------------------------------------------------------------------ 0x02 card swipe

    public static CardSwipe02 decodeCardSwipe02(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x02 card swipe"));
        if (data.length != 8 && data.length != 12) {
            throw new ProtocolDataException("0x02 data length must be 8 or 12 bytes, got " + data.length);
        }
        long cardId = reader.u32();
        int cardKind = reader.u8();
        int port = reader.u8();
        int balanceCardAmount = reader.u16();
        long timestamp = data.length == 12 ? reader.u32() : 0;
        reader.requireEnd("0x02 card swipe");
        return new CardSwipe02(cardId, cardKind, port, balanceCardAmount, timestamp);
    }

    public static byte[] encodeCardSwipe02(CardSwipe02 swipe) {
        requireNonNull(swipe, "0x02 card swipe");
        requireRange("cardId", swipe.cardId(), 0xFFFF_FFFFL);
        requireRange("cardKind", swipe.cardKind(), 0xFF);
        requireRange("port", swipe.port(), 0xFF);
        requireRange("balanceCardAmount", swipe.balanceCardAmount(), 0xFFFF);
        requireRange("timestamp", swipe.timestamp(), 0xFFFF_FFFFL);
        return new PayloadWriter()
                .u32(swipe.cardId())
                .u8(swipe.cardKind())
                .u8(swipe.port())
                .u16(swipe.balanceCardAmount())
                .u32(swipe.timestamp())
                .toByteArray();
    }

    public static byte[] encodeCardSwipeResponse(CardSwipeResponse response) {
        requireNonNull(response, "0x02 card answer");
        requireRange("cardId", response.cardId(), 0xFFFF_FFFFL);
        requireRange("accountStatus", response.accountStatus(), 0xFF);
        requireRange("feeMode", response.feeMode(), 0xFF);
        requireRange("balanceOrValidity", response.balanceOrValidity(), 0xFFFF_FFFFL);
        requireRange("port", response.port(), 0xFF);
        return new PayloadWriter()
                .u32(response.cardId())
                .u8(response.accountStatus())
                .u8(response.feeMode())
                .u32(response.balanceOrValidity())
                .u8(response.port())
                .toByteArray();
    }

    public static CardSwipeResponse decodeCardSwipeResponse(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x02 card answer"));
        CardSwipeResponse response = new CardSwipeResponse(
                reader.u32(), reader.u8(), reader.u8(), reader.u32(), reader.u8());
        reader.requireEnd("0x02 card answer");
        return response;
    }

    // ------------------------------------------------------------------ 0x03 settlement

    public static Settlement03 decodeSettlement03(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x03 settlement"));
        if (data.length != 31 && data.length != 35 && data.length != 37) {
            throw new ProtocolDataException("0x03 data length must be 31, 35 or 37 bytes, got " + data.length);
        }
        int chargeDuration = reader.u16();
        int maxPower = reader.u16();
        int energy = reader.u16();
        int port = reader.u8();
        int startMethod = reader.u8();
        long cardOrCode = reader.u32();
        int stopReason = reader.u8();
        OrderNumber orderNumber = readOrder(reader);
        int secondMaxPower = reader.u16();
        long timestamp = reader.remaining() >= 4 ? reader.u32() : 0;
        int occupancy = reader.remaining() == 2 ? reader.u16() : 0;
        reader.requireEnd("0x03 settlement");
        return new Settlement03(chargeDuration, maxPower, energy, port, startMethod, cardOrCode,
                stopReason, orderNumber, secondMaxPower, timestamp, occupancy);
    }

    public static byte[] encodeSettlement03(Settlement03 settlement) {
        requireNonNull(settlement, "0x03 settlement");
        return new PayloadWriter()
                .u16(settlement.chargeDuration())
                .u16(settlement.maxPower())
                .u16(settlement.energy())
                .u8(settlement.port())
                .u8(settlement.startMethod())
                .u32(settlement.cardOrCode())
                .u8(settlement.stopReason())
                .bytes(settlement.orderNumber().bytes())
                .u16(settlement.secondMaxPower())
                .u32(settlement.timestamp())
                .u16(settlement.occupancyDuration())
                .toByteArray();
    }

    // ------------------------------------------------------------------ 0x04 order confirmation

    public static OrderConfirm04 decodeOrderConfirm04(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x04 order confirmation"));
        requireExactLength(data, 24, "0x04 order confirmation");
        OrderConfirm04 result = new OrderConfirm04(
                reader.u8(), reader.u8(), reader.u32(), reader.u16(), readOrder(reader));
        reader.requireEnd("0x04 order confirmation");
        return result;
    }

    public static byte[] encodeOrderConfirm04(OrderConfirm04 confirm) {
        requireNonNull(confirm, "0x04 order confirmation");
        return new PayloadWriter()
                .u8(confirm.port())
                .u8(confirm.startMethod())
                .u32(confirm.cardId())
                .u16(confirm.chargeDuration())
                .bytes(confirm.orderNumber().bytes())
                .toByteArray();
    }

    // ------------------------------------------------------------------ 0x06 power heartbeat

    public static PowerHeartbeat06 decodePowerHeartbeat06(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x06 power heartbeat"));
        if (data.length != 41 && data.length != 45 && data.length != 47) {
            throw new ProtocolDataException("0x06 data length must be 41, 45 or 47 bytes, got " + data.length);
        }
        int port = reader.u8();
        int portStatus = reader.u8();
        int chargeDuration = reader.u16();
        int cumulativeEnergy = reader.u16();
        int startMethod = reader.u8();
        int realtimePower = reader.u16();
        int intervalMaxPower = reader.u16();
        int intervalMinPower = reader.u16();
        int intervalAveragePower = reader.u16();
        OrderNumber orderNumber = readOrder(reader);
        int intervalEnergy = reader.u16();
        int peakPower = reader.u16();
        int voltage = reader.u16();
        int current = reader.u16();
        int ambientTemperature = reader.u8();
        int portTemperature = reader.u8();
        long timestamp = reader.remaining() >= 4 ? reader.u32() : 0;
        int occupancy = reader.remaining() == 2 ? reader.u16() : 0;
        reader.requireEnd("0x06 power heartbeat");
        return new PowerHeartbeat06(port, portStatus, chargeDuration, cumulativeEnergy, startMethod,
                realtimePower, intervalMaxPower, intervalMinPower, intervalAveragePower, orderNumber,
                intervalEnergy, peakPower, voltage, current, ambientTemperature, portTemperature,
                timestamp, occupancy);
    }

    public static byte[] encodePowerHeartbeat06(PowerHeartbeat06 heartbeat) {
        requireNonNull(heartbeat, "0x06 power heartbeat");
        return new PayloadWriter()
                .u8(heartbeat.port())
                .u8(heartbeat.portStatus())
                .u16(heartbeat.chargeDuration())
                .u16(heartbeat.cumulativeEnergy())
                .u8(heartbeat.startMethod())
                .u16(heartbeat.realtimePower())
                .u16(heartbeat.intervalMaxPower())
                .u16(heartbeat.intervalMinPower())
                .u16(heartbeat.intervalAveragePower())
                .bytes(heartbeat.orderNumber().bytes())
                .u16(heartbeat.intervalEnergy())
                .u16(heartbeat.peakPower())
                .u16(heartbeat.voltage())
                .u16(heartbeat.current())
                .u8(heartbeat.ambientTemperature())
                .u8(heartbeat.portTemperature())
                .u32(heartbeat.timestamp())
                .u16(heartbeat.occupancyDuration())
                .toByteArray();
    }

    // ------------------------------------------------------------------ 0x41..0x44 cabinet pushes

    public static CabinetHeartbeat41 decodeCabinetHeartbeat41(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x41 cabinet heartbeat"));
        CabinetHeartbeat41 heartbeat = new CabinetHeartbeat41(reader.u8(), reader.u32(), reader.u32());
        reader.requireEnd("0x41 cabinet heartbeat");
        return heartbeat;
    }

    public static byte[] encodeCabinetHeartbeat41(CabinetHeartbeat41 heartbeat) {
        requireNonNull(heartbeat, "0x41 cabinet heartbeat");
        return new PayloadWriter()
                .u8(heartbeat.portCount())
                .u32(heartbeat.doorStatus())
                .u32(heartbeat.fanStatus())
                .toByteArray();
    }

    public static AlarmPush42 decodeAlarmPush42(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x42 alarm push"));
        AlarmPush42 result = new AlarmPush42(reader.u8());
        reader.requireEnd("0x42 alarm push");
        return result;
    }

    public static byte[] encodeAlarmPush42(AlarmPush42 push) {
        requireNonNull(push, "0x42 alarm push");
        return new PayloadWriter().u8(push.pushType()).toByteArray();
    }

    public static ChargeComplete43 decodeChargeComplete43(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x43 charge complete"));
        requireExactLength(data, 29, "0x43 charge complete");
        ChargeComplete43 result = new ChargeComplete43(
                reader.u16(), reader.u16(), reader.u16(), reader.u8(), reader.u8(),
                reader.u32(), reader.u8(), readOrder(reader));
        reader.requireEnd("0x43 charge complete");
        return result;
    }

    public static byte[] encodeChargeComplete43(ChargeComplete43 complete) {
        requireNonNull(complete, "0x43 charge complete");
        return new PayloadWriter()
                .u16(complete.chargeDuration())
                .u16(complete.maxPower())
                .u16(complete.energy())
                .u8(complete.port())
                .u8(complete.startMethod())
                .u32(complete.cardOrCode())
                .u8(complete.stopReason())
                .bytes(complete.orderNumber().bytes())
                .toByteArray();
    }

    public static PortPush44 decodePortPush44(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x44 port push"));
        PortPush44 result = new PortPush44(reader.u8(), reader.u8(), readOrder(reader));
        reader.requireEnd("0x44 port push");
        return result;
    }

    public static byte[] encodePortPush44(PortPush44 push) {
        requireNonNull(push, "0x44 port push");
        return new PayloadWriter()
                .u8(push.pushType())
                .u8(push.port())
                .bytes(push.orderNumber().bytes())
                .toByteArray();
    }

    // ------------------------------------------------------------------ 0x82 charge control

    public static byte[] encodeChargeCommand82(ChargeCommand command) {
        requireNonNull(command, "0x82 charge command");
        PayloadWriter writer = new PayloadWriter()
                .u8(command.feeMode())
                .u32(command.balanceOrValidity())
                .u8(command.port())
                .u8(command.chargeCommand())
                .u16(command.chargeDurationOrEnergy())
                .bytes(command.orderNumber().bytes())
                .u16(command.maxChargeDuration())
                .u16(command.maxChargePower())
                .u8(command.qrLight())
                .u8(command.longChargeMode())
                .u16(command.extraFloatTime())
                .u8(command.skipShortCircuitCheck());
        if (command.hasExtendedFlags()) {
            writer.u8(command.ignoreUserUnplug()).u8(command.forceFullStop());
        }
        return writer.toByteArray();
    }

    public static ChargeCommand decodeChargeCommand82(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x82 charge command"));
        if (data.length != 29 && data.length != 34 && data.length != 36) {
            throw new ProtocolDataException("0x82 data length must be 29, 34 or 36 bytes, got " + data.length);
        }
        int feeMode = reader.u8();
        long balance = reader.u32();
        int port = reader.u8();
        int chargeCommand = reader.u8();
        int value = reader.u16();
        OrderNumber orderNumber = readOrder(reader);
        int maxDuration = reader.u16();
        int maxPower = reader.u16();
        int qrLight = 0;
        int longChargeMode = 0;
        int extraFloatTime = 0;
        int skipShortCircuit = 0;
        Integer ignoreUserUnplug = null;
        Integer forceFullStop = null;
        if (data.length >= 34) {
            qrLight = reader.u8();
            longChargeMode = reader.u8();
            extraFloatTime = reader.u16();
            skipShortCircuit = reader.u8();
        }
        if (data.length == 36) {
            ignoreUserUnplug = reader.u8();
            forceFullStop = reader.u8();
        }
        reader.requireEnd("0x82 charge command");
        return new ChargeCommand(feeMode, balance, port, chargeCommand, value, orderNumber,
                maxDuration, maxPower, qrLight, longChargeMode, extraFloatTime,
                skipShortCircuit, ignoreUserUnplug, forceFullStop);
    }

    public static ChargeCommandAck decodeChargeCommandAck82(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x82 charge answer"));
        requireExactLength(data, 20, "0x82 charge answer");
        ChargeCommandAck answer = new ChargeCommandAck(
                reader.u8(), readOrder(reader), reader.u8(), reader.u16());
        reader.requireEnd("0x82 charge answer");
        return answer;
    }

    public static byte[] encodeChargeCommandAck82(ChargeCommandAck answer) {
        requireNonNull(answer, "0x82 charge answer");
        return new PayloadWriter()
                .u8(answer.result())
                .bytes(answer.orderNumber().bytes())
                .u8(answer.port())
                .u16(answer.pendingPorts())
                .toByteArray();
    }

    // ------------------------------------------------------------------ 0x8A modify charge

    public static byte[] encodeModifyCharge8A(ModifyCharge8A command) {
        requireNonNull(command, "0x8A modify charge");
        return new PayloadWriter()
                .u8(command.feeMode())
                .u8(command.port())
                .u16(command.chargeDurationOrEnergy())
                .toByteArray();
    }

    public static ModifyCharge8A decodeModifyCharge8A(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x8A modify charge"));
        ModifyCharge8A command = new ModifyCharge8A(reader.u8(), reader.u8(), reader.u16());
        reader.requireEnd("0x8A modify charge");
        return command;
    }

    // ------------------------------------------------------------------ 0x83/0x84/0x85/0x86 parameter settings

    public static byte[] encodeRuntimeParams11(RuntimeParams11 params) {
        requireNonNull(params, "0x83/0x90 runtime params 1.1");
        return new PayloadWriter()
                .u16(params.pullOutPower())
                .u16(params.pullOutRecognitionTime())
                .u8(params.floatPercent())
                .u16(params.floatStateRecognitionTime())
                .u16(params.floatTime())
                .u16(params.heartbeatInterval())
                .toByteArray();
    }

    public static RuntimeParams11 decodeRuntimeParams11(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x83/0x90 runtime params 1.1"));
        RuntimeParams11 params = new RuntimeParams11(
                reader.u16(), reader.u16(), reader.u8(), reader.u16(), reader.u16(), reader.u16());
        reader.requireEnd("0x83/0x90 runtime params 1.1");
        return params;
    }

    public static byte[] encodeRuntimeParams12(RuntimeParams12 params) {
        requireNonNull(params, "0x84/0x91 runtime params 1.2");
        return new PayloadWriter()
                .u16(params.dynamicOverloadPower())
                .u16(params.dynamicOverloadRecognitionTime())
                .u16(params.dynamicOverloadStartTime())
                .u8(params.pullOutInterferencePower())
                .u16(params.pullOutInterferenceTime())
                .u16(params.floatSecondTimePoint())
                .u16(params.floatSecondRecognitionTime())
                .u16(params.minimumPower())
                .u16(params.minimumPowerTimePoint())
                .u16(params.secondMaxPowerTimePoint())
                .u8(params.ambientAlarmTemperature())
                .u8(params.portAlarmTemperature())
                .u8(params.optoUnplugDetection())
                .u8(params.qrLight())
                .toByteArray();
    }

    public static RuntimeParams12 decodeRuntimeParams12(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x84/0x91 runtime params 1.2"));
        RuntimeParams12 params = new RuntimeParams12(
                reader.u16(), reader.u16(), reader.u16(), reader.u8(), reader.u16(),
                reader.u16(), reader.u16(), reader.u16(), reader.u16(), reader.u16(),
                reader.u8(), reader.u8(), reader.u8(), reader.u8());
        reader.requireEnd("0x84/0x91 runtime params 1.2");
        return params;
    }

    public static byte[] encodeMaxChargeParams85(MaxChargeParams85 params) {
        requireNonNull(params, "0x85 max charge params");
        return new PayloadWriter()
                .u16(params.maxChargeTime())
                .u16(params.maxChargePower())
                .toByteArray();
    }

    public static MaxChargeParams85 decodeMaxChargeParams85(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x85 max charge params"));
        MaxChargeParams85 params = new MaxChargeParams85(reader.u16(), reader.u16());
        reader.requireEnd("0x85 max charge params");
        return params;
    }

    public static byte[] encodeCardParams86(CardParams86 params) {
        requireNonNull(params, "0x86/0x93 card params");
        return new PayloadWriter()
                .u8(params.sector())
                .bytes(params.userPassword())
                .bytes(params.newCardPassword())
                .toByteArray();
    }

    public static CardParams86 decodeCardParams86(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x86/0x93 card params"));
        CardParams86 params = new CardParams86(reader.u8(), reader.bytes(6), reader.bytes(6));
        reader.requireEnd("0x86/0x93 card params");
        return params;
    }

    // ------------------------------------------------------------------ 0x89 voice

    public static byte[] encodeVoiceCommand89(VoiceCommand89 command) {
        requireNonNull(command, "0x89 voice command");
        byte[] segments = command.voiceSegments();
        return new PayloadWriter()
                .u8(command.interrupt() ? 1 : 0)
                .u8(segments.length)
                .bytes(segments)
                .toByteArray();
    }

    public static VoiceCommand89 decodeVoiceCommand89(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x89 voice command"));
        boolean interrupt = reader.u8() != 0;
        int length = reader.u8();
        if (reader.remaining() != length) {
            throw new ProtocolDataException("0x89 voice length " + length + " does not match "
                    + reader.remaining() + " remaining bytes");
        }
        return new VoiceCommand89(interrupt, reader.bytes(length));
    }

    // ------------------------------------------------------------------ 0x8B/0x8C EEPROM

    public static byte[] encodeReadEeprom8B(int address, int length) {
        requireRange("address", address, 0xFFFF);
        requireRange("length", length, 32);
        return new PayloadWriter().u16(address).u8(length).toByteArray();
    }

    public static EepromReadResponse8B decodeEepromReadResponse8B(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x8B EEPROM read answer"));
        int result = reader.u8();
        if (reader.remaining() > 32) {
            throw new ProtocolDataException("0x8B answer carries more than 32 EEPROM bytes");
        }
        return new EepromReadResponse8B(result, reader.bytes(reader.remaining()));
    }

    public static byte[] encodeWriteEeprom8C(int address, byte[] value) {
        if (value == null) {
            throw new ProtocolDataException("EEPROM data must not be null");
        }
        if (value.length > 32) {
            throw new ProtocolDataException("EEPROM data must not exceed 32 bytes");
        }
        requireRange("address", address, 0xFFFF);
        return new PayloadWriter().u16(address).u8(value.length).bytes(value).toByteArray();
    }

    public static byte[] encodeReadEepromAnswer8B(EepromReadResponse8B response) {
        requireNonNull(response, "0x8B answer");
        return new PayloadWriter().u8(response.result()).bytes(response.data()).toByteArray();
    }

    // ------------------------------------------------------------------ 0x8E QR code

    public static byte[] encodeQrCodeConfig8E(QrCodeConfig8E config) {
        requireNonNull(config, "0x8E QR code config");
        byte[] content = config.qrData().getBytes(StandardCharsets.US_ASCII);
        byte[] field = new byte[72];
        System.arraycopy(content, 0, field, 0, content.length);
        // content.length <= 71, so the last byte is always 0x00; unused bytes are also zero.
        return new PayloadWriter()
                .u8(config.uiType())
                .u8(0).u8(0).u8(0)
                .bytes(field)
                .toByteArray();
    }

    public static QrCodeConfig8E decodeQrCodeConfig8E(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x8E QR code config"));
        int uiType = reader.u8();
        reader.bytes(3);
        byte[] field = reader.bytes(72);
        reader.requireEnd("0x8E QR code config");
        if (field[71] != 0) {
            throw new ProtocolDataException("0x8E QR field must end with 0x00");
        }
        int end = 0;
        while (end < field.length && field[end] != 0) {
            end++;
        }
        for (int i = end; i < field.length; i++) {
            if (field[i] != 0) {
                throw new ProtocolDataException("0x8E QR field is not zero padded after the terminator");
            }
        }
        return new QrCodeConfig8E(uiType, new String(field, 0, end, StandardCharsets.US_ASCII));
    }

    // ------------------------------------------------------------------ 0x72, 0x95, 0x96

    public static byte[] encodeCabinetStop72(int port, OrderNumber orderNumber) {
        requireRange("port", port, 0xFF);
        if (orderNumber == null) {
            throw new ProtocolDataException("orderNumber must not be null");
        }
        return new PayloadWriter().u8(port).bytes(orderNumber.bytes()).toByteArray();
    }

    public static CabinetStopAck72 decodeCabinetStopAck72(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x72 cabinet stop answer"));
        CabinetStopAck72 answer = new CabinetStopAck72(reader.u8(), readOrder(reader));
        reader.requireEnd("0x72 cabinet stop answer");
        return answer;
    }

    public static byte[] encodeTemporaryQr95(byte[] content) {
        if (content == null) {
            throw new ProtocolDataException("temporary QR content must not be null");
        }
        if (content.length > 200) {
            throw new ProtocolDataException("temporary QR content must not exceed 200 bytes");
        }
        byte[] field = new byte[200];
        System.arraycopy(content, 0, field, 0, content.length);
        return field;
    }

    public static byte[] decodeTemporaryQr95(byte[] data) {
        requireNonNull(data, "0x95 temporary QR");
        requireExactLength(data, 200, "0x95 temporary QR");
        return data.clone();
    }

    public static byte[] encodeLocateDevice96(int seconds) {
        requireRange("seconds", seconds, 0xFF);
        return new byte[]{(byte) seconds};
    }

    public static int decodeLocateDevice96(byte[] data) {
        PayloadReader reader = new PayloadReader(require(data, "0x96 locate device"));
        int seconds = reader.u8();
        reader.requireEnd("0x96 locate device");
        return seconds;
    }

    public static byte[] encodeSingleByte(int value) {
        requireRange("value", value, 0xFF);
        return new byte[]{(byte) value};
    }

    public static int decodeSingleByte(byte[] data, String name) {
        PayloadReader reader = new PayloadReader(require(data, name));
        int value = reader.u8();
        reader.requireEnd(name);
        return value;
    }

    public static byte[] encodeUpgradeResponse(int result, int currentPacket) {
        return PayloadCodec.encodeUpgradeResponse(result, currentPacket);
    }

    public static byte[] decodeRaw(byte[] data) {
        return data == null ? new byte[0] : data.clone();
    }

    // ------------------------------------------------------------------ upgrade checksum packet

    /**
     * Builds the optional 200-byte checksum packet for E0/E1/E2 upgrades.
     * Firmware sum is the unsigned sum of the actual firmware bytes, stored little-endian.
     */
    public static byte[] buildUpgradeChecksumPacket(byte[] firmware, int deviceType, int firmwareVersion) {
        if (firmware == null || firmware.length == 0) {
            throw new ProtocolDataException("firmware must not be empty");
        }
        requireRange("deviceType", deviceType, 0xFF);
        requireRange("firmwareVersion", firmwareVersion, 0xFFFF);
        long sum = 0;
        for (byte value : firmware) {
            sum = (sum + (value & 0xFFL)) & 0xFFFF_FFFFL;
        }
        byte[] field = new byte[200];
        for (int i = 0; i < 8; i++) {
            field[i] = (byte) (0xA1 + i);
        }
        field[8] = (byte) (sum & 0xFF);
        field[9] = (byte) ((sum >>> 8) & 0xFF);
        field[10] = (byte) ((sum >>> 16) & 0xFF);
        field[11] = (byte) ((sum >>> 24) & 0xFF);
        field[12] = (byte) deviceType;
        field[13] = (byte) (firmwareVersion & 0xFF);
        field[14] = (byte) ((firmwareVersion >>> 8) & 0xFF);
        return field;
    }

    public static boolean isChecksumPacket(byte[] field) {
        if (field == null || field.length != 200) {
            return false;
        }
        for (int i = 0; i < 8; i++) {
            if (field[i] != (byte) (0xA1 + i)) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ helpers

    private static List<Integer> readU8List(PayloadReader reader, int count) {
        List<Integer> values = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            values.add(reader.u8());
        }
        return values;
    }

    private static List<Integer> readU16List(PayloadReader reader, int count) {
        List<Integer> values = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            values.add(reader.u16());
        }
        return values;
    }

    private static void writeU8List(PayloadWriter writer, List<Integer> values) {
        for (Integer value : values) {
            writer.u8(value);
        }
    }

    private static void writeU16List(PayloadWriter writer, List<Integer> values) {
        for (Integer value : values) {
            writer.u16(value);
        }
    }

    private static OrderNumber readOrder(PayloadReader reader) {
        return OrderNumber.of(reader.bytes(OrderNumber.LENGTH));
    }

    private static byte[] require(byte[] data, String name) {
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
}
