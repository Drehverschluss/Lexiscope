package com.drehverschluss.lexiscope.server;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Every request is work for the server. Clicking through the list never gets here, whoever asks without a break has to wait. */
public final class RequestLimit {
    /** So many at once, and one more every few ticks. */
    static final int MOST = 20, TICKS = 2;

    private record State(int tick, int left) {}

    private final Map<UUID, State> states = new HashMap<>();

    public boolean allows(UUID player, int now) {
        State state = states.getOrDefault(player, new State(now, MOST));
        int more = Math.max(0, now - state.tick) / TICKS, left = Math.min(MOST, state.left + more);
        int tick = left == MOST ? now : state.tick + more * TICKS;
        states.put(player, new State(tick, Math.max(0, left - 1)));
        return left > 0;
    }

    void forget(UUID player) {
        states.remove(player);
    }

    void clear() {
        states.clear();
    }
}
