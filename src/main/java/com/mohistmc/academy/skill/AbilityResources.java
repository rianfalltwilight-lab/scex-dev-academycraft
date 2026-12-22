package com.mohistmc.academy.skill;

import com.mohistmc.academy.config.ACConfig;
import com.mohistmc.academy.config.LegacyAbilityRules;
import com.mohistmc.academy.data.ProgressionData;
import com.mohistmc.academy.skill.PlayerAbilityData.DynamicResources;
import net.minecraft.nbt.CompoundTag;

/**
 * 计算力（CP）和过载：上限、扣费、回复和过载锁定，规则来自 1.0.7 的 CPData。
 * 上限由等级、课程、用量增长和玩家属性算出，不单独保存。
 */
final class AbilityResources {
    private static final int MAX_DELAY = 1200;

    private final AbilityProgress progress;
    private final OwnerAttributes attributes;

    float cp = PlayerAbilityData.BASE_MAX_CP;
    float maxCp = PlayerAbilityData.BASE_MAX_CP;
    float overload;
    float maxOverload = PlayerAbilityData.BASE_MAX_OVERLOAD;
    /** 用得越多上限越高（CPData.addMaxCP / addMaxOverload），和等级、课程的部分分开存。 */
    float growthCp;
    float growthOverload;
    /** 不含用量增长的上限（CPData.getRawMaxCP），回复速度按它算。 */
    float rawMaxCp = PlayerAbilityData.BASE_MAX_CP;
    float rawMaxOverload = PlayerAbilityData.BASE_MAX_OVERLOAD;
    float cpRegen = PlayerAbilityData.BASE_CP_REGEN;
    int cpDelay;
    int overloadDelay;
    /** 过载到顶后锁定（1.0.7 的 !overloadFine），锁定期间不能用任何能力，降下来才解开。 */
    boolean locked;
    /** 刚刚锁定，等服务端这一 tick 去中断技能并发事件。 */
    private boolean lockTriggered;
    /** 每 tick 照抄玩家是不是创造模式；原版创造模式既不扣 CP 也不加过载。 */
    boolean creativeExempt;
    /** 上次因为 CP 不够被拒绝时要多少，只用来提示。 */
    float cpShortfall;

    AbilityResources(AbilityProgress progress, OwnerAttributes attributes) {
        this.progress = progress;
        this.attributes = attributes;
    }

    void setCp(float value) { cp = clamp(value, maxCp); }
    void setOverload(float value) { overload = clamp(value, maxOverload); }

    void setGrowth(float cp, float overload) {
        growthCp = clamp(cp, LegacyResourceProgression.maxAddedCp(progress.level));
        growthOverload = clamp(overload, LegacyResourceProgression.maxAddedOverload(progress.level));
        recalculate(false);
    }

    void setDelays(int cp, int overload) {
        cpDelay = Math.clamp(cp, 0, MAX_DELAY);
        overloadDelay = Math.clamp(overload, 0, MAX_DELAY);
    }

    /** 等级、课程、属性或数据包变了之后重算上限；{@code refill} 时补满 CP、清空过载。 */
    void recalculate(boolean refill) {
        int level = progress.category == null ? 0 : progress.level;
        boolean brain = progress.learned.contains("brain_course");
        boolean advanced = progress.learned.contains("brain_course_advanced");
        growthCp = clamp(growthCp, LegacyResourceProgression.maxAddedCp(level));
        growthOverload = clamp(growthOverload, LegacyResourceProgression.maxAddedOverload(level));
        rawMaxCp = attributes.maxCp * (LegacyResourceProgression.initialCp(level)
                + LegacyResourceProgression.courseCpBonus(brain, advanced));
        maxCp = rawMaxCp + attributes.maxCp * growthCp;
        rawMaxOverload = attributes.maxOverload * (LegacyResourceProgression.initialOverload(level)
                + LegacyResourceProgression.courseOverloadBonus(advanced));
        maxOverload = rawMaxOverload + attributes.maxOverload * growthOverload;
        cpRegen = PlayerAbilityData.BASE_CP_REGEN * attributes.cpRegen
                * LegacyResourceProgression.recoveryMultiplier(progress.learned.contains("mind_course"));
        if (refill) {
            cp = maxCp;
            overload = 0;
        } else {
            setCp(cp);
            setOverload(overload);
        }
    }

    void tick() {
        recalculate(false);
        var rules = ACConfig.Server.legacyRules();
        if (cpDelay > 0) cpDelay--;
        else cp = Math.min(cp + LegacyAbilityRules.cpRecovery(cp, rawMaxCp, cpRegen, rules), maxCp);
        if (overloadDelay > 0) overloadDelay--;
        else overload = Math.max(overload - attributes.overloadRecovery
                * LegacyAbilityRules.overloadRecovery(overload, rawMaxOverload, rules), 0);
        // 原版要降到 0 才解锁；现代档降到上限的 overload_unlock_fraction 就解锁。
        float unlockAt = ProgressionData.overloadUnlockFraction() * maxOverload;
        if (overload <= 0 || (unlockAt > 0 && overload <= unlockAt)) locked = false;
    }

