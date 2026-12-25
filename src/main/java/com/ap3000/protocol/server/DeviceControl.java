package com.ap3000.protocol.server;

import com.ap3000.protocol.command.Command;
import com.ap3000.protocol.command.PayloadCodec;
import com.ap3000.protocol.model.CommandAck;
import com.ap3000.protocol.model.DeviceIdentity;
import com.ap3000.protocol.model.FskHostConfig;
import com.ap3000.protocol.model.NetworkConfig;
import com.ap3000.protocol.second.model.CabinetStopAck72;
import com.ap3000.protocol.second.model.CardParams86;
import com.ap3000.protocol.second.model.ChargeCommand;
import com.ap3000.protocol.second.model.ChargeCommandAck;
import com.ap3000.protocol.second.model.EepromReadResponse8B;
import com.ap3000.protocol.second.model.MaxChargeParams85;
import com.ap3000.protocol.second.model.ModifyCharge8A;
import com.ap3000.protocol.second.model.OrderNumber;
import com.ap3000.protocol.second.model.QrCodeConfig8E;
import com.ap3000.protocol.second.model.RuntimeParams11;
import com.ap3000.protocol.second.model.RuntimeParams12;
import com.ap3000.protocol.second.model.VoiceCommand89;

import java.util.concurrent.CompletableFuture;

/**
 * Device-scoped control facade. It owns no transport or lifecycle state; it simply binds
 * application commands to one connected {@link DeviceSession}. Resolve it through
 * {@link DeviceControlService#byPhysicalId(long)} or
 * {@link DeviceControlService#byDeviceNumber(int)}.
 */
public final class DeviceControl {

    private final DeviceSession session;
    private final PendingRequestManager pendingRequests;
    private final FirmwareUpgradeManager firmwareUpgrades;
    private final SecondEditionProtocolService secondEdition;

    DeviceControl(DeviceSession session,
                  PendingRequestManager pendingRequests,
                  FirmwareUpgradeManager firmwareUpgrades,
                  SecondEditionProtocolService secondEdition) {
        this.session = session;
        this.pendingRequests = pendingRequests;
        this.firmwareUpgrades = firmwareUpgrades;
        this.secondEdition = secondEdition;
    }

    public long physicalId() {
        return session.physicalId();
    }

    public DeviceIdentity identity() {
        return session.deviceIdentity();
    }

    public int deviceNumber() {
        DeviceIdentity identity = session.deviceIdentity();
        return identity == null ? -1 : identity.deviceNumber();
    }

    public String identificationLabel() {
        DeviceIdentity identity = session.deviceIdentity();
        return identity == null ? "未知识别码" : identity.identificationLabel();
    }

    public boolean isActive() {
        return session.isActive();
    }

    public String iccid() {
        return session.iccid();
    }

    // ------------------------------------------------------------------ third-edition controls

    public CompletableFuture<CommandAck> rebootHost() {
        return sendThirdEdition(Command.REBOOT_HOST, new byte[0]);
    }

    public CompletableFuture<CommandAck> rebootCommunicationModule() {
        return sendThirdEdition(Command.REBOOT_COMM_MODULE, new byte[0]);
    }

    public CompletableFuture<CommandAck> clearUpgradeData() {
        return sendThirdEdition(Command.CLEAR_UPGRADE_DATA, new byte[0]);
    }

    public CompletableFuture<CommandAck> setNetwork(NetworkConfig networkConfig) {
        return sendThirdEdition(Command.SET_NETWORK, PayloadCodec.encodeNetworkConfig(networkConfig));
    }

    public CompletableFuture<CommandAck> setFskHostConfig(FskHostConfig fskHostConfig) {
        return sendThirdEdition(Command.SET_FSK_CONFIG, PayloadCodec.encodeFskHostConfig(fskHostConfig));
    }

    public CompletableFuture<Void> triggerFirmwareUpgrade() {
        return firmwareUpgrades.triggerNewUpgrade(session);
    }

    private CompletableFuture<CommandAck> sendThirdEdition(Command command, byte[] data) {
        return pendingRequests.send(session, command, data);
    }

    // ------------------------------------------------------------------ second-edition controls

    public void queryDeviceStatus() {
        secondEdition.queryDeviceStatus(session);
    }

    public CompletableFuture<ChargeCommandAck> charge(ChargeCommand command) {
        return secondEdition.charge(session, command);
    }

    public CompletableFuture<CommandAck> modifyCharge(ModifyCharge8A command) {
        return secondEdition.modifyCharge(session, command);
    }

    public CompletableFuture<CommandAck> setRuntimeParams11(RuntimeParams11 params) {
        return secondEdition.setRuntimeParams11(session, params);
    }

    public CompletableFuture<CommandAck> setRuntimeParams12(RuntimeParams12 params) {
        return secondEdition.setRuntimeParams12(session, params);
    }

    public CompletableFuture<CommandAck> setMaxChargeParams(MaxChargeParams85 params) {
        return secondEdition.setMaxChargeParams(session, params);
    }

    public CompletableFuture<CommandAck> setCardParams(CardParams86 params) {
        return secondEdition.setCardParams(session, params);
    }

    public CompletableFuture<CommandAck> resetDevice() {
        return secondEdition.resetDevice(session);
    }

    public CompletableFuture<CommandAck> clearMemory() {
        return secondEdition.clearMemory(session);
    }

    public CompletableFuture<CommandAck> playVoice(VoiceCommand89 command) {
        return secondEdition.playVoice(session, command);
    }

    public CompletableFuture<EepromReadResponse8B> readEeprom(int address, int length) {
        return secondEdition.readEeprom(session, address, length);
    }

    public CompletableFuture<CommandAck> writeEeprom(int address, byte[] value) {
        return secondEdition.writeEeprom(session, address, value);
    }

    public CompletableFuture<CommandAck> setWorkMode(int workMode) {
        return secondEdition.setWorkMode(session, workMode);
    }

    public CompletableFuture<CommandAck> setQrCode(QrCodeConfig8E config) {
        return secondEdition.setQrCode(session, config);
    }

    public CompletableFuture<CommandAck> setTcMode(int mode) {
        return secondEdition.setTcMode(session, mode);
    }

    public CompletableFuture<RuntimeParams11> queryRuntimeParams11() {
        return secondEdition.queryRuntimeParams11(session);
    }

    public CompletableFuture<RuntimeParams12> queryRuntimeParams12() {
        return secondEdition.queryRuntimeParams12(session);
    }

    public CompletableFuture<byte[]> queryRuntimeParams2() {
        return secondEdition.queryRuntimeParams2(session);
    }

    public CompletableFuture<CardParams86> queryCardParams() {
        return secondEdition.queryCardParams(session);
    }

    public CompletableFuture<byte[]> queryFreeChargeParams() {
        return secondEdition.queryFreeChargeParams(session);
    }

    public CompletableFuture<CabinetStopAck72> stopCabinetCharge(int port, OrderNumber orderNumber) {
        return secondEdition.stopCabinetCharge(session, port, orderNumber);
    }

    public CompletableFuture<CommandAck> sendTemporaryQr(byte[] content) {
        return secondEdition.sendTemporaryQr(session, content);
    }

    public CompletableFuture<CommandAck> locateDevice(int seconds) {
        return secondEdition.locateDevice(session, seconds);
    }

    public CompletableFuture<Void> startSecondEditionUpgrade(SecondEditionUpgradeSpec spec) {
        return secondEdition.startUpgrade(session, spec);
    }
}
