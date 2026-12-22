package com.mohistmc.academy.skill.ability.electromaster;

import com.mohistmc.academy.skill.ChargeSound;
import com.mohistmc.academy.skill.ability.LoadedRaycast;

import com.mohistmc.academy.config.DynamicSkillRules;

import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.SkillCast;
import com.mohistmc.academy.world.AcademySounds;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static com.mohistmc.academy.utils.MathUtils.lerpf;

/** 电磁牵引 —— 将玩家拉向准星对准的金属方块或实体 */
public class MagMovementEffect implements ChargingSkillEffect<MagMovementEffect.Anchor> {

    private static final double ACCEL = 0.08;
    private static final double VELOCITY = 1.0;
    /** 被吸住的点，或者会动的实体。 */
    record Anchor(Vec3 fixedTarget, Entity entityTarget, Vec3 start) {
        /** 目标没了就是 null。 */
        Vec3 resolve() {
            if (entityTarget == null) return fixedTarget;
            return entityTarget.isAlive() && !entityTarget.isRemoved() ? entityTarget.getEyePosition() : null;
        }
    }

    @Override
    public String getId() {
        return "mag_movement";
    }
    @Override public ChargeSound chargeSound() { return ChargeSound.loop(AcademySounds.EM_MOVE_LOOP, 1F); }
    @Override public boolean appliesBaseResourceCost(){return false;}
    @Override public boolean grantsActivationProficiency(){return false;}

    @Override public int getMinChargeTicks() { return 1; }
    @Override public int getMaxChargeTicks() { return 1; }
    @Override public int getSessionTimeoutTicks(PlayerAbilityData data) { return Integer.MAX_VALUE; }
    @Override public TickResult getSessionTimeoutResult() { return TickResult.ABORT_RESOURCE; }

    @Override
    public boolean canStartCharging(ServerPlayer player, PlayerAbilityData data) {
        float exp = data.getProficiency(getId());
        return findTarget(player, 25.0, exp) != null
                && DynamicSkillRules.canPay(data, getId(), 0, lerpf(60, 30, exp));
    }

    @Override
    public boolean start(SkillCast<Anchor> cast) {
        ServerPlayer player = cast.player();
        float exp = cast.proficiency();
        HitResult hit = findTarget(player, 25.0, exp);
        if (hit == null || !DynamicSkillRules.tryPay(cast.data(), getId(), 0, lerpf(60, 30, exp))) return false;
        cast.state(new Anchor(hit.getLocation(),
                hit instanceof EntityHitResult entityHit ? entityHit.getEntity() : null, player.position()));
        cast.holdOverload();
        return true;
    }

    @Override
    public TickResult tick(SkillCast<Anchor> cast) {
        ServerPlayer player = cast.player();
        PlayerAbilityData data = cast.data();
        float cp = lerpf(15, 8, cast.proficiency());
        if (!DynamicSkillRules.canPay(data, getId(), cp, 0)) return TickResult.ABORT_RESOURCE;
        Vec3 target = cast.state().resolve();
        if (target == null || !DynamicSkillRules.tryPay(data, getId(), cp, 0)) return TickResult.RELEASE;

        moveTowards(player, target);
        if (cast.ticks() % 3 == 0) {
            com.mohistmc.academy.world.effect.ArcEffects.tether(player.serverLevel(), com.mohistmc.academy.world.effect.ArcStyle.CONTINUOUS, player, target, 6);
        }

        // MovementContext in 1.0.7 remains held after reaching the anchor and
        // continues paying CP until key-up or exhaustion. Reaching one block
        // from the target is not a synthetic successful release.
        return TickResult.CONTINUE;
    }

    @Override
    public boolean release(SkillCast<Anchor> cast) {
        finish(cast);
        return true;
    }

    @Override public void abort(SkillCast<Anchor> cast, EndReason reason) { finish(cast); }

    private void finish(SkillCast<Anchor> cast) {
        ServerPlayer player = cast.player();
        player.fallDistance = 0;
        if (!cast.data().isDevMode()) {
            double distance = cast.state().start().distanceTo(player.position());
            DynamicSkillRules.addExp(player, cast.data(), getId(), (float) Math.max(0.005, 0.0011 * distance));
        }
        com.mohistmc.academy.advancement.LegacyAdvancementBridge.award(player, "electromaster/mag_movement");
    }

