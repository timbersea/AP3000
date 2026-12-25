package com.ap3000.protocol.second.model;

/**
 * Server downlink 0x89 (voice playback, marked reserved in the document).
 */
public record VoiceCommand89(boolean interrupt, byte[] voiceSegments) {

    public VoiceCommand89 {
        if (voiceSegments == null) {
            throw new IllegalArgumentException("voiceSegments must not be null");
        }
        if (voiceSegments.length > 240) {
            throw new IllegalArgumentException("voiceSegments must not exceed 240 bytes for a 256-byte packet");
        }
        voiceSegments = voiceSegments.clone();
    }

    @Override
    public byte[] voiceSegments() {
        return voiceSegments.clone();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof VoiceCommand89 that
                && interrupt == that.interrupt
                && java.util.Arrays.equals(voiceSegments, that.voiceSegments);
    }

    @Override
    public int hashCode() {
        return 31 * Boolean.hashCode(interrupt) + java.util.Arrays.hashCode(voiceSegments);
    }
}
