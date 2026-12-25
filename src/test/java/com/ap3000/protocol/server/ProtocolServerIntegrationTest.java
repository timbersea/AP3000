package com.ap3000.protocol.server;

import com.ap3000.protocol.TestSupport;
import com.ap3000.protocol.command.Command;
import com.ap3000.protocol.command.PayloadCodec;
import com.ap3000.protocol.frame.DnyFrame;
import com.ap3000.protocol.frame.DnyFrameCodec;
import com.ap3000.protocol.model.CommandAck;
import com.ap3000.protocol.model.FskHostConfig;
import com.ap3000.protocol.model.NetworkConfig;
import com.ap3000.protocol.model.UpgradePacket;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProtocolServerIntegrationTest {

    private static final String ICCID = "89860413161892009275";
    private static final long PHYSICAL_ID = 0x09D62684L;
    private static final Instant FIXED_NOW = Instant.ofEpochSecond(1604934878L);

    private static final String TIME_REQUEST = "44 4E 59 09 00 84 26 D6 09 05 00 12 94 02";
    private static final String TIME_ANSWER = "44 4E 59 0D 00 84 26 D6 09 05 00 12 DE 5C A9 5F DA 04";
    private static final String HEARTBEAT = "44 4E 59 29 00 84 26 D6 09 04 00 11 65 00 01 5C 5C A9 5F 1F 06 "
            + "38 39 38 36 30 34 31 33 31 36 31 38 39 32 30 30 39 32 37 35 50 D8 01 3F 0A";

    private static ProtocolServerConfig baseConfig() {
        return config(Duration.ofSeconds(2), Duration.ofSeconds(2));
    }

    private static ProtocolServerConfig config(Duration commandTimeout, Duration firmwareTimeout) {
        return ProtocolServerConfig.builder()
                .port(0)
                .sendInterval(Duration.ZERO)
                .commandTimeout(commandTimeout)
                .commandRetries(1)
                .firmwareTimeout(firmwareTimeout)
                .firmwareRetries(2)
                .legacyFirmwareRetries(2)
                .clock(Clock.fixed(FIXED_NOW, ZoneOffset.UTC))
                .build();
    }

    private static void bindDevice(DeviceClient client) throws IOException {
        client.write(concat(TestSupport.ascii(ICCID), TestSupport.hex(TIME_REQUEST)));
        DnyFrame answer = client.readFrame();
        assertArrayEquals(TestSupport.hex(TIME_ANSWER), answer.toByteArray());
        assertEquals(PHYSICAL_ID, answer.physicalId());
    }

    private static DnyFrame ack(DnyFrame command, int result, int responseCommand) {
        return new DnyFrame(command.physicalId(), command.messageId(), responseCommand,
                PayloadCodec.encodeCommandAck(result));
    }

    private static DnyFrame response(DnyFrame command, int result, int currentPacket) {
        return new DnyFrame(command.physicalId(), command.messageId(), command.command(),
                PayloadCodec.encodeUpgradeResponse(result, currentPacket));
    }

    private static byte[] pattern(int length) {
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++) {
            bytes[i] = (byte) (i * 31 + 7);
        }
        return bytes;
    }

    private static byte[] expectedChunk(byte[] firmware, int packetNumber, int chunkSize) {
        byte[] chunk = new byte[chunkSize];
        Arrays.fill(chunk, (byte) 0xFF);
        int offset = (packetNumber - 1) * chunkSize;
        int remaining = Math.min(chunkSize, firmware.length - offset);
        if (remaining > 0) {
            System.arraycopy(firmware, offset, chunk, 0, remaining);
        }
        return chunk;
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            output.writeBytes(part);
        }
        return output.toByteArray();
    }

    @Test
    void answersTimeSyncAndIgnoresLinkAndHeartbeat() throws Exception {
        ProtocolServerConfig config = baseConfig();
        try (ProtocolServer server =
                     new ProtocolServer(config, FirmwareProvider.empty(), FskConfigProvider.empty()).start();
             DeviceClient client = new DeviceClient(server.port())) {
            bindDevice(client);

            client.write(concat(TestSupport.ascii("link"), TestSupport.hex(HEARTBEAT)));
            client.expectNoData(250);

            client.write(TestSupport.hex(TIME_REQUEST));
            DnyFrame answer = client.readFrame();
            assertArrayEquals(TestSupport.hex(TIME_ANSWER), answer.toByteArray());
        }
    }

    @Test
    void sendsServerCommandsAndMatchesAcknowledgements() throws Exception {
        try (ProtocolServer server = new ProtocolServer(baseConfig(), FirmwareProvider.empty(),
                FskConfigProvider.empty()).start();
             DeviceClient client = new DeviceClient(server.port())) {
            bindDevice(client);

            // Physical id 0x09D62684 -> identification code 0x09 (host), device number 14034564.
            DeviceControl byNumber = server.control().byDeviceNumber(14_034_564);
            assertEquals(PHYSICAL_ID, byNumber.physicalId());
            CompletableFuture<CommandAck> reboot = byNumber.rebootHost();
            DnyFrame rebootCommand = client.readFrame();
            assertEquals(Command.REBOOT_HOST.code(), rebootCommand.command());
            assertEquals(0, rebootCommand.data().length);
            assertFalse(reboot.isDone());
            client.send(ack(rebootCommand, 0, rebootCommand.command()));
            assertTrue(reboot.get(2, TimeUnit.SECONDS).success());

            NetworkConfig networkConfig = new NetworkConfig(8888, 3, true, "baidu.com");
            CompletableFuture<CommandAck> network =
                    server.control().byPhysicalId(PHYSICAL_ID).setNetwork(networkConfig);
            DnyFrame networkCommand = client.readFrame();
            assertEquals(Command.SET_NETWORK.code(), networkCommand.command());
            assertEquals(networkConfig, PayloadCodec.decodeNetworkConfig(networkCommand.data()));
            client.send(ack(networkCommand, 0, networkCommand.command()));
            assertTrue(network.get(2, TimeUnit.SECONDS).success());

            CompletableFuture<CommandAck> clear = server.control().byPhysicalId(PHYSICAL_ID).clearUpgradeData();
            DnyFrame clearCommand = client.readFrame();
            assertEquals(Command.CLEAR_UPGRADE_DATA.code(), clearCommand.command());
            // Section 6.3's table prints 0x32 for this command; accept that answer as well.
            client.send(ack(clearCommand, 0, Command.REBOOT_COMM_MODULE.code()));
            assertTrue(clear.get(2, TimeUnit.SECONDS).success());
        }
    }

    @Test
    void retransmitsAServerCommandWithTheSameMessageId() throws Exception {
        ProtocolServerConfig config = config(Duration.ofMillis(150), Duration.ofSeconds(2));
        try (ProtocolServer server = new ProtocolServer(config, FirmwareProvider.empty(),
                FskConfigProvider.empty()).start();
             DeviceClient client = new DeviceClient(server.port())) {
            bindDevice(client);

            CompletableFuture<CommandAck> reboot = server.control().byPhysicalId(PHYSICAL_ID).rebootHost();
            DnyFrame first = client.readFrame();
            DnyFrame retry = client.readFrame();

            assertEquals(first.messageId(), retry.messageId());
            assertEquals(Command.REBOOT_HOST.code(), retry.command());
            assertEquals(0, retry.data().length);
            client.send(ack(retry, 0, retry.command()));
            assertTrue(reboot.get(2, TimeUnit.SECONDS).success());
        }
    }

    @Test
    void retransmitsAnUnacknowledgedFirmwarePacketWithTheSameMessageId() throws Exception {
        byte[] firmware = pattern(250);
        ProtocolServerConfig config = config(Duration.ofSeconds(2), Duration.ofMillis(150));
        try (ProtocolServer server = new ProtocolServer(config,
                FirmwareProvider.fixed(new FirmwareImage("retry.bin", firmware)),
                FskConfigProvider.empty()).start();
             DeviceClient client = new DeviceClient(server.port())) {
            bindDevice(client);

            CompletableFuture<Void> upgrade = server.control().byPhysicalId(PHYSICAL_ID).triggerFirmwareUpgrade();
            DnyFrame trigger = client.readFrame();
            client.send(response(trigger, 0, 0));

            DnyFrame first = client.readFrame();
            DnyFrame retry = client.readFrame();
            assertEquals(Command.UPGRADE.code(), retry.command());
            assertEquals(first.messageId(), retry.messageId());
            assertEquals(1, PayloadCodec.decodeUpgradePacket(retry.data(), 200).currentPacket());
            assertArrayEquals(first.data(), retry.data());

            client.send(response(retry, 0, 1));
            DnyFrame second = client.readFrame();
            UpgradePacket packet = PayloadCodec.decodeUpgradePacket(second.data(), 200);
            assertEquals(2, packet.totalPackets());
            assertEquals(2, packet.currentPacket());
            client.send(response(second, 0, 2));
            upgrade.get(3, TimeUnit.SECONDS);
        }
    }

    @Test
    void answersFskConfigurationRequestWithCommand3a() throws Exception {
        FskHostConfig expected = new FskHostConfig(470, List.of(1001L, 1002L));
        try (ProtocolServer server = new ProtocolServer(baseConfig(), FirmwareProvider.empty(),
                FskConfigProvider.fixed(expected)).start();
             DeviceClient client = new DeviceClient(server.port())) {
            bindDevice(client);

            DnyFrame request = new DnyFrame(PHYSICAL_ID, 0x33, Command.REQUEST_FSK_CONFIG.code(),
                    PayloadCodec.encodeFskFrequencyRequest(470));
            client.send(request);
            DnyFrame answer = client.readFrame();
            assertEquals(Command.SET_FSK_CONFIG.code(), answer.command());
            assertEquals(expected, PayloadCodec.decodeFskHostConfig(answer.data()));
            client.send(ack(answer, 0, answer.command()));
            client.expectNoData(250);
        }
    }

    @Test
    void transfersNewFirmwareWith0faPackets() throws Exception {
        byte[] firmware = pattern(450);
        FirmwareImage image = new FirmwareImage("new.bin", firmware);
        try (ProtocolServer server = new ProtocolServer(baseConfig(), FirmwareProvider.fixed(image),
                FskConfigProvider.empty()).start();
             DeviceClient client = new DeviceClient(server.port())) {
            bindDevice(client);

            CompletableFuture<Void> upgrade = server.control().byPhysicalId(PHYSICAL_ID).triggerFirmwareUpgrade();
            DnyFrame trigger = client.readFrame();
            assertEquals(Command.UPGRADE.code(), trigger.command());
            assertEquals(0, trigger.data().length);

            client.send(response(trigger, 0, 0));
            Set<Integer> messageIds = new HashSet<>();
            messageIds.add(trigger.messageId());
            for (int packetNumber = 1; packetNumber <= 3; packetNumber++) {
                DnyFrame packetFrame = client.readFrame();
                assertEquals(Command.UPGRADE.code(), packetFrame.command());
                assertEquals(204, packetFrame.data().length);
                assertTrue(messageIds.add(packetFrame.messageId()), "each packet uses a new message id");
                UpgradePacket packet = PayloadCodec.decodeUpgradePacket(packetFrame.data(), 200);
                assertEquals(3, packet.totalPackets());
                assertEquals(packetNumber, packet.currentPacket());
                assertArrayEquals(expectedChunk(firmware, packetNumber, 200), packet.firmwareChunk());
                assertFalse(upgrade.isDone());
                client.send(response(packetFrame, 0, packetNumber));
            }
            upgrade.get(3, TimeUnit.SECONDS);
            client.expectNoData(250);
        }
    }

    @Test
    void transfersLegacyFirmwareWith0f9Packets() throws Exception {
        byte[] firmware = pattern(300);
        FirmwareImage image = new FirmwareImage("legacy.bin", firmware);
        try (ProtocolServer server = new ProtocolServer(baseConfig(), FirmwareProvider.fixed(image),
                FskConfigProvider.empty()).start();
             DeviceClient client = new DeviceClient(server.port())) {
            bindDevice(client);

            DnyFrame request = new DnyFrame(PHYSICAL_ID, 0x44, Command.LEGACY_UPGRADE_REQUEST.code(), new byte[0]);
            client.send(request);
            DnyFrame ack = client.readFrame();
            assertEquals(Command.LEGACY_UPGRADE_REQUEST.code(), ack.command());
            assertArrayEquals(new byte[]{0}, ack.data());
            assertEquals(request.messageId(), ack.messageId());

            List<Integer> messageIds = new ArrayList<>();
            for (int packetNumber = 1; packetNumber <= 2; packetNumber++) {
                DnyFrame packetFrame = client.readFrame();
                assertEquals(Command.LEGACY_UPGRADE_DATA.code(), packetFrame.command());
                assertEquals(260, packetFrame.data().length);
                messageIds.add(packetFrame.messageId());
                UpgradePacket packet = PayloadCodec.decodeUpgradePacket(packetFrame.data(), 256);
                assertEquals(2, packet.totalPackets());
                assertEquals(packetNumber, packet.currentPacket());
                assertArrayEquals(expectedChunk(firmware, packetNumber, 256), packet.firmwareChunk());
                client.send(response(packetFrame, 0, packetNumber));
            }
            assertEquals(2, new HashSet<>(messageIds).size());
            client.expectNoData(250);
        }
    }

    private static final class DeviceClient implements AutoCloseable {
        private final Socket socket;
        private final InputStream input;
        private final OutputStream output;

        private DeviceClient(int port) throws IOException {
            socket = new Socket();
            socket.connect(new InetSocketAddress("127.0.0.1", port), 2_000);
            socket.setSoTimeout(2_000);
            socket.setTcpNoDelay(true);
            input = socket.getInputStream();
            output = socket.getOutputStream();
        }

        private static byte[] readFully(InputStream stream, int length) throws IOException {
            byte[] bytes = new byte[length];
            int offset = 0;
            while (offset < length) {
                int read = stream.read(bytes, offset, length - offset);
                if (read < 0) {
                    throw new EOFException("connection closed after " + offset + "/" + length + " bytes");
                }
                offset += read;
            }
            return bytes;
        }

        private void write(byte[] bytes) throws IOException {
            output.write(bytes);
            output.flush();
        }

        private void send(DnyFrame frame) throws IOException {
            write(frame.toByteArray());
        }

        private DnyFrame readFrame() throws IOException {
            byte[] prefix = readFully(input, 3);
            if (prefix[0] != 'D' || prefix[1] != 'N' || prefix[2] != 'Y') {
                throw new IOException("expected DNY header, got " + Arrays.toString(prefix));
            }
            byte[] lengthField = readFully(input, 2);
            int bodyLength = (lengthField[0] & 0xFF) | ((lengthField[1] & 0xFF) << 8);
            byte[] body = readFully(input, bodyLength);
            byte[] frame = new byte[5 + bodyLength];
            System.arraycopy(prefix, 0, frame, 0, 3);
            System.arraycopy(lengthField, 0, frame, 3, 2);
            System.arraycopy(body, 0, frame, 5, bodyLength);
            return DnyFrameCodec.decode(frame);
        }

        private void expectNoData(int timeoutMillis) throws IOException {
            int previous = socket.getSoTimeout();
            socket.setSoTimeout(timeoutMillis);
            try {
                int value = input.read();
                if (value >= 0) {
                    throw new AssertionError("expected no data from server but read a byte");
                }
                throw new EOFException("server closed the connection");
            } catch (SocketTimeoutException expected) {
                // correct: no response was written
            } finally {
                socket.setSoTimeout(previous);
            }
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