    private void moveTowards(ServerPlayer player, Vec3 targetPos) {
        Vec3 playerPos = player.position();
        Vec3 dir = targetPos.subtract(playerPos);
        double dist = dir.length();

        if (dist < 1.0e-6) {
            // Avoid NaN at the exact anchor. At every non-zero distance the
            // old client normalized to velocity one and naturally oscillated.
            player.setDeltaMovement(Vec3.ZERO);
            player.hurtMarked = true;
            return;
        }

        dir = dir.normalize();
        Vec3 currentMotion = player.getDeltaMovement();

        double newMx = tryAdjust(currentMotion.x, dir.x * VELOCITY);
        double newMy = tryAdjust(currentMotion.y, dir.y * VELOCITY);
        double newMz = tryAdjust(currentMotion.z, dir.z * VELOCITY);

        player.setDeltaMovement(newMx, newMy, newMz);
        player.hurtMarked = true;

    }

    /**
     * 尝试将值向目标调整一步（每次最多移动 ACCEL）
     */
    private double tryAdjust(double from, double to) {
        double d = to - from;
        if (Math.abs(d) < ACCEL) return to;
        return d > 0 ? from + ACCEL : from - ACCEL;
    }

    /**
     * 寻找前方可磁化的目标（方块优先）
     */
    private HitResult findTarget(ServerPlayer player, double range, float proficiency) {
        Vec3 eyePos = player.getEyePosition();
        Vec3 lookVec = player.getLookAngle();

        BlockHitResult blockHit = (BlockHitResult) LoadedRaycast.pick(player, range);
        Vec3 entityEnd = blockHit != null && blockHit.getType() != HitResult.Type.MISS
                ? blockHit.getLocation() : eyePos.add(lookVec.scale(range));
        EntityHitResult entityHit = rayTraceEntities(player, eyePos, entityEnd);

        if (blockHit != null && blockHit.getType() != HitResult.Type.MISS
                && LoadedRaycast.isLoaded(player.serverLevel(), blockHit.getBlockPos())) {
            BlockState state = player.serverLevel().getBlockState(blockHit.getBlockPos());
            if (isMetalBlock(state, proficiency)) {
                // 如果实体更近，优先选择实体
                if (entityHit != null && isMetalEntity(entityHit.getEntity())) {
                    double blockDist = eyePos.distanceTo(blockHit.getLocation());
                    double entityDist = eyePos.distanceTo(entityHit.getLocation());
                    if (entityDist < blockDist) {
                        return entityHit;
                    }
                }
                return blockHit;
            }
        }

        if (entityHit != null && isMetalEntity(entityHit.getEntity())) {
            return entityHit;
        }

        return null;
    }

    private EntityHitResult rayTraceEntities(ServerPlayer player, Vec3 start, Vec3 end) {
        double range = start.distanceTo(end);
        Entity closest = null;
        Vec3 closestHit = null;
        double closestDistance = Double.MAX_VALUE;
        for (Entity entity : player.level().getEntities(player,
                player.getBoundingBox().inflate(range),
                e -> e != player && e.isAlive() && e.isPickable())) {
            var result = entity.getBoundingBox().inflate(0.3).clip(start, end);
            if (result.isPresent()) {
                double distance = start.distanceToSqr(result.get());
                if (distance < closestDistance) {
                    closestDistance = distance;
                    closest = entity;
                    closestHit = result.get();
                }
            }
        }
        return closest == null ? null : new EntityHitResult(closest, closestHit);
    }

    /**
     * 判断方块是否为可用金属（低熟练度时只能吸附强金属方块）
     */
    private boolean isMetalBlock(BlockState state, float proficiency) {
        if (isStrongMetal(state)) return true;
        // 熟练度 >= 0.6 时可以使用弱金属
        if (proficiency >= 0.6f && isWeakMetal(state)) return true;
        return false;
    }

    private boolean isStrongMetal(BlockState state) {
        return ElectromasterMetalTargets.isNormal(state);
    }

    private boolean isWeakMetal(BlockState state) {
        return ElectromasterMetalTargets.isWeak(state);
    }

    private boolean isMetalEntity(Entity entity) {
        return ElectromasterMetalTargets.isMetalEntity(entity);
    }

    @Override public int getCooldownTicks(float proficiency) { return 0; }
}
