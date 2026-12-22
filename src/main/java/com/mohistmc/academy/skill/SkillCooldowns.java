package com.mohistmc.academy.skill;

import com.mohistmc.academy.utils.TrackedMap;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

/** 各技能剩余的冷却。存的是到期时刻，所以没有技能到期的 tick 只需要拨一下钟。 */
final class SkillCooldowns {
    static final int MAX_TICKS = 20 * 60 * 60;

    private final Map<String, Integer> expiresAt = new HashMap<>();
    private int clock;
    private int nextExpiry;
    private int revision;

    /** 剩余时间每 tick 都在变，所以只要还有技能在冷却，每 tick 都会加一。 */
    int revision() { return revision; }

    int remaining(String skillId) {
        Integer expiry = expiresAt.get(skillId);
        return expiry == null ? 0 : expiry - clock;
    }

    /** 和 1.0.7 的 CooldownData.doSet 一样，正在冷却时取较长的那个，不会缩短。 */
    void start(String skillId, int ticks) {
        if (ticks <= 0 || !TrackedMap.validKey(skillId)) return;
        if (expiresAt.isEmpty()) {
            clock = 0;
            nextExpiry = Integer.MAX_VALUE;
        }
        int expiry = expiresAt.merge(skillId, clock + Math.min(ticks, MAX_TICKS), Math::max);
        nextExpiry = Math.min(nextExpiry, expiry);
        revision++;
    }

    boolean clear(String skillId) {
        if (expiresAt.remove(skillId) == null) return false;
        revision++;
        return true;
    }

    int clearAll() {
        int count = expiresAt.size();
        if (count > 0) revision++;
        expiresAt.clear();
        return count;
    }

    void tick() {
        if (expiresAt.isEmpty()) return;
        revision++;
        if (++clock < nextExpiry) return;
        expiresAt.values().removeIf(expiry -> expiry <= clock);
        nextExpiry = expiresAt.values().stream().mapToInt(Integer::intValue).min().orElse(Integer.MAX_VALUE);
    }

    Map<String, Integer> remaining() {
        Map<String, Integer> remaining = new HashMap<>();
        expiresAt.forEach((skillId, expiry) -> remaining.put(skillId, expiry - clock));
        return remaining;
    }

    void replace(Map<String, Integer> remaining) {
        clearAll();
        remaining.forEach(this::start);
    }

    void save(CompoundTag tag) {
        CompoundTag values = new CompoundTag();
        remaining().forEach(values::putInt);
        tag.put("cooldowns", values);
    }

    void load(CompoundTag tag) {
        CompoundTag values = tag.getCompound("cooldowns");
        for (String skillId : values.getAllKeys()) start(skillId, values.getInt(skillId));
    }
}
