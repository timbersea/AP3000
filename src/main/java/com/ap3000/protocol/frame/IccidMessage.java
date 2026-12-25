package com.ap3000.protocol.frame;

/**
 * ASCII SIM card number sent by the communication module after connecting.
 */
public record IccidMessage(String iccid) implements ProtocolMessage {

    public IccidMessage {
        if (iccid == null || iccid.isEmpty()) {
            throw new IllegalArgumentException("ICCID must not be empty");
        }
    }
}
