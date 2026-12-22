package com.mohistmc.academy.skill;

/** 一套技能槽。要改槽位请用 {@link PlayerAbilityData#setSlot}，否则改动不会同步给客户端。 */
public final class SkillPreset {

    public static final int SLOT_COUNT = 4;

    private final String[] slots = new String[SLOT_COUNT];

    public String getSlot(int index) {
        if (index < 0 || index >= SLOT_COUNT) return null;
        return slots[index];
    }

    void setSlot(int index, String skillId) {
        if (index < 0 || index >= SLOT_COUNT) return;
        slots[index] = skillId;
    }
}
