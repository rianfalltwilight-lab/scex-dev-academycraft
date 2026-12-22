package com.mohistmc.academy.skill.ability.electromaster;

import com.mohistmc.academy.skill.ChargeSound;
import com.mohistmc.academy.config.DynamicSkillRules;
import com.mohistmc.academy.api.mob.MobCastContext;
import com.mohistmc.academy.api.mob.MobCastable;

import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.cast.SkillCast;
import com.mohistmc.academy.world.AcademySounds;
import com.mohistmc.academy.world.effect.EffectHelper;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

import static com.mohistmc.academy.utils.MathUtils.lerpf;

/** 生物电强化 —— 蓄力后获得多种药水效果 */
public class BodyIntensifyEffect implements ChargingSkillEffect<Void>, MobCastable {

    private static final int MIN_TICKS = 10;
    private static final int MAX_TICKS = 40;
    private static final int MAX_TOLERANT_TICKS = 100;

    private static final List<MobEffectInstance> BASE_EFFECTS = List.of(
            new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 0, 3),
            new MobEffectInstance(MobEffects.JUMP, 0, 1),
            new MobEffectInstance(MobEffects.REGENERATION, 0, 1),
            new MobEffectInstance(MobEffects.DAMAGE_BOOST, 0, 1),
            new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 0, 1)
    );

    @Override
    public String getId() {
        return "body_intensify";
    }
    @Override public ChargeSound chargeSound() { return ChargeSound.loop(AcademySounds.EM_INTENSIFY_LOOP, 1F); }
    @Override public boolean appliesBaseResourceCost(){return false;}
    @Override public boolean grantsActivationProficiency(){return false;}

    @Override
    public int getMinChargeTicks() {
        return MIN_TICKS;
    }

    @Override
    public int getMaxChargeTicks() {
        return MAX_TICKS;
    }

    @Override public int getSessionTimeoutTicks(PlayerAbilityData data) { return MAX_TOLERANT_TICKS; }
    @Override public TickResult getSessionTimeoutResult() { return TickResult.ABORT_RESOURCE; }

    @Override
    public boolean canStartCharging(ServerPlayer player, PlayerAbilityData data) {
        return DynamicSkillRules.canPay(data, getId(), 0,
                lerpf(200, 120, data.getProficiency(getId())));
    }

    @Override
    public boolean canRelease(SkillCast<Void> cast) {
        return cast.ticks() < MAX_TOLERANT_TICKS;
    }

    @Override
    public boolean start(SkillCast<Void> cast) {
        if (!DynamicSkillRules.tryPay(cast.data(), getId(), 0, lerpf(200, 120, cast.proficiency()))) return false;
        cast.holdOverload();
        return true;
    }

    /**
     * Legacy MSG_EFFECT_END(false): resource exhaustion and over-holding are never a successful
     * release, even after the minimum charge time has elapsed.
     */
    @Override
    public TickResult tick(SkillCast<Void> cast) {
        int ticks = cast.ticks();
        if (ticks >= MAX_TOLERANT_TICKS) return TickResult.ABORT_RESOURCE;
        return !ElectromasterRules.shouldConsumeBodyIntensifyTick(ticks)
                || DynamicSkillRules.tryPay(cast.data(), getId(), lerpf(20, 15, cast.proficiency()), 0)
                ? TickResult.CONTINUE : TickResult.ABORT_RESOURCE;
    }

    @Override
    public boolean release(SkillCast<Void> cast) {
        ServerPlayer player = cast.player();
        PlayerAbilityData data = cast.data();
        intensify(player, cast.proficiency(), cast.ticks());

        if (!data.isDevMode()) {
            DynamicSkillRules.addExp(player,data, getId(), 0.01f);
            // IntensifyContext queried ctx.getSkillExp after addSkillExp.
            data.setCooldown(getId(), getCooldownTicks(data.getProficiency(getId())));
        }
        AcademySounds.playSound(player, AcademySounds.EM_INTENSIFY_ACTIVATE, 0.5f, 1.0f);
        EffectHelper.intensifyActivation(player);
        return true;
    }

    /** Mob cast: a full 40-tick charge, then the same self buffs and hunger; needs no target. */
    @Override
    public boolean mobCast(MobCastContext context) {
        LivingEntity caster = context.caster();
        intensify(caster, context.proficiency(), Math.max(MIN_TICKS, context.chargeTicks()));
        AcademySounds.playSound(context.level(), caster.getX(), caster.getY(), caster.getZ(),
                AcademySounds.EM_INTENSIFY_ACTIVATE, SoundSource.HOSTILE, 0.5f, 1.0f);
        EffectHelper.intensifyActivation(caster);
        return true;
    }

    @Override public int mobChargeTicks(float proficiency) { return MAX_TICKS; }

    @Override public int mobCooldownTicks(float proficiency) { return getCooldownTicks(proficiency); }

    /** The released buffs, shared by players and mob casters. */
    private static void intensify(LivingEntity caster, float exp, int ticks) {
        int effectiveTicks = ElectromasterRules.bodyIntensifyEffectiveTicks(ticks);

        double probability = ElectromasterRules.bodyIntensifyProbability(effectiveTicks);
        int buffTime = (int) ((1.0f + caster.getRandom().nextFloat()) * effectiveTicks
                * lerpf(1.5f, 2.5f, exp));
        int buffLevel = (int) Math.floor(probability);

        // 1.0.7 calls Random.shuffle(effects) but discards the returned immutable
        // Vector. It then increments i before indexing, so the observable sequence
        // is Jump Boost followed by Regeneration, never the nominal first entry.
        double p = probability;
        int idx = 0;
        while (p > 0 && idx + 1 < BASE_EFFECTS.size()) {
            if (caster.getRandom().nextDouble() < p) {
                idx++;
                MobEffectInstance template = BASE_EFFECTS.get(idx);
                int level = Math.min(buffLevel, template.getAmplifier());
                int duration = buffTime;
                caster.addEffect(new MobEffectInstance(
                        template.getEffect(), duration, level,
                        template.isAmbient(), true, true
                ));
            }
            p -= 1.0;
        }

        // 饥饿 debuff（副作用）
        int hungerTime = (int) (1.25f * effectiveTicks);
        caster.addEffect(new MobEffectInstance(MobEffects.HUNGER, hungerTime, 2));
    }

    @Override
    public int getCooldownTicks(float proficiency) {
        return (int) lerpf(900, 600, proficiency);
    }

    @Override
    public boolean shouldApplyCooldownAfterRelease(SkillCast<Void> cast) {
        return false;
    }
}
