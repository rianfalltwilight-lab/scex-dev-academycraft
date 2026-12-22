package com.mohistmc.academy.skill.passive;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class VecReflectionRepeatTest {
    @Test void onlyAnEqualOrWeakerHitFromTheSameOriginRepeats() {
        UUID mob = UUID.randomUUID();
        VecDefense defense = new VecDefense(VecDefense.Mode.REFLECTION);
        assertFalse(defense.repeatsFullReflection("lava", null, 4, 100));
        defense.rememberFullReflection("lava", null, 4, 100);
        assertTrue(defense.repeatsFullReflection("lava", null, 4, 109));
        assertFalse(defense.repeatsFullReflection("lava", null, 4, 110));
        assertFalse(defense.repeatsFullReflection("lava", null, 5, 101));
        assertFalse(defense.repeatsFullReflection("mob", mob, 4, 101));
    }
}
