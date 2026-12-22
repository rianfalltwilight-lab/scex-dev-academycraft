package com.mohistmc.academy.skill.ability.meltdowner;

import static com.mohistmc.academy.utils.MathUtils.lerpf;

import com.mohistmc.academy.skill.SkillInput;
import com.mohistmc.academy.api.mob.MobCastContext;
import com.mohistmc.academy.api.mob.MobCastable;
import com.mohistmc.academy.config.DynamicSkillRules;
import com.mohistmc.academy.entity.MdBallEntity;
import com.mohistmc.academy.skill.AcademyDamageHelper;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.MobCast;
import com.mohistmc.academy.skill.cast.SkillCast;
import com.mohistmc.academy.skill.passive.PassiveDamageHelper;
import com.mohistmc.academy.world.AcademySounds;
import com.mohistmc.academy.world.effect.EffectHelper;
import java.util.Comparator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;

/** 1.0.7 held five-ball missile context with zero-based spawn/attack cadence. */
public final class ElectronMissileEffect implements ChargingSkillEffect<MdBalls>, MobCastable {
    private static final float START_OVERLOAD = 200;
    private static final int MAX_ORBS = 5;

    @Override public String getId() { return "electron_missile"; }
    /** 有意和 1.0.7 不同：这个技能要边走边放，一直按住很别扭。 */
    @Override public SkillInput input() { return SkillInput.TOGGLE; }
    @Override public String chargeHint(boolean full) { return "hud.academy.charge.missiles"; }
    @Override public boolean appliesBaseResourceCost() { return false; }
    @Override public boolean grantsActivationProficiency() { return false; }
    @Override public int getMinChargeTicks() { return 0; }
    @Override public int getMaxChargeTicks() { return 200; }
    @Override public int getMaxChargeTicks(PlayerAbilityData data) {
        return (int) lerpf(80, 200, data.getProficiency(getId()));
    }
    @Override public int getSessionTimeoutTicks(PlayerAbilityData data) {
        // Server state ticks begin at one; the old context's first update was
        // tick zero and terminated only after its zero-based time limit.
        return getMaxChargeTicks(data) + 2;
    }

    @Override
    public boolean canStartCharging(ServerPlayer player, PlayerAbilityData data) {
        return DynamicSkillRules.canPay(data, getId(), 0, START_OVERLOAD);
    }

    /** 状态是还没射出去的球。 */
    @Override
    public boolean start(SkillCast<MdBalls> cast) {
        if (!DynamicSkillRules.tryPay(cast.data(), getId(), 0, START_OVERLOAD)) return false;
        cast.holdOverload();
        cast.state(new MdBalls());
        return true;
    }

    private void attackNearest(ServerPlayer player, PlayerAbilityData data, MdBalls orbs, float exp) {
        float cp = lerpf(60, 25, exp);
        float overload = lerpf(9, 4, exp);
        if (!DynamicSkillRules.canPay(data, getId(), cp, overload)) return;
        float range = lerpf(5, 13, exp);
        LivingEntity target = player.serverLevel().getEntitiesOfClass(LivingEntity.class,
                        player.getBoundingBox().inflate(range),
                        entity -> entity != player && entity.isAlive()
                                && entity.distanceToSqr(player) <= range * range)
                .stream().min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
        if (target == null || !DynamicSkillRules.tryPay(data, getId(), cp, overload)) return;

        MdBallEntity ball = orbs.takeRandom(player);
        var from = MdBalls.muzzle(ball, player);
        int frames = target.invulnerableTime;
        target.invulnerableTime = -1;
        PassiveDamageHelper.meltdownerAttack(player, data, target, getId(), lerpf(10, 18, exp));
        // A rejected hit must not leave the target open to everyone else's hits.
        if (target.invulnerableTime == -1) target.invulnerableTime = frames;
        EffectHelper.mdRaySmall(player.serverLevel(), from, target.getEyePosition());
        player.serverLevel().playSound(null, from.x, from.y, from.z,
                AcademySounds.MD_RAY_SMALL, SoundSource.PLAYERS, .5F, 1.0F);
        ball.discard();
        if (!data.isDevMode()) DynamicSkillRules.addExp(player, data, getId(), .001F);
    }

