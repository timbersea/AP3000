package com.ap3000.protocol.command;

/**
 * Raised when the command payload does not have the shape required by the protocol.
 */
public class ProtocolDataException extends RuntimeException {

    public ProtocolDataException(String message) {
        super(message);
    }

    public ProtocolDataException(String message, Throwable cause) {
        super(message, cause);
    }
}
