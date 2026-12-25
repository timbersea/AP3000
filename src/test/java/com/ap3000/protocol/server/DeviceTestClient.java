package com.ap3000.protocol.server;

import com.ap3000.protocol.frame.DnyFrame;
import com.ap3000.protocol.frame.DnyFrameCodec;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Arrays;

/**
 * Small blocking test client used by second-edition integration tests.
 */
final class DeviceTestClient implements AutoCloseable {

    private final Socket socket;
    private final InputStream input;
    private final OutputStream output;

    DeviceTestClient(int port) throws IOException {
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

    void write(byte[] bytes) throws IOException {
        output.write(bytes);
        output.flush();
    }

    void send(DnyFrame frame) throws IOException {
        write(frame.toByteArray());
    }

    DnyFrame readFrame() throws IOException {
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

    void expectNoData(int timeoutMillis) throws IOException {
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

    void awaitClosed(int timeoutMillis) throws IOException {
        int previous = socket.getSoTimeout();
        socket.setSoTimeout(timeoutMillis);
        try {
            int value = input.read();
            if (value >= 0) {
                throw new AssertionError("expected the server to close the connection");
            }
        } catch (SocketTimeoutException e) {
            throw new AssertionError("connection was not closed within " + timeoutMillis + "ms", e);
        } finally {
            socket.setSoTimeout(previous);
        }
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
