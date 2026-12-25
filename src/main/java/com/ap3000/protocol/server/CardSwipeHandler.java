package com.ap3000.protocol.server;

import com.ap3000.protocol.second.model.CardSwipe02;
import com.ap3000.protocol.second.model.CardSwipeResponse;

/**
 * Business callback for 0x02 card authorization. The protocol layer cannot know account,
 * balance or rate information, so applications must supply this policy. The default denies
 * every card with account status 1 (unregistered) instead of silently allowing charging.
 */
@FunctionalInterface
public interface CardSwipeHandler {

    static CardSwipeHandler denyAll() {
        return (session, swipe) -> CardSwipeResponse.deny(swipe);
    }

    CardSwipeResponse handle(DeviceSession session, CardSwipe02 swipe);
}
