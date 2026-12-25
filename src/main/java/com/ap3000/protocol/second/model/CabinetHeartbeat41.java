package com.ap3000.protocol.second.model;

/**
 * Charging-cabinet heartbeat 0x41.
 */
public record CabinetHeartbeat41(int portCount, long doorStatus, long fanStatus) {
}
