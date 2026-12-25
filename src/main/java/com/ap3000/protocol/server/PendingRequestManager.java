package com.ap3000.protocol.server;

import com.ap3000.protocol.command.Command;
import com.ap3000.protocol.command.PayloadCodec;
import com.ap3000.protocol.frame.DnyFrame;
import com.ap3000.protocol.model.CommandAck;
import io.netty.util.concurrent.ScheduledFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Sends server-originated commands, retransmits once (by default) with the same message id
 * after the 15 second timeout and completes a future with the raw answer payload.
 */
public final class PendingRequestManager {

    private static final Logger log = LoggerFactory.getLogger(PendingRequestManager.class);

    private final ConcurrentMap<PendingKey, PendingRequest> pending = new ConcurrentHashMap<>();
    private final Duration timeout;
    private final int maxRetries;

    public PendingRequestManager(Duration timeout, int maxRetries) {
        this.timeout = timeout;
        this.maxRetries = maxRetries;
    }

    public CompletableFuture<CommandAck> send(DeviceSession session, Command command, byte[] data) {
        return sendPayload(session, command, data).thenApply(PayloadCodec::decodeCommandAck);
    }

    /**
     * Sends a command and completes with the raw data bytes of the matching answer. Callers
     * are responsible for decoding command-specific answers such as 0x82, 0x8B or 0x90.
     */
    public CompletableFuture<byte[]> sendPayload(DeviceSession session, Command command, byte[] data) {
        if (!session.isActive()) {
            return CompletableFuture.failedFuture(new IOException("device is not connected"));
        }
        long physicalId = session.physicalId();
        if (physicalId < 0) {
            return CompletableFuture.failedFuture(new IllegalStateException(
                    "physical id is not known yet; wait for the first DNY frame"));
        }

        while (true) {
            int messageId = session.nextMessageId();
            DnyFrame frame = new DnyFrame(physicalId, messageId, command.code(), data);
            PendingRequest request = new PendingRequest(session, command, frame);
            PendingKey key = new PendingKey(physicalId, messageId);
            if (pending.putIfAbsent(key, request) == null) {
                request.future.whenComplete((result, failure) -> {
                    if (request.future.isCancelled()) {
                        session.channel().eventLoop().execute(
                                () -> request.fail(new IOException("request cancelled")));
                    }
                });
                session.channel().eventLoop().execute(request::start);
                session.send(frame);
                log.debug("发送命令 0x{} 给物理 ID 0x{}，设备编号={}，消息 ID 0x{}",
                        Integer.toHexString(command.code()), Long.toHexString(physicalId),
                        session.deviceNumber(), Integer.toHexString(messageId));
                return request.future;
            }
        }
    }

    /**
     * Matches an inbound acknowledgement by physical id and message id.
     *
     * @return true when a waiting request was found and completed
     */
    public boolean complete(long physicalId, int messageId, DnyFrame frame) {
        PendingRequest request = pending.get(new PendingKey(physicalId, messageId));
        if (request == null) {
            return false;
        }
        if (!request.accepts(frame)) {
            log.debug("忽略命令不匹配的应答: 物理 ID 0x{}, 设备编号={}, 消息 ID 0x{}, 命令 0x{}",
                    Long.toHexString(physicalId), request.session.deviceNumber(),
                    Integer.toHexString(messageId), Integer.toHexString(frame.command()));
            return false;
        }
        request.complete(frame);
        return true;
    }

    /**
     * Fails every outstanding request of a disconnected session.
     */
    public void failSession(DeviceSession session) {
        IOException failure = new IOException("device connection closed");
        pending.forEach((key, request) -> {
            if (request.session == session) {
                request.fail(failure);
            }
        });
    }

    private record PendingKey(long physicalId, int messageId) {
    }

    private final class PendingRequest {
        private final DeviceSession session;
        private final Command command;
        private final DnyFrame frame;
        private final CompletableFuture<byte[]> future = new CompletableFuture<>();
        private int retriesSent;
        private ScheduledFuture<?> timeoutTask;
        private boolean done;

        private PendingRequest(DeviceSession session, Command command, DnyFrame frame) {
            this.session = session;
            this.command = command;
            this.frame = frame;
        }

        private void start() {
            scheduleTimeout();
        }

        private void scheduleTimeout() {
            if (done) {
                return;
            }
            timeoutTask = session.channel().eventLoop().schedule(
                    this::onTimeout, timeout.toNanos(), TimeUnit.NANOSECONDS);
        }

        private void onTimeout() {
            if (done) {
                return;
            }
            if (!session.isActive()) {
                fail(new IOException("device connection closed"));
                return;
            }
            if (retriesSent >= maxRetries) {
                fail(new TimeoutException("no acknowledgement for command 0x"
                        + Integer.toHexString(command.code()) + " (physical id 0x"
                        + Long.toHexString(frame.physicalId()) + ", device number "
                        + session.deviceNumber() + ", message id 0x"
                        + Integer.toHexString(frame.messageId()) + ")"));
                return;
            }
            retriesSent++;
            log.warn("命令 0x{} 超时，向物理 ID 0x{}, 设备编号={} 重发第 {} 次（消息 ID 0x{}）",
                    Integer.toHexString(command.code()), Long.toHexString(frame.physicalId()),
                    session.deviceNumber(), retriesSent, Integer.toHexString(frame.messageId()));
            session.send(frame);
            scheduleTimeout();
        }

        private boolean accepts(DnyFrame answer) {
            if (answer.command() == command.code()) {
                return true;
            }
            // Section 6.3 is headed 0x33 but its command table prints 0x32.
            return command == Command.CLEAR_UPGRADE_DATA
                    && answer.command() == Command.REBOOT_COMM_MODULE.code();
        }

        private void complete(DnyFrame answer) {
            if (done) {
                return;
            }
            done = true;
            cancelTimeout();
            pending.remove(new PendingKey(frame.physicalId(), frame.messageId()), this);
            future.complete(answer.data());
            log.debug("物理 ID 0x{}, 设备编号={} 应答命令 0x{}，数据 {} 字节",
                    Long.toHexString(frame.physicalId()), session.deviceNumber(),
                    Integer.toHexString(command.code()), answer.data().length);
        }

        private void fail(Throwable failure) {
            if (done) {
                return;
            }
            done = true;
            cancelTimeout();
            pending.remove(new PendingKey(frame.physicalId(), frame.messageId()), this);
            future.completeExceptionally(failure);
        }

        private void cancelTimeout() {
            if (timeoutTask != null) {
                timeoutTask.cancel(false);
            }
        }
    }
}
