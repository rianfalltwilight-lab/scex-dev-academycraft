package com.mohistmc.academy.skill.ability.meltdowner;

import static com.mohistmc.academy.utils.MathUtils.lerpf;

import com.mohistmc.academy.skill.ChargeSound;
import com.mohistmc.academy.config.DynamicSkillRules;
import com.mohistmc.academy.entity.PresentationEntity;
import com.mohistmc.academy.entity.ShieldEffectEntity;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.LiveSkills;
import com.mohistmc.academy.skill.cast.SkillCast;
import com.mohistmc.academy.skill.cast.SkillCasting;
import com.mohistmc.academy.skill.passive.PassiveDamageHelper;
import com.mohistmc.academy.world.AcademyEntities;
import com.mohistmc.academy.world.AcademySounds;
import com.mohistmc.academy.world.effect.EffectHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import com.mohistmc.academy.skill.AcceptedAbilityDamage;

/** Server-authoritative final 1.12.2 shield surface; the entity is visual-only. */
public final class LightShieldEffect implements ChargingSkillEffect<LightShieldEffect.State> {
    private static final int ACTION_INTERVAL = 18;

    static final class State {
        final float exp;
        final ShieldEffectEntity visual;
        int ticks;
        int lastAbsorb = -1000;

        State(float exp, ShieldEffectEntity visual) {
            this.exp = exp;
            this.visual = visual;
        }
    }

    @Override public String getId() { return "light_shield"; }
    @Override public String chargeHint(boolean full) { return "hud.academy.charge.shield"; }
    @Override public ChargeSound chargeSound() { return ChargeSound.loop(AcademySounds.MD_SHIELD_LOOP, 1F); }
    @Override public boolean appliesBaseResourceCost() { return false; }
    @Override public boolean grantsActivationProficiency() { return false; }
    @Override public int getMinChargeTicks() { return 0; }
    @Override public int getMaxChargeTicks() { return 180; }
    @Override public int getMaxChargeTicks(PlayerAbilityData data) {
        return (int) lerpf(120, 180, data.getProficiency(getId()));
    }
    @Override public int getSessionTimeoutTicks(PlayerAbilityData data) {
        return getMaxChargeTicks(data) + 1;
    }
    @Override public TickResult getSessionTimeoutResult() { return TickResult.ABORT_RESOURCE; }

    private float startOverload(PlayerAbilityData data) {
        return lerpf(110, 60, data.getProficiency(getId()));
    }

    @Override
    public boolean canStartCharging(ServerPlayer player, PlayerAbilityData data) {
        return DynamicSkillRules.canPay(data, getId(), 0, startOverload(data));
    }

