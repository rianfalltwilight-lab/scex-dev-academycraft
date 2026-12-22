package com.mohistmc.academy.skill;

import com.mohistmc.academy.config.ACConfig;
import com.mohistmc.academy.config.DynamicSkillRules;
import com.mohistmc.academy.data.ProgressionData;
import com.mohistmc.academy.terminal.TerminalData;
import com.mohistmc.academy.tutorial.TutorialProgress;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * 挂在玩家身上的能力数据，也是改动它的唯一入口：能不能学、能不能放、扣费和冷却都在这里决定，
 * 数值分别放在 {@link AbilityProgress}、{@link AbilityResources}、{@link SkillCooldowns} 和 {@link SkillPresets} 里。
 *
 * <p>和放技能无关的三样各管各的：{@link #terminal()}、{@link #tutorial()} 和 {@link #teleportLocations()}。
 * 存档格式见 {@link PlayerAbilityDataCodec}，发给客户端的内容见 {@link AbilitySync}。
 */
public final class PlayerAbilityData {
    public static final float BASE_MAX_CP = 1800;
    /** 1.0.7 default.conf 的 ability.init_cp[5]。 */
    public static final float LEVEL_5_INITIAL_CP = 8000;
    public static final float BASE_MAX_OVERLOAD = 100;
    public static final float BASE_CP_REGEN = 1.0f;
    public static final int PRESET_COUNT = 4;

    private final OwnerAttributes attributes = new OwnerAttributes();
    final AbilityProgress progress = new AbilityProgress();
    final AbilityResources resources = new AbilityResources(progress, attributes);
    final SkillCooldowns cooldowns = new SkillCooldowns();
    final SkillPresets presets = new SkillPresets();
    private final TerminalData terminal = new TerminalData();
    private final TutorialProgress tutorial = new TutorialProgress();
    private final TeleportLocations teleportLocations = new TeleportLocations();
    private boolean active;
    private boolean devMode;
    /** 已经发给客户端的内容；跟着这个对象走，不存盘，死亡后换新对象时会重新发全部。 */
    private final AbilitySync sync = new AbilitySync(this);

    public TerminalData terminal() { return terminal; }
    public TutorialProgress tutorial() { return tutorial; }
    public TeleportLocations teleportLocations() { return teleportLocations; }

    /** 开发者模式：不看等级、学习和费用，什么技能都能放。 */
    public boolean isDevMode() { return devMode; }
    public void setDevMode(boolean devMode) { this.devMode = devMode; }

    // ---------------------------------------------------------------- 能力系和等级

    public @Nullable AbilityCategory getCurrentAbility() { return progress.category; }
    public void setCurrentAbility(@Nullable AbilityCategory category) { progress.category = category; }
    public boolean hasAbility() { return progress.category != null; }
    public int getPlayerLevel() { return progress.level; }

    public void setPlayerLevel(int level) {
        if (!progress.setLevel(level)) return;
        // 原版升降级都会清掉用量增长；现代档保留，由 recalculate 按新等级封顶。
        if (!ProgressionData.keepUsageGrowthOnLevelUp()) resources.growthCp = resources.growthOverload = 0;
        resources.recalculate(true);
    }

    /**
     * 换能力系（1.0.7 AbilityData.setCategory）：等级、升级进度和用量增长保留，0 级变成 1 级；
     * 已学技能、熟练度、预设和冷却清空，CP 补满。传 null 是放弃能力。返回是否真的变了。
     */
    public boolean changeCategory(@Nullable AbilityCategory category) {
        if (category == null) {
            if (!hasAbility()) return false;
            reset();
            cooldowns.clearAll();
            return true;
        }
        if (category.equals(progress.category)) return false;
        progress.category = category;
        if (progress.level == 0) progress.setLevel(1);
        progress.forgetSkills();
        presets.clear();
        cooldowns.clearAll();
        resources.recalculate(true);
        return true;
    }

    /** 回到没有能力的状态。终端、教程、传送点和正在走的冷却不受影响。 */
    public void reset() {
        progress.category = null;
        progress.setLevel(0);
        progress.setLevelExp(0);
        progress.forgetSkills();
        resources.reset();
        presets.clear();
        active = false;
    }

    public float getLevelProgressExp() { return progress.levelExp; }
    public void setLevelProgressExp(float value) { progress.setLevelExp(value); }

    public void addLevelProgress(float skillExp) {
        if (!hasAbility() || !Float.isFinite(skillExp) || skillExp <= 0 || progress.level >= 5) return;
        progress.setLevelExp(progress.levelExp + skillExp);
    }

    public float getLevelProgressThreshold() { return getLevelProgressThreshold(PlayerAbilityData::skillEnabled); }

    /** 升级所需的进度，按本级能用的主动技能个数算；配置里禁用的技能不算（1.0.7 getLevelProgress）。 */
    public float getLevelProgressThreshold(Predicate<String> enabled) {
        int level = progress.level;
        if (!hasAbility() || level < 1 || level > 5) return 0;
        int controllable = 0;
        for (Skill skill : SkillRegistry.getSkillsByCategory(progress.category))
            if (skill.getType() == SkillType.ACTIVE && skill.getLevel() == level && enabled.test(skill.getId())) controllable++;
        return LegacyLevelProgress.threshold(level, controllable);
    }

    public float getLevelProgress() { return LegacyLevelProgress.fraction(progress.levelExp, getLevelProgressThreshold()); }

    public boolean canLevelUp() {
        return LegacyLevelProgress.canLevelUp(hasAbility(), progress.level, progress.levelExp, getLevelProgressThreshold());
    }

    /** 原版的调试命令在 5 级也会填满进度条，但 {@link #canLevelUp} 不会让它再升。 */
    public void maxOutLevelProgress() {
        if (hasAbility()) progress.setLevelExp(getLevelProgressThreshold());
    }

    // ---------------------------------------------------------------- 学习和熟练度

    /** 服务器配置里的 {@code <技能>.enabled}（1.0.7 Skill.isEnabled）。 */
    public static boolean skillEnabled(String skillId) { return ACConfig.Server.skill(skillId).enabled(); }

    /** 学过的技能，只读，按学习的先后排列。 */
    public Set<String> getLearnedSkills() { return progress.learned.keys(); }
    public boolean hasLearnedSkill(String skillId) { return devMode || progress.learned.contains(skillId); }

    public void learnSkill(String skillId) {
        if (progress.learn(skillId)) resources.recalculate(true);
    }

    /** 忘掉一个技能但保留熟练度（同原版调试命令），并把它从所有预设里拿掉。 */
    public boolean unlearnSkill(String skillId) {
        if (!progress.learned.remove(skillId)) return false;
        presets.removeSkill(skillId);
        resources.recalculate(true);
        return true;
    }

    public float getProficiency(String skillId) { return progress.proficiency(skillId); }
    public void setProficiency(String skillId, float value) { progress.setProficiency(skillId, value); }

    public void addProficiency(String skillId, float amount) {
        if (Float.isFinite(amount)) progress.setProficiency(skillId, progress.proficiency(skillId) + amount);
    }

    public boolean canLearnSkill(Skill skill) { return canLearnSkill(skill, PlayerAbilityData::skillEnabled); }

    /** 禁用的技能学不了；作为前置时当它不存在，不会挡住后面的技能（1.0.7 Skill.setParent）。 */
    public boolean canLearnSkill(Skill skill, Predicate<String> enabled) {
        if (!enabled.test(skill.getId())) return false;
        if (devMode) return true;
        if (skill.getCategory() != progress.category || progress.learned.contains(skill.getId())) return false;
        // 要先升级才能学高等级技能，学技能本身不会升级。
        if (skill.getLevel() > progress.level) return false;
        for (Skill.Prerequisite prerequisite : skill.getPrerequisites())
            if (!meets(skill, prerequisite, enabled)) return false;
        return true;
    }

    private boolean meets(Skill skill, Skill.Prerequisite prerequisite, Predicate<String> enabled) {
        String id = prerequisite.skillId();
        if (id.startsWith("any_level_")) {
            int level = Integer.parseInt(id.substring("any_level_".length()));
            for (Skill other : SkillRegistry.getSkillsByCategory(progress.category))
                if (other.getLevel() == level && !other.getId().equals(skill.getId())
                        && progress.learned.contains(other.getId())) return true;
            return false;
        }
        return !enabled.test(id) || progress.learned.contains(id)
                && getProficiency(id) >= prerequisite.effectiveProficiency();
    }

    // ---------------------------------------------------------------- CP 和过载

    /** 每 tick 在 {@link #tick()} 之前调用，抄一份玩家的能力属性。 */
    public void applyAttributes(LivingEntity owner) { attributes.update(owner); }

    public void tick() {
        resources.tick();
        cooldowns.tick();
    }

    public float getCurrentCp() { return resources.cp; }
    public void setCurrentCp(float cp) { resources.setCp(cp); }
    public float getMaxCp() { return resources.maxCp; }
    /** 不含用量增长的上限（CPData.getRawMaxCP），决定回复速度。 */
    public float getRawMaxCp() { return resources.rawMaxCp; }
    public float getUsageMaxCp() { return resources.growthCp; }
    public float getCpRegenRate() { return resources.cpRegen; }

    public float getCurrentOverload() { return resources.overload; }
    public void setCurrentOverload(float overload) { resources.setOverload(overload); }
    public float getMaxOverload() { return resources.maxOverload; }
    public float getRawMaxOverload() { return resources.rawMaxOverload; }
    public float getUsageMaxOverload() { return resources.growthOverload; }

    public void setUsageResourceGrowth(float cp, float overload) { resources.setGrowth(cp, overload); }
    public void recalculateMaxResources(boolean refill) { resources.recalculate(refill); }
    public void restoreCp(float amount) { resources.restoreCp(amount); }
    /** 死亡或睡满一夜：CP 补满，过载和锁定清掉。 */
    public void recoverAll() { resources.recoverAll(); }

    public boolean isOverloadLocked() { return resources.locked; }
    public void setOverloadLocked(boolean locked) { resources.locked = locked; }
    /** 锁定了，而且过载还没开始往下降（CPData.isOverloaded）。 */
    public boolean isOverloaded() { return resources.locked && resources.overloadDelay > 0; }
    /** 是不是刚刚过载锁定；取走后就没了。 */
    public boolean consumeOverloadTrigger() { return resources.takeLockTrigger(); }

    public boolean isCreativeExempt() { return resources.creativeExempt; }
    public void setCreativeExempt(boolean exempt) { resources.creativeExempt = exempt; }

    public float getProficiencyGainScale() { return attributes.proficiencyGain; }
    public float getCooldownScale() { return attributes.cooldown; }

    /** 这个技能实际的 CP 倍率：玩家属性乘上熟练度折扣（1.0.7 没有折扣）。 */
    public float cpCostFactor(String skillId) {
        float discount = ProgressionData.proficiencyCpDiscount();
        float factor = attributes.cpCost * (1 - discount * Math.clamp(getProficiency(skillId), 0, 1));
        return Float.isFinite(factor) ? Math.max(0, factor) : 1;
    }

    public boolean canAffordCp(float cp) { return resources.canAfford(cp); }
    /** 记下因为 CP 不够而没放出来的技能要多少 CP，只用来提示玩家。 */
    public void noteCpShortfall(float neededCp) { resources.cpShortfall = neededCp; }

    /** 取走上面记下的数；没有记过或现在已经够了时是 0。 */
    public float takeCpShortfall() {
        float needed = resources.cpShortfall;
        resources.cpShortfall = 0;
        return needed > 0 && !canAffordCp(needed) ? needed : 0;
    }

    /** 扣一次由技能自己算出来的费用；付不起时不扣，返回 false。 */
    public boolean tryConsumeDynamic(float cpCost, float overloadCost) {
        return devMode || resources.tryPay(cpCost, overloadCost);
    }

    /** CP 不够也照样扣到 0 并算成功，只有过载锁定时失败（1.0.7 consumeWithForce，传送系在用）。 */
    public boolean consumeDynamicForced(float cpCost, float overloadCost) {
        return devMode || resources.payForced(cpCost, overloadCost);
    }

    /** 扣费前后各拍一张，之后可以用 {@link #rollbackDynamicPayment} 退掉这一次。 */
    public record DynamicResources(float cp, float overload, float growthCp, float growthOverload,
                                   int cpDelay, int overloadDelay, boolean overloadLocked) {}

    public DynamicResources captureDynamicResources() { return resources.capture(); }

    /** 只退这一次扣费，期间别处造成的变化保留。 */
    public void rollbackDynamicPayment(DynamicResources before, DynamicResources paid) {
        if (!devMode) resources.rollback(before, paid);
    }

    // ---------------------------------------------------------------- 放技能和冷却

    public boolean canUseSkill(Skill skill) {
        String id = skill.getId();
        var tuning = ACConfig.Server.skill(id);
        if (!tuning.enabled()) return false;
        if (devMode) return true;
        if (resources.locked || progress.category != skill.getCategory() || progress.level < skill.getLevel()
                || !hasLearnedSkill(id) || isOnCooldown(id)) return false;
        // 自己算费用的技能由它自己检查够不够，注册表里的费用只是给界面看的估计值。
        SkillEffect effect = skill.getEffect();
        return effect != null && !effect.appliesBaseResourceCost()
                || canAffordCp(skill.getBaseCpCost() * tuning.cp() * cpCostFactor(id));
    }

    public void useSkill(Skill skill) {
        if (!canUseSkill(skill)) return;
        String id = skill.getId();
        SkillEffect effect = skill.getEffect();
        if (!devMode && (effect == null || effect.appliesBaseResourceCost())) {
            var tuning = ACConfig.Server.skill(id);
            resources.settle(skill.getBaseCpCost() * tuning.cp() * cpCostFactor(id), skill.getBaseOverload() * tuning.overload());
        }
        if (effect != null) setCooldown(id, effect.getCooldownTicks(getProficiency(id)));
    }

    /** 开始冷却，会乘上数据包和玩家属性里的冷却倍率。正在冷却时取较长的那个，要缩短请先清除。 */
    public void setCooldown(String skillId, int ticks) {
        if (ticks <= 0) return;
        int tuned = DynamicSkillRules.cooldown(skillId, ticks);
        setCooldownRaw(skillId, attributes.cooldown == 1 ? tuned
                : (int) Math.clamp(Math.round((double) tuned * attributes.cooldown), 1, Integer.MAX_VALUE));
    }

    /** 同上，但不乘倍率。 */
    public void setCooldownRaw(String skillId, int ticks) { cooldowns.start(skillId, ticks); }
    public boolean isOnCooldown(String skillId) { return cooldowns.remaining(skillId) > 0; }
    public int getCooldownTicks(String skillId) { return cooldowns.remaining(skillId); }
    public boolean clearCooldown(String skillId) { return cooldowns.clear(skillId); }
    /** 清掉全部冷却，返回清了几个。 */
    public int clearCooldowns() { return cooldowns.clearAll(); }

    // ---------------------------------------------------------------- 开关和预设

    public boolean isAbilityActive() { return active; }
    public void setAbilityActive(boolean active) { this.active = active; }
    public void toggleAbilityActive() { active = !active; }

    /** 编号不对时给第一套。 */
    public SkillPreset getPreset(int index) { return presets.get(index < 0 || index >= PRESET_COUNT ? 0 : index); }
    public SkillPreset getCurrentPreset() { return presets.get(presets.current()); }
    public int getCurrentPresetIndex() { return presets.current(); }
    public void setCurrentPreset(int index) { presets.select(index); }
    public void setSlot(int preset, int slot, @Nullable String skillId) { presets.setSlot(preset, slot, skillId); }
    public void clearSlot(int preset, int slot) { presets.setSlot(preset, slot, null); }
    public @Nullable String getSlotSkillId(int preset, int slot) { return presets.get(preset).getSlot(slot); }

    public @Nullable Skill getSlotSkill(int preset, int slot) {
        String id = getSlotSkillId(preset, slot);
        return id == null ? null : SkillRegistry.getSkill(progress.category, id);
    }

    // ---------------------------------------------------------------- 存档和同步

    void save(CompoundTag tag) {
        resources.recalculate(false);
        progress.save(tag);
        resources.save(tag);
        cooldowns.save(tag);
        presets.save(tag);
        tag.putBoolean("ability_active", active);
        tag.putBoolean("dev_mode", devMode);
        terminal.save(tag);
        tutorial.save(tag);
        teleportLocations.save(tag);
    }

    void load(CompoundTag tag) {
        progress.load(tag);
        resources.load(tag);
        cooldowns.load(tag);
        presets.load(tag);
        active = tag.getBoolean("ability_active");
        devMode = tag.getBoolean("dev_mode");
        terminal.load(tag);
        tutorial.load(tag);
        teleportLocations.load(tag);
    }

    /** 立刻把变了的部分发给客户端。不调用也会在 {@link AbilitySync#INTERVAL_TICKS} 内自动发。 */
    public void syncTo(Player player) {
        if (player instanceof ServerPlayer serverPlayer) sync.sendChanges(serverPlayer);
    }

    /** 发送全部内容；进服、重生和换维度时客户端那边是空的，要用这个。 */
    public void syncFullTo(ServerPlayer player) { sync.sendAll(player); }

    /** 拒绝切换预设时，把实际的预设再发一遍，纠正客户端的显示。 */
    public void resendPresetTo(ServerPlayer player) { sync.resendPreset(player); }
}
