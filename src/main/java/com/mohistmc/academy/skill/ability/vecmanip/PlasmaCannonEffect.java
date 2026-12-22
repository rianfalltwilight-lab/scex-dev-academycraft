package com.mohistmc.academy.skill.ability.vecmanip;

import com.mohistmc.academy.skill.ability.LoadedRaycast;

import static com.mohistmc.academy.utils.MathUtils.lerpf;

import com.mohistmc.academy.api.mob.MobCastContext;
import com.mohistmc.academy.api.mob.MobCastable;
import com.mohistmc.academy.config.DynamicSkillRules;
import com.mohistmc.academy.entity.PlasmaOrbEntity;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.MobCast;
import com.mohistmc.academy.skill.cast.SkillCast;
import com.mohistmc.academy.world.AcademyEntities;
import com.mohistmc.academy.world.AcademySounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** 1.0.7 PlasmaCannonContext: a visible fixed overhead body while held, then a 1-block/tick projectile. */
public final class PlasmaCannonEffect implements ChargingSkillEffect<PlasmaOrbEntity>, MobCastable {
    @Override public String getId() { return "plasma_cannon"; }
    @Override public boolean appliesBaseResourceCost() { return false; }
    @Override public boolean grantsActivationProficiency() { return false; }

    @Override public int getMinChargeTicks() { return 60; }
    @Override public int getMaxChargeTicks() { return 60; }
    @Override public int getMinChargeTicks(PlayerAbilityData data) { return chargeTime(data); }
    @Override public int getMaxChargeTicks(PlayerAbilityData data) { return chargeTime(data); }
    @Override public int getSessionTimeoutTicks(PlayerAbilityData data) { return Integer.MAX_VALUE; }

    @Override
    public boolean canStartCharging(ServerPlayer player, PlayerAbilityData data) {
        return DynamicSkillRules.canPay(data, getId(), 0, overloadToKeep(data));
    }

    /** 状态是头顶那团等离子体。 */
    @Override
    public boolean start(SkillCast<PlasmaOrbEntity> cast) {
        ServerPlayer player = cast.player();
        PlasmaOrbEntity orb = overhead(player.serverLevel(), player);
        if (orb == null) return false;
        if (!DynamicSkillRules.tryPay(cast.data(), getId(), 0, overloadToKeep(cast.data()))) {
            orb.discard();
            return false;
        }
        cast.holdOverload();
        cast.state(orb);
        // The legacy FollowEntitySound was attached to the caster, while the
        // visible plasma body was fifteen blocks overhead.
        AcademySounds.playSound(player.serverLevel(), player.getX(), player.getY(), player.getZ(),
                AcademySounds.VM_PLASMA_CANNON, SoundSource.PLAYERS, .5f, 1f);
        return true;
    }

    /** 在施法者头顶放出蓄力中的等离子体；没能生成时返回 null。 */
    private static PlasmaOrbEntity overhead(ServerLevel level, LivingEntity caster) {
        PlasmaOrbEntity orb = AcademyEntities.PLASMA_ORB.get().create(level);
        if (orb == null) return null;
        orb.configureCharging(caster, caster.position().add(0, 15, 0));
        return level.addFreshEntity(orb) ? orb : null;
    }

    private static boolean charging(PlasmaOrbEntity orb) { return orb != null && orb.isAlive() && !orb.isArmed(); }

    @Override
    public TickResult tick(SkillCast<PlasmaOrbEntity> cast) {
        ServerPlayer player = cast.player();
        PlayerAbilityData data = cast.data();
        if (!charging(cast.state())) return TickResult.ABORT_RESOURCE;
        if (cast.ticks() < chargeTime(data)
                && !DynamicSkillRules.tryPay(data, getId(), lerpf(18, 25, cast.proficiency()), 0))
            return TickResult.ABORT_RESOURCE;
        if (cast.ticks() == chargeTime(data)) {
            AcademySounds.playSound(player.serverLevel(), player.getX(), player.getY(), player.getZ(),
                    AcademySounds.VM_PLASMA_CANNON_T, SoundSource.PLAYERS, .5f, 1f);
        }
        return TickResult.CONTINUE;
    }

    @Override public boolean canRelease(SkillCast<PlasmaOrbEntity> cast) { return cast.state().isAlive(); }

