package com.ap3000.protocol.frame;

/**
 * Messages emitted by the protocol decoder. A TCP connection carries ASCII text
 * (ICCID / {@code link}) and binary DNY frames, possibly in the same TCP segment.
 */
public sealed interface ProtocolMessage permits DnyFrame, IccidMessage, LinkHeartbeat {
}