    @Override
    public boolean start(SkillCast<State> cast) {
        ServerPlayer player = cast.player();
        if (!DynamicSkillRules.tryPay(cast.data(), getId(), 0, startOverload(cast.data()))) return false;
        cast.holdOverload();
        ShieldEffectEntity visual = new ShieldEffectEntity(
                AcademyEntities.SHIELD_EFFECT.get(), player.serverLevel()).bind(player.getUUID());
        player.serverLevel().addFreshEntity(visual);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                AcademySounds.MD_SHIELD_STARTUP, SoundSource.PLAYERS, .5F, 1F);
        cast.state(new State(cast.proficiency(), visual));
        return true;
    }

    @Override
    public TickResult tick(SkillCast<State> cast) {
        ServerPlayer player = cast.player();
        PlayerAbilityData data = cast.data();
        State state = cast.state();
        state.ticks = cast.ticks();
        float cp = lerpf(9, 4, state.exp);
        boolean maintained = pay(data, cp, 0);
        if (player.getRandom().nextFloat() < .3F) {
            var position = player.getEyePosition().add(player.getLookAngle()).add(
                    player.getRandom().nextDouble() - .5,
                    player.getRandom().nextDouble() - .5,
                    player.getRandom().nextDouble() - .5);
            var velocity = new net.minecraft.world.phys.Vec3(
                    (player.getRandom().nextDouble() * 2 - 1) * .02,
                    player.getRandom().nextDouble() * .06 - .01,
                    (player.getRandom().nextDouble() * 2 - 1) * .02);
            EffectHelper.meltdownMovingParticle(player.serverLevel(), position, velocity);
        }
        DynamicSkillRules.addExp(player, data, getId(), 1e-6F);

        // 护盾自己的特效一直贴在正前方。1.12.2 里它只存在于客户端，这里要排除，否则每 tick 都当成碰到目标收一次钱。
        for (Entity entity : player.serverLevel().getEntities(player,
                player.getBoundingBox().inflate(3), candidate -> candidate != player
                        && !(candidate instanceof PresentationEntity) && candidate.distanceToSqr(player) <= 9 && frontal(player, candidate))) {
            if (entity.invulnerableTime > 0) continue;
            float touchCp = lerpf(50, 30, state.exp);
            float touchOverload = lerpf(5, 3, state.exp);
            if (!DynamicSkillRules.canPay(data, getId(), touchCp, touchOverload)) continue;
            // 和纸钻一样，只有真正打中才收费、涨熟练度。插在地上的箭这类打不动的东西没有无敌帧，
            // 否则站在它前面每 tick 都会收一次。
            boolean hit = PassiveDamageHelper.meltdownerAttack(player, data, entity, getId(), lerpf(2, 6, state.exp));
            // 伤害被反弹回来打死了自己，这次施法已经收尾。
            if (!LiveSkills.contains(player, cast)) return TickResult.CONTINUE;
            if (hit && pay(data, touchCp, touchOverload)) DynamicSkillRules.addExp(player, data, getId(), .001F);
        }
        return maintained ? TickResult.CONTINUE : TickResult.ABORT_RESOURCE;
    }

    @Override
    public boolean release(SkillCast<State> cast) {
        finishAndCooldown(cast);
        return true;
    }

    @Override public void abort(SkillCast<State> cast, EndReason reason) { finishAndCooldown(cast); }

    private static void finishAndCooldown(SkillCast<State> cast) {
        cast.state().visual.discard();
        cast.player().addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 1));
        if (!cast.data().isDevMode()) {
            cast.data().setCooldown("light_shield", (int) lerpf(2 * cast.ticks(), cast.ticks(), cast.state().exp));
        }
    }

    @Override public int getCooldownTicks(float proficiency) { return 0; }

    private static boolean pay(PlayerAbilityData data, float cp, float overload) {
        return DynamicSkillRules.tryPay(data, "light_shield", cp, overload);
    }

    private static boolean frontal(ServerPlayer player, Entity entity) {
        double dx = entity.getX() - player.getX();
        double dz = entity.getZ() - player.getZ();
        double yaw = -Math.toDegrees(Math.atan2(dx, dz));
        return Math.abs(yaw - player.getYRot()) % 360 < 60;
    }

    static boolean shouldAbsorb(ServerPlayer player, DamageSource source) {
        Entity direct = source.getDirectEntity();
        // The final Java LightShield explicitly accepts a null immediate source,
        // which is the 1.12.2 fix that makes falling/environmental damage absorbable.
        return direct == null || frontal(player, direct);
    }

    /** Accept only hits which passed public vetoes, shield and hurt cooldown. */
    public static void damage(AcceptedAbilityDamage event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        State state = SkillCasting.state(player, State.class);
        if (state == null || event.getAmount() <= 0
                || state.ticks - state.lastAbsorb <= ACTION_INTERVAL) return;

        PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
        if (shouldAbsorb(player, event.getSource())) {
            state.lastAbsorb = state.ticks;
            // Final 1.12.2 handleAttacked passed these in the opposite order
            // from touch damage: 3..5 CP and 30..50 overload.
            if (pay(data, lerpf(5, 3, state.exp), lerpf(50, 30, state.exp))) {
                // 1.0.7 absorbed a flat amount; the profile may add a fraction of the hit (modern 30%).
                float absorbed = DynamicSkillRules.damage("light_shield", lerpf(15, 50, state.exp))
                        + com.mohistmc.academy.data.ProgressionData.lightShieldAbsorbFraction() * event.getAmount();
                float left = Math.max(0, event.getAmount() - absorbed);
                event.setAmount(left);
                if (left == 0) event.setCanceled(true);
            }
        }
        DynamicSkillRules.addExp(player, data, "light_shield", .001F);
    }
}
