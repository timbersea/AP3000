package com.ap3000.protocol.second.model;

/**
 * Device upload 0x02 (card swipe / balance-card query).
 */
public record CardSwipe02(
        long cardId,
        int cardKind,
        int port,
        int balanceCardAmount,
        long timestamp
) {

    public boolean isBalanceQuery() {
        return port == 0xFF;
    }
}
