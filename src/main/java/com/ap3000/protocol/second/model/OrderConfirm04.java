package com.ap3000.protocol.second.model;

/**
 * Second-edition port order confirmation 0x04.
 */
public record OrderConfirm04(
        int port,
        int startMethod,
        long cardId,
        int chargeDuration,
        OrderNumber orderNumber
) {
}
