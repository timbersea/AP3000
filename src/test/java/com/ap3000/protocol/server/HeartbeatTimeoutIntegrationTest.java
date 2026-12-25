package com.ap3000.protocol.server;

import com.ap3000.protocol.TestSupport;
import com.ap3000.protocol.command.Command;
import com.ap3000.protocol.frame.DnyFrame;
import com.ap3000.protocol.frame.DnyFrameCodec;
import com.ap3000.protocol.model.CommandAck;
import com.ap3000.protocol.second.model.RuntimeParams11;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeartbeatTimeoutIntegrationTest {

    private static final long PHYSICAL_ID = 0x04AB373BL;
    private static final long THIRD_EDITION_PHYSICAL_ID = 0x09D62684L;
    private static final Instant FIXED_NOW = Instant.ofEpochSecond(1604934878L);

    private static final String REGISTER_20 = "44 4E 59 13 00 3B 37 AB 04 B9 00 20 7E 00 02 14 21 00 00 00 E4 00 91 04";
    private static final String THIRD_HEARTBEAT = "44 4E 59 29 00 84 26 D6 09 04 00 11 65 00 01 5C 5C A9 5F 1F 06 "
            + "38 39 38 36 30 34 31 33 31 36 31 38 39 32 30 30 39 32 37 35 50 D8 01 3F 0A";

    private static ProtocolServer start(ProtocolServerConfig config) {
        return new ProtocolServer(config, FirmwareProvider.empty(), FskConfigProvider.empty()).start();
    }

    private static ProtocolServerConfig config(Duration secondInterval,
                                               Duration thirdInterval,
                                               Duration grace) {
        return ProtocolServerConfig.builder()
                .port(0)
                .sendInterval(Duration.ZERO)
                .commandTimeout(Duration.ofSeconds(5))
                .commandRetries(1)
                .firmwareTimeout(Duration.ofSeconds(5))
                .secondEditionHeartbeatInterval(secondInterval)
                .thirdEditionHeartbeatInterval(thirdInterval)
                .heartbeatMissed(2)
                .heartbeatGrace(grace)
                .clock(Clock.fixed(FIXED_NOW, ZoneOffset.UTC))
                .build();
    }

    private static void registerSecondEditionDevice(DeviceTestClient client) throws Exception {
        DnyFrame registration = DnyFrameCodec.decode(TestSupport.hex(REGISTER_20));
        client.send(registration);
        DnyFrame answer = client.readFrame();
        assertEquals(Command.DEVICE_REGISTER_20.code(), answer.command());
        assertEquals(0, answer.data().length == 1 ? answer.data()[0] : -1);
    }

    @Test
    void linkHeartbeatKeepsTheConnectionAliveUntilItStops() throws Exception {
        // second-edition timeout = 2 * 150ms + 50ms = 350ms
        try (ProtocolServer server = start(config(Duration.ofMillis(150), Duration.ofSeconds(5),
                Duration.ofMillis(50)));
             DeviceTestClient client = new DeviceTestClient(server.port())) {
            registerSecondEditionDevice(client);

            for (int i = 0; i < 8; i++) {
                client.write(TestSupport.ascii("link"));
                Thread.sleep(100);
            }
            assertTrue(server.findSession(PHYSICAL_ID)
                    .map(DeviceSession::isActive).orElse(false), "link must restart the heartbeat deadline");

            // Stop sending link; the watchdog must close the connection after the 350ms timeout.
            client.awaitClosed(2_000);
        }
    }

    @Test
    void thirdEditionHeartbeatUsesTheLongerThirdEditionDeadline() throws Exception {
        // second timeout = 350ms, third timeout = 2 * 5s + 50ms
        try (ProtocolServer server = start(config(Duration.ofMillis(150), Duration.ofSeconds(5),
                Duration.ofMillis(50)));
             DeviceTestClient client = new DeviceTestClient(server.port())) {
            client.write(TestSupport.hex(THIRD_HEARTBEAT));

            Thread.sleep(600);
            assertTrue(server.findSession(THIRD_EDITION_PHYSICAL_ID)
                            .map(DeviceSession::isActive).orElse(false),
                    "0x11 must switch the connection to the third-edition heartbeat deadline");
        }
    }

    @Test
    void heartbeatTimeoutFailsAnOutstandingPendingCommand() throws Exception {
        try (ProtocolServer server = start(config(Duration.ofMillis(150), Duration.ofSeconds(5),
                Duration.ofMillis(50)));
             DeviceTestClient client = new DeviceTestClient(server.port())) {
            registerSecondEditionDevice(client);

            CompletableFuture<CommandAck> pending = server.control().byPhysicalId(PHYSICAL_ID).resetDevice();
            DnyFrame command = client.readFrame();
            assertEquals(Command.RESET_DEVICE_87.code(), command.command());

            // No acknowledgement and no heartbeat/link: the heartbeat timeout closes the
            // channel and must fail the pending command instead of leaving it blocked.
            assertThrows(ExecutionException.class, () -> pending.get(3, TimeUnit.SECONDS));
        }
    }

    @Test
    void successful0x83UpdatesTheSecondEditionHeartbeatDeadline() throws Exception {
        // old second-edition timeout = 2 * 500ms + 100ms = 1.1s
        try (ProtocolServer server = start(config(Duration.ofMillis(500), Duration.ofSeconds(5),
                Duration.ofMillis(100)));
             DeviceTestClient client = new DeviceTestClient(server.port())) {
            registerSecondEditionDevice(client);

            RuntimeParams11 params = new RuntimeParams11(3, 10, 20, 1800, 3600, 5);
            CompletableFuture<CommandAck> pending =
                    server.control().byPhysicalId(PHYSICAL_ID).setRuntimeParams11(params);
            DnyFrame command = client.readFrame();
            assertEquals(Command.SET_RUNTIME_PARAMS_11_83.code(), command.command());
            client.send(new DnyFrame(command.physicalId(), command.messageId(), command.command(),
                    new byte[]{0}));
            assertTrue(pending.get(2, TimeUnit.SECONDS).success());

            // New deadline is 2 * 5s + 100ms. Wait beyond the old 1.1s deadline.
            Thread.sleep(1_500);
            assertTrue(server.findSession(PHYSICAL_ID)
                            .map(DeviceSession::isActive).orElse(false),
                    "successful 0x83 must apply its heartbeat interval to the watchdog");
        }
    }
}
