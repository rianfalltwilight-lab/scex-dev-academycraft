package com.mohistmc.academy.skill.passive;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class VecReflectionRepeatTest {
    @Test void onlyAnEqualOrWeakerHitFromTheSameOriginRepeats() {
        UUID player = UUID.randomUUID(), mob = UUID.randomUUID();
        VecDefenseRuntime.start(player, VecDefenseRuntime.Mode.REFLECTION);
        try {
            assertFalse(VecDefenseRuntime.repeatsFullReflection(player, "lava", null, 4, 100));
            VecDefenseRuntime.rememberFullReflection(player, "lava", null, 4, 100);
            assertTrue(VecDefenseRuntime.repeatsFullReflection(player, "lava", null, 4, 109));
            assertFalse(VecDefenseRuntime.repeatsFullReflection(player, "lava", null, 4, 110));
            assertFalse(VecDefenseRuntime.repeatsFullReflection(player, "lava", null, 5, 101));
            assertFalse(VecDefenseRuntime.repeatsFullReflection(player, "mob", mob, 4, 101));
            // A new activation forgets the previous one.
            VecDefenseRuntime.start(player, VecDefenseRuntime.Mode.REFLECTION);
            assertFalse(VecDefenseRuntime.repeatsFullReflection(player, "lava", null, 4, 101));
        } finally {
            VecDefenseRuntime.stop(player);
        }
    }
}
