package com.mohistmc.academy.skill.ability.meltdowner;

import com.mohistmc.academy.skill.ability.LoadedRaycast;

import static com.mohistmc.academy.utils.MathUtils.lerpf;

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
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Final 1.12.2 seven-orb scatter context, including mastery auto-aim and over-hold behavior. */
public final class ScatterBombEffect implements ChargingSkillEffect<MdBalls>, MobCastable {
    private static final int ACTIVE_TICKS = 80;
    private static final int OVERHOLD_TICKS = 200;
    private static final double RAY_RANGE = 15;

    @Override public String getId() { return "scatter_bomb"; }
    @Override public boolean appliesBaseResourceCost() { return false; }
    @Override public boolean grantsActivationProficiency() { return false; }
    @Override public int getMinChargeTicks() { return 1; }
    @Override public int getMaxChargeTicks() { return ACTIVE_TICKS; }
    @Override public int getSessionTimeoutTicks(PlayerAbilityData data) { return OVERHOLD_TICKS; }

    private float startOverload(PlayerAbilityData data) {
        return lerpf(80, 60, data.getProficiency(getId()));
    }

    @Override
    public boolean canStartCharging(ServerPlayer player, PlayerAbilityData data) {
        return DynamicSkillRules.canPay(data, getId(), 0, startOverload(data));
    }

    /** 状态是已经放出来的球。 */
    @Override
    public boolean start(SkillCast<MdBalls> cast) {
        if (!DynamicSkillRules.tryPay(cast.data(), getId(), 0, startOverload(cast.data()))) return false;
        cast.holdOverload();
        cast.state(new MdBalls());
        return true;
    }

    @Override
    public TickResult tick(SkillCast<MdBalls> cast) {
        ServerPlayer player = cast.player();
        int ticks = cast.ticks();
        // The final 1.12.2 context stops consuming and spawning after tick 80, but it
        // remains armed until key-up. At tick 200 it hurts the caster, then
        // terminates and fires every ball accumulated so far.
        if (ticks <= ACTIVE_TICKS) {
            // SBContext spawned before attempting this tick's CP debit, so a
            // failed cadence tick still contributed and fired its new ball.
            grow(cast.state(), player, ticks);
            // Context termination in final 1.12.2 still ran s_onEnd and fired all
            // already-created balls when the just-attempted upkeep payment failed.
            if (!DynamicSkillRules.tryPay(cast.data(), getId(), lerpf(3, 6, cast.proficiency()), 0))
                return TickResult.RELEASE;
        }
        if (ticks == OVERHOLD_TICKS) {
            AcademyDamageHelper.hurtSelf(player, player, com.mohistmc.academy.skill.SkillDamageSource.attack(player), 6.0F);
        }
        return TickResult.CONTINUE;
    }

    /**
     * bind() already applies EntityMdBall's final-1.12.2 random orbit. Overwriting it with the
     * caster's feet made an immediate key-up ray collide with the floor before it could reach an
     * auto-target.
     */
    private static void grow(MdBalls balls, LivingEntity caster, int ticks) {
        if (ticks >= 20 && ticks % 10 == 0) balls.spawn(caster, false);
    }

    @Override
    public boolean release(SkillCast<MdBalls> cast) {
        fire(cast.player(), cast.data(), cast.state());
        return true;
    }

    /**
     * Every final 1.12.2 context termination path invokes s_onEnd, including key-abort/interference,
     * and therefore fires already-created balls. Leaving the world is different: old orb positions
     * must never be reinterpreted in a new dimension.
     */
    @Override
    public void abort(SkillCast<MdBalls> cast, EndReason reason) {
        if (reason.lifecycle() || !cast.player().isAlive()) cast.state().discard();
        else fire(cast.player(), cast.data(), cast.state());
    }

    private void fire(ServerPlayer player, PlayerAbilityData data, MdBalls balls) {
        float exp = data.getProficiency(getId());
        float damage = lerpf(5, 9, exp);
        int fired = 0;
        int autoCount = exp > .5F ? (int) (balls.size() * exp) : 0;
        List<Mob> autoTargets = exp > .5F
                ? player.serverLevel().getEntitiesOfClass(Mob.class,
                        player.getBoundingBox().inflate(5), Mob::isAlive)
                : List.of();

        for (MdBallEntity ball : balls.all()) {
            Vec3 destination = legacyRandomDestination(player);
            if (autoCount > 0 && !autoTargets.isEmpty()) {
                Mob target = autoTargets.get(player.getRandom().nextInt(autoTargets.size()));
                destination = target.position().add(0, target.getEyeHeight(), 0);
                autoCount--;
            }
            Vec3 from = MdBalls.muzzle(ball, player);
            Entity target = nearestVisibleTarget(player, from, destination);
            if (target != null) {
                int frames = target.invulnerableTime;
                target.invulnerableTime = -1;
                PassiveDamageHelper.meltdownerAttack(player, data, target, getId(), damage);
                // A rejected hit must not leave the target open to everyone else's hits.
                if (target.invulnerableTime == -1) target.invulnerableTime = frames;
            }
            EffectHelper.mdRaySmall(player.serverLevel(), from, destination);
            player.serverLevel().playSound(null, from.x, from.y, from.z,
                    AcademySounds.MD_RAY_SMALL, SoundSource.PLAYERS, .5F, 1.0F);
            ball.discard();
            fired++;
        }
        if (!data.isDevMode()) DynamicSkillRules.addExp(player, data, getId(), .001F * fired);
    }