    @Override
    public TickResult tick(SkillCast<MdBalls> cast) {
        ServerPlayer player = cast.player();
        PlayerAbilityData data = cast.data();
        float exp = cast.proficiency();
        if (!DynamicSkillRules.tryPay(data, getId(), lerpf(12, 5, exp), 0)) return TickResult.ABORT_RESOURCE;

        // EMContextC received MSG_EFFECT_UPDATE on every successful upkeep
        // tick, including the final over-limit tick which terminated it.
        burst(player.serverLevel(), player);
        int legacyTick = cast.ticks() - 1;
        if (legacyTick <= getMaxChargeTicks(data) && advance(cast.state(), player, legacyTick))
            attackNearest(player, data, cast.state(), exp);
        return TickResult.CONTINUE;
    }

    private static void burst(ServerLevel level, LivingEntity caster) {
        EffectHelper.meltdownBurst(level, caster.getX(), caster.getY() + .4, caster.getZ(),
                1 + caster.getRandom().nextInt(3), .7);
    }

    /** Zero-based cadence: an orb every 10 ticks (max 5), a shot every 8. Returns whether to shoot now. */
    private static boolean advance(MdBalls orbs, LivingEntity caster, int legacyTick) {
        if (legacyTick % 10 == 0 && orbs.size() < MAX_ORBS) orbs.spawn(caster, true);
        return legacyTick != 0 && legacyTick % 8 == 0 && !orbs.isEmpty();
    }

    @Override public boolean release(SkillCast<MdBalls> cast) {
        cast.state().discard();
        return true;
    }

    @Override public void abort(SkillCast<MdBalls> cast, EndReason reason) {
        cast.state().discard();
        if (!cast.data().isDevMode()) cast.data().setCooldown(getId(), getCooldownTicks(cast.proficiency()));
    }

    /** Mob cast: the player's whole held context (80..200 ticks); the charge ticks are the volley. */
    @Override public int mobChargeTicks(float proficiency) { return (int) lerpf(80, 200, proficiency); }

    @Override public int mobCooldownTicks(float proficiency) { return getCooldownTicks(proficiency); }

    /** Same cadence as the player's held context. */
    @Override
    public boolean mobChargeTick(MobCastContext context, int ticks) {
        LivingEntity caster = context.caster();
        if (ticks == 1) MobCast.state(caster, new MdBalls());
        MdBalls orbs = MobCast.state(caster, MdBalls.class);
        burst(context.level(), caster);
        if (advance(orbs, caster, ticks - 1)) mobAttack(context, orbs);
        return true;
    }

    /** Aims at the mob's target when it is in range, else the nearest living entity it may hurt. */
    private void mobAttack(MobCastContext context, MdBalls orbs) {
        LivingEntity caster = context.caster();
        ServerLevel level = context.level();
        float exp = context.proficiency();
        float range = lerpf(5, 13, exp);
        LivingEntity target = context.target();
        if (target == null || target.distanceToSqr(caster) > range * range) {
            target = level.getEntitiesOfClass(LivingEntity.class, caster.getBoundingBox().inflate(range),
                            entity -> entity != caster && entity.isAlive()
                                    && entity.distanceToSqr(caster) <= range * range
                                    && AcademyDamageHelper.allowsTarget(caster, entity))
                    .stream().min(Comparator.comparingDouble(caster::distanceToSqr)).orElse(null);
        }
        if (target == null) return;
        MdBallEntity ball = orbs.takeRandom(caster);
        var from = MdBalls.muzzle(ball, caster);
        if (AcademyDamageHelper.allowsTarget(caster, target)) {
            int frames = target.invulnerableTime;
            target.invulnerableTime = -1;
            AcademyDamageHelper.hurt(caster, target, com.mohistmc.academy.skill.SkillDamageSource.attack(caster),
                    DynamicSkillRules.damage(getId(), lerpf(10, 18, exp)));
            if (target.invulnerableTime == -1) target.invulnerableTime = frames;
        }
        EffectHelper.mdRaySmall(level, from, target.getEyePosition());
        level.playSound(null, from.x, from.y, from.z, AcademySounds.MD_RAY_SMALL, SoundSource.HOSTILE, .5F, 1.0F);
        ball.discard();
    }

    /** End of the volley: leftover orbs vanish, as on a player's release. */
    @Override
    public boolean mobCast(MobCastContext context) {
        mobChargeAborted(context);
        return true;
    }

    @Override
    public void mobChargeAborted(MobCastContext context) {
        MdBalls orbs = MobCast.state(context.caster(), MdBalls.class);
        if (orbs != null) orbs.discard();
    }

    @Override public int getCooldownTicks(float exp) {
        // Source calls clampi(700, 400, exp.toInt); LambdaLib's
        // clamp(min,max,value) therefore returns the lower bound, 700.
        return 700;
    }
}