    @Override
    public boolean release(SkillCast<PlasmaOrbEntity> cast) {
        ServerPlayer player = cast.player();
        float exp = cast.proficiency();
        Vec3 destination = lookingDestination(player, player.getEyePosition(), player.getLookAngle(), 100);
        if (!cast.state().arm(destination, DynamicSkillRules.damage(getId(), lerpf(80, 150, exp)), lerpf(12, 15, exp)))
            return false;
        DynamicSkillRules.addExp(player, cast.data(), getId(), .008f);
        return true;
    }

    @Override public void abort(SkillCast<PlasmaOrbEntity> cast, EndReason reason) { cast.state().discard(); }

    @Override public int getCooldownTicks(float proficiency) { return (int) lerpf(1000, 600, proficiency); }

    /** Mob path: the player's full charge time, with the body overhead from the first charging tick. */
    @Override public int mobChargeTicks(float proficiency) { return chargeTime(proficiency); }

    @Override
    public boolean mobChargeTick(MobCastContext context, int tick) {
        LivingEntity caster = context.caster();
        ServerLevel level = context.level();
        if (tick == 1) {
            PlasmaOrbEntity orb = overhead(level, caster);
            if (orb == null) return false;
            MobCast.state(caster, orb);
            AcademySounds.playSound(level, caster.getX(), caster.getY(), caster.getZ(),
                    AcademySounds.VM_PLASMA_CANNON, SoundSource.HOSTILE, .5f, 1f);
            return true;
        }
        if (!charging(MobCast.state(caster, PlasmaOrbEntity.class))) return false;
        if (tick == chargeTime(context.proficiency()))
            AcademySounds.playSound(level, caster.getX(), caster.getY(), caster.getZ(),
                    AcademySounds.VM_PLASMA_CANNON_T, SoundSource.HOSTILE, .5f, 1f);
        return true;
    }

    @Override
    public void mobChargeAborted(MobCastContext context) {
        PlasmaOrbEntity orb = MobCast.state(context.caster(), PlasmaOrbEntity.class);
        if (orb != null) orb.discard();
    }

    @Override
    public boolean mobCast(MobCastContext context) {
        LivingEntity caster = context.caster();
        PlasmaOrbEntity orb = MobCast.state(caster, PlasmaOrbEntity.class);
        if (orb == null || !orb.isAlive()) return false;
        float exp = context.proficiency();
        Vec3 destination = lookingDestination(caster, context.eye(), context.look(), 100);
        orb.setMobBreaksBlocks(context.mayDestroyBlocks());
        if (!orb.arm(destination, context.damage(lerpf(80, 150, exp)), lerpf(12, 15, exp))) {
            orb.discard();
            return false;
        }
        return true;
    }

    @Override public int mobCooldownTicks(float proficiency) { return getCooldownTicks(proficiency); }

    private int chargeTime(PlayerAbilityData data) {
        return chargeTime(data.getProficiency(getId()));
    }

    private static int chargeTime(float proficiency) {
        return (int) lerpf(60, 30, proficiency);
    }

    private float overloadToKeep(PlayerAbilityData data) {
        return lerpf(500, 400, data.getProficiency(getId()));
    }

    /** Equivalent to Raytrace.getLookingPos(player, 100, EntitySelectors.living), along the given aim. */
    private static Vec3 lookingDestination(LivingEntity player, Vec3 eye, Vec3 look, double range) {
        ServerLevel level = (ServerLevel) player.level();
        Vec3 end = eye.add(look.scale(range));
        // Same clip as LoadedRaycast.pick(player, range) for a player's own eye and look.
        HitResult blockHit = LoadedRaycast.clip(level, new ClipContext(eye, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double nearest = blockHit.getType() == HitResult.Type.MISS
                ? range : eye.distanceTo(blockHit.getLocation());
        Vec3 destination = blockHit.getType() == HitResult.Type.MISS ? end : blockHit.getLocation();

        for (Entity entity : level.getEntities(player, new AABB(eye, end).inflate(1),
                entity -> (entity instanceof LivingEntity || entity instanceof EnderDragonPart)
                        && entity.isAlive() && entity.isPickable())) {
            var clipped = entity.getBoundingBox().inflate(.3).clip(eye, end);
            if (clipped.isPresent()) {
                double distance = eye.distanceTo(clipped.get());
                if (distance < nearest) {
                    nearest = distance;
                    // Raytrace.getLookingPos used the entity position plus
                    // 60% of its eye height after selecting the intersected
                    // entity; the box intercept itself was not the endpoint.
                    destination = entity.position().add(0, entity.getEyeHeight() * .6, 0);
                }
            }
        }
        return destination;
    }
}
