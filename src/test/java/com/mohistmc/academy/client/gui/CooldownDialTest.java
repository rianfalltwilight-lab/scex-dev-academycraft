package com.mohistmc.academy.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CooldownDialTest {
    @Test void longCooldownNeverExceedsTheIcon() {
        var dial = new CooldownDial();
        assertEquals(1f, dial.fraction("thunder_clap", 600));
        assertEquals(.5f, dial.fraction("thunder_clap", 300));
        // A late sync nudging the value up is not a new cooldown.
        assertEquals(.505f, dial.fraction("thunder_clap", 303), 1e-6f);
        assertEquals(0f, dial.fraction("thunder_clap", 0));
        assertEquals(1f, dial.fraction("thunder_clap", 400));
    }

    @Test void aReplacementCooldownStartsFull() {
        var dial = new CooldownDial();
        dial.fraction("railgun", 300);
        dial.fraction("railgun", 20);
        assertEquals(1f, dial.fraction("railgun", 160));
    }
}