    boolean canAfford(float amount) { return creativeExempt || cp >= amount; }

    void restoreCp(float amount) {
        if (Float.isFinite(amount) && amount > 0) cp = Math.min(maxCp, cp + amount);
    }

    /** 死亡、睡满一夜（CPData.recoverAll）：CP 补满，过载和锁定清掉。 */
    void recoverAll() {
        cp = maxCp;
        overload = 0;
        locked = lockTriggered = false;
    }

    /** 取走“刚刚锁定”的标记。 */
    boolean takeLockTrigger() {
        boolean triggered = lockTriggered;
        lockTriggered = false;
        return triggered;
    }

    // ---------------------------------------------------------------- 扣费

    /** 付得起才扣。过载不会导致拒绝：加到顶为止，然后锁定。 */
    boolean tryPay(float cpCost, float overloadCost) {
        if (!validCost(cpCost, overloadCost) || locked || !canAfford(cpCost)) return false;
        settle(cpCost, overloadCost);
        return true;
    }

    /** 原版 consumeWithForce：有多少扣多少，不会因为不够而拒绝。锁定期间仍然不行。 */
    boolean payForced(float cpCost, float overloadCost) {
        if (!validCost(cpCost, overloadCost) || locked) return false;
        settle(Math.min(cp, cpCost), overloadCost, cpCost);
        return true;
    }

    void settle(float cpCost, float overloadCost) { settle(cpCost, overloadCost, cpCost); }

    /** 用量增长按标价算；创造模式不扣费，但照样增长（CPData.performInternal）。 */
    private void settle(float cpPaid, float overloadCost, float cpCost) {
        var rules = ACConfig.Server.legacyRules();
        if (!creativeExempt) {
            cp -= cpPaid;
            overload = Math.min(maxOverload, overload + overloadCost);
            if (maxOverload > 0 && overload >= maxOverload && !locked) locked = lockTriggered = true;
            cpDelay = rules.cpDelay();
            overloadDelay = rules.overloadDelay();
        }
        growthCp = LegacyResourceProgression.growCp(growthCp, cpCost, rules.maxCpGrowth(), progress.level);
        growthOverload = LegacyResourceProgression.growOverload(growthOverload, overloadCost,
                rules.maxOverloadGrowth(), progress.level);
        recalculate(false);
    }

    DynamicResources capture() {
        return new DynamicResources(cp, overload, growthCp, growthOverload, cpDelay, overloadDelay, locked);
    }

    /** 只退回这一次扣费的差额，扣费之后外部造成的变化保留。 */
    void rollback(DynamicResources before, DynamicResources paid) {
        cp += before.cp() - paid.cp();
        overload += before.overload() - paid.overload();
        growthCp += before.growthCp() - paid.growthCp();
        growthOverload += before.growthOverload() - paid.growthOverload();
        if (cpDelay == paid.cpDelay()) cpDelay = before.cpDelay();
        if (overloadDelay == paid.overloadDelay()) overloadDelay = before.overloadDelay();
        // 退了款，它触发的锁定也要跟着撤掉。
        if (!before.overloadLocked() && paid.overloadLocked() && overload < maxOverload) locked = lockTriggered = false;
        recalculate(false);
    }

    void reset() {
        cp = maxCp = PlayerAbilityData.BASE_MAX_CP;
        overload = growthCp = growthOverload = 0;
        maxOverload = PlayerAbilityData.BASE_MAX_OVERLOAD;
        cpRegen = PlayerAbilityData.BASE_CP_REGEN;
        locked = lockTriggered = false;
    }

    // ---------------------------------------------------------------- 存档

    void save(CompoundTag tag) {
        tag.putFloat("cp", cp);
        tag.putFloat("max_cp", maxCp);
        tag.putFloat("overload", overload);
        tag.putFloat("max_overload", maxOverload);
        // 重新登录不能解除锁定，和原版一样要存。
        tag.putBoolean("overload_locked", locked);
        tag.putFloat("usage_max_cp", growthCp);
        tag.putFloat("usage_max_overload", growthOverload);
        tag.putFloat("cp_regen", cpRegen);
        tag.putInt("cp_recovery_delay", cpDelay);
        tag.putInt("overload_recovery_delay", overloadDelay);
    }

    /** 要在 {@link AbilityProgress#load} 之后调用。上限只存来给人看，读取时重算。 */
    void load(CompoundTag tag) {
        setGrowth(tag.getFloat("usage_max_cp"), tag.getFloat("usage_max_overload"));
        setCp(tag.getFloat("cp"));
        setOverload(tag.getFloat("overload"));
        locked = tag.getBoolean("overload_locked");
        setDelays(tag.getInt("cp_recovery_delay"), tag.getInt("overload_recovery_delay"));
    }

    private static boolean validCost(float cpCost, float overloadCost) {
        return Float.isFinite(cpCost) && Float.isFinite(overloadCost) && cpCost >= 0 && overloadCost >= 0;
    }

    private static float clamp(float value, float max) { return Float.isFinite(value) ? Math.clamp(value, 0, max) : 0; }
}
