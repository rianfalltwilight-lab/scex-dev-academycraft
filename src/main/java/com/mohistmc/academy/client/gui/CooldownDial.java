package com.mohistmc.academy.client.gui;

import java.util.HashMap;
import java.util.Map;

/**
 * Remaining share of each running cooldown for the key-hint mask. Only the remaining ticks are
 * synchronized, and the real length varies (charge time, tuning, attributes), so the length is
 * the largest value seen since the cooldown started.
 */
final class CooldownDial {
    /** A rise larger than sync jitter means a new cooldown replaced the one last seen. */
    private static final int RESTART_TICKS = 10;
    private record Seen(int peak, int last) {}
    private final Map<String, Seen> seen = new HashMap<>();

    /** 0 when ready, otherwise (0, 1]. */
    float fraction(String skillId, int remaining) {
        if (remaining <= 0) {
            seen.remove(skillId);
            return 0;
        }
        Seen old = seen.get(skillId);
        int peak = old == null || remaining > old.last + RESTART_TICKS ? remaining : Math.max(old.peak, remaining);
        seen.put(skillId, new Seen(peak, remaining));
        return (float) remaining / peak;
    }

    void clear() {
        seen.clear();
    }
}
