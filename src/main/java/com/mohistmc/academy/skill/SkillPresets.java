package com.mohistmc.academy.skill;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** 四套技能槽预设，和正在用的是哪一套。 */
final class SkillPresets {
    private static final int SLOTS = PlayerAbilityData.PRESET_COUNT * SkillPreset.SLOT_COUNT;

    private final List<SkillPreset> presets = Stream.generate(SkillPreset::new).limit(PlayerAbilityData.PRESET_COUNT).toList();
    private int current;
    private int revision;

    /** 槽位内容变化时加一；换一套预设不算。 */
    int revision() { return revision; }
    int current() { return current; }
    void select(int index) { current = Math.clamp(index, 0, presets.size() - 1); }
    SkillPreset get(int index) { return presets.get(index); }

    void setSlot(int preset, int slot, String skillId) {
        get(preset).setSlot(slot, skillId);
        revision++;
    }

    void removeSkill(String skillId) {
        for (int i = 0; i < SLOTS; i++) if (skillId.equals(slot(i))) setSlot(i / SkillPreset.SLOT_COUNT, i % SkillPreset.SLOT_COUNT, null);
    }

    void clear() {
        for (int i = 0; i < SLOTS; i++) setSlot(i / SkillPreset.SLOT_COUNT, i % SkillPreset.SLOT_COUNT, null);
        current = 0;
    }

    private String slot(int index) { return get(index / SkillPreset.SLOT_COUNT).getSlot(index % SkillPreset.SLOT_COUNT); }

    /** 全部槽位排成一行，空槽是空字符串。 */
    List<String> slots() {
        List<String> slots = new ArrayList<>(SLOTS);
        for (int i = 0; i < SLOTS; i++) slots.add(slot(i) == null ? "" : slot(i));
        return slots;
    }

    void setSlots(List<String> slots) {
        for (int i = 0; i < SLOTS; i++) {
            String skillId = i < slots.size() && !slots.get(i).isEmpty() ? slots.get(i) : null;
            setSlot(i / SkillPreset.SLOT_COUNT, i % SkillPreset.SLOT_COUNT, skillId);
        }
    }

    void save(CompoundTag tag) {
        tag.putInt("current_preset", current);
        CompoundTag all = new CompoundTag();
        for (int p = 0; p < presets.size(); p++) {
            CompoundTag one = new CompoundTag();
            for (int s = 0; s < SkillPreset.SLOT_COUNT; s++) {
                String skillId = get(p).getSlot(s);
                if (skillId != null) one.putString("slot_" + s, skillId);
            }
            all.put("preset_" + p, one);
        }
        tag.put("presets", all);
    }

    void load(CompoundTag tag) {
        select(tag.getInt("current_preset"));
        CompoundTag all = tag.getCompound("presets");
        for (int p = 0; p < presets.size(); p++) {
            CompoundTag one = all.getCompound("preset_" + p);
            for (int s = 0; s < SkillPreset.SLOT_COUNT; s++)
                if (one.contains("slot_" + s, Tag.TAG_STRING)) setSlot(p, s, one.getString("slot_" + s));
        }
    }
}
