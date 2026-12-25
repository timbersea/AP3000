package com.ap3000.protocol.second.model;

/**
 * Server answer 0x02 (card authorization result).
 */
public record CardSwipeResponse(
        long cardId,
        int accountStatus,
        int feeMode,
        long balanceOrValidity,
        int port
) {

    public CardSwipeResponse {
        if (cardId < 0 || cardId > 0xFFFF_FFFFL) {
            throw new IllegalArgumentException("cardId must be an unsigned 32-bit value");
        }
        if (accountStatus < 0 || accountStatus > 0xFF) {
            throw new IllegalArgumentException("accountStatus must be 0..255");
        }
        if (feeMode < 0 || feeMode > 3) {
            throw new IllegalArgumentException("feeMode must be 0..3");
        }
        if (balanceOrValidity < 0 || balanceOrValidity > 0xFFFF_FFFFL) {
            throw new IllegalArgumentException("balanceOrValidity must be an unsigned 32-bit value");
        }
        if (port < 0 || port > 0xFF) {
            throw new IllegalArgumentException("port must be 0..255");
        }
    }

    /**
     * Safe default used when the application does not configure a card authorization service.
     */
    public static CardSwipeResponse deny(CardSwipe02 request) {
        return new CardSwipeResponse(request.cardId(), 0x01, 0, 0, request.port());
    }

    public boolean success() {
        return accountStatus == 0;
    }
}
