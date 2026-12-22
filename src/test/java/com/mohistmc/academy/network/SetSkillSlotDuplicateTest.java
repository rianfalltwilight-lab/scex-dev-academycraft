package com.mohistmc.academy.network;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.SkillPreset;
import org.junit.jupiter.api.Test;

class SetSkillSlotDuplicateTest {
    private static SkillPreset railgunInFirstSlot() {
        PlayerAbilityData data = new PlayerAbilityData();
        data.setSlot(0, 0, "railgun");
        return data.getPreset(0);
    }

    @Test
    void rejectsSkillAlreadyBoundToAnotherSlot() {
        SkillPreset preset = railgunInFirstSlot();
        assertTrue(SetSkillSlotPacket.isBoundElsewhere(preset, 2, "railgun"));
    }

    @Test
    void allowsRebindingTheSameSlotAndUnusedSkills() {
        SkillPreset preset = railgunInFirstSlot();
        assertFalse(SetSkillSlotPacket.isBoundElsewhere(preset, 0, "railgun"));
        assertFalse(SetSkillSlotPacket.isBoundElsewhere(preset, 1, "arc_gen"));
        assertFalse(SetSkillSlotPacket.isBoundElsewhere(null, 1, "arc_gen"));
    }
}
