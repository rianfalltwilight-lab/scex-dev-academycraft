package com.mohistmc.academy.skill;

import com.mohistmc.academy.utils.TrackedMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Unit;
import org.jetbrains.annotations.Nullable;

/** 能力系、等级、已学技能和熟练度。 */
final class AbilityProgress {
    static final int MAX_SKILLS = 256;

    @Nullable AbilityCategory category;
    int level;
    /** 本级已攒的升级进度（1.0.7 AbilityData.expAddedThisLevel），只在等级变化时清零。 */
    float levelExp;
    final TrackedMap<Unit> learned = new TrackedMap<>(MAX_SKILLS);
    final TrackedMap<Float> proficiency = new TrackedMap<>(MAX_SKILLS);

    /** 返回等级是否变了。 */
    boolean setLevel(int value) {
        int bounded = Math.clamp(value, 0, 5);
        if (level == bounded) return false;
        level = bounded;
        levelExp = 0;
        return true;
    }

    void setLevelExp(float value) {
        levelExp = Float.isFinite(value) ? Math.clamp(value, 0F, 1024F) : 0F;
    }

    boolean learn(String skillId) {
        boolean added = learned.put(skillId, Unit.INSTANCE);
        if (learned.contains(skillId) && !proficiency.contains(skillId)) proficiency.put(skillId, 0F);
        return added;
    }

    float proficiency(String skillId) {
        Float value = proficiency.get(skillId);
        return value == null ? 0F : value;
    }

    void setProficiency(String skillId, float value) {
        proficiency.put(skillId, Float.isFinite(value) ? Math.clamp(value, 0F, 1F) : 0F);
    }

    void forgetSkills() {
        learned.clear();
        proficiency.clear();
    }

    void save(CompoundTag tag) {
        if (category != null) tag.putString("ability", category.id());
        tag.putInt("level", level);
        tag.putFloat("level_progress_exp", levelExp);
        tag.put("learned", learned.saveKeys());
        CompoundTag values = new CompoundTag();
        for (String skillId : proficiency.keys()) values.putFloat(skillId, proficiency(skillId));
        tag.put("proficiency", values);
    }

    void load(CompoundTag tag) {
        category = AbilityCategory.fromId(tag.getString("ability"));
        setLevel(tag.getInt("level"));
        setLevelExp(tag.getFloat("level_progress_exp"));
        for (Tag skillId : tag.getList("learned", Tag.TAG_STRING)) learn(skillId.getAsString());
        CompoundTag values = tag.getCompound("proficiency");
        for (String skillId : values.getAllKeys()) setProficiency(skillId, values.getFloat(skillId));
    }
}