    /**
     * ScatterBomb.newDest in final 1.12.2 starts at the ordinary 15-block look
     * endpoint and then adds another 15-block vector rotated by up to 12.5
     * degrees on each axis.  It is deliberately not a simple 15-block ray.
     */
    static Vec3 legacyRandomDestination(ServerPlayer player) {
        return legacyRandomDestination(player, player.getLookAngle());
    }

    static Vec3 legacyRandomDestination(LivingEntity player, Vec3 aim) {
        Vec3 look = aim.normalize();
        Vec3 begin = player.getEyePosition().add(look.scale(RAY_RANGE));
        float pitch = (float) Math.toRadians((player.getRandom().nextFloat() - .5F) * 25F);
        float yaw = (float) Math.toRadians((player.getRandom().nextFloat() - .5F) * 25F);
        return begin.add(look.xRot(pitch).yRot(yaw).scale(RAY_RANGE));
    }

    static Entity nearestVisibleTarget(LivingEntity player, Vec3 from, Vec3 destination) {
        ServerLevel level = (ServerLevel) player.level();
        BlockHitResult wall = LoadedRaycast.clip(level, new ClipContext(from, destination,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double maxDistance = wall.getType() == HitResult.Type.BLOCK
                ? from.distanceToSqr(wall.getLocation()) : from.distanceToSqr(destination);
        Entity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity candidate : level.getEntities(player,
                new AABB(from, destination).inflate(1),
                entity -> entity != player && !(entity instanceof MdBallEntity)
                        && entity.isAlive() && entity.isPickable())) {
            var hit = candidate.getBoundingBox().inflate(.3).clip(from, destination);
            if (hit.isEmpty()) continue;
            double distance = from.distanceToSqr(hit.get());
            if (distance < bestDistance && distance <= maxDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    @Override public int getCooldownTicks(float proficiency) { return 0; }

    /** Mob cast: the player's full 80-tick spawn window (seven balls), released at its end. */
    @Override public int mobChargeTicks(float proficiency) { return ACTIVE_TICKS; }

    /** The skill has no cooldown of its own; the mob floor ({@code mobs.minCooldownTicks}) applies. */
    @Override public int mobCooldownTicks(float proficiency) { return getCooldownTicks(proficiency); }

    @Override
    public boolean mobChargeTick(MobCastContext context, int ticks) {
        LivingEntity caster = context.caster();
        if (ticks == 1) MobCast.state(caster, new MdBalls());
        grow(MobCast.state(caster, MdBalls.class), caster, ticks);
        return true;
    }

    @Override
    public void mobChargeAborted(MobCastContext context) {
        MdBalls balls = MobCast.state(context.caster(), MdBalls.class);
        if (balls != null) balls.discard();
    }

    /**
     * Fires every ball.  With a living target each ray aims at it (the mastery auto-aim, applied to the
     * mob's chosen target at any proficiency); without one the rays scatter around the look like a
     * player's.  Damage goes through AcademyDamageHelper, so allies and same-type mobs are spared.
     */
    @Override
    public boolean mobCast(MobCastContext context) {
        MdBalls balls = MobCast.state(context.caster(), MdBalls.class);
        if (balls == null || balls.isEmpty()) return false;
        LivingEntity caster = context.caster();
        ServerLevel level = context.level();
        LivingEntity aimed = context.target();
        float damage = DynamicSkillRules.damage(getId(), lerpf(5, 9, context.proficiency()));
        for (MdBallEntity ball : balls.all()) {
            Vec3 from = MdBalls.muzzle(ball, caster);
            Vec3 destination = aimed != null ? aimed.position().add(0, aimed.getEyeHeight(), 0)
                    : legacyRandomDestination(caster, context.look());
            Entity target = nearestVisibleTarget(caster, from, destination);
            if (target != null && AcademyDamageHelper.allowsTarget(caster, target)) {
                int frames = target.invulnerableTime;
                target.invulnerableTime = -1;
                AcademyDamageHelper.hurt(caster, target, com.mohistmc.academy.skill.SkillDamageSource.attack(caster), damage);
                if (target.invulnerableTime == -1) target.invulnerableTime = frames;
            }
            EffectHelper.mdRaySmall(level, from, destination);
            level.playSound(null, from.x, from.y, from.z, AcademySounds.MD_RAY_SMALL, SoundSource.HOSTILE, .5F, 1.0F);
            ball.discard();
        }
        return true;
    }
}
