package com.mohistmc.academy.skill.ability.meltdowner;

import com.mohistmc.academy.skill.ability.LoadedRaycast;

import com.mohistmc.academy.config.DynamicSkillRules;
import com.mohistmc.academy.skill.AcademyDamageHelper;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.ability.teleporter.TeleportDestinations;
import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.LiveSkill;
import com.mohistmc.academy.skill.cast.LiveSkills;
import com.mohistmc.academy.skill.passive.PassiveDamageHelper;
import com.mohistmc.academy.world.effect.EffectHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Server-authoritative reproduction of the legacy client-driven Jet Engine phase. */
public final class JetEngineRuntime {
    static final int TRAVEL_DIVISOR = 8;
    static final int LIFETIME_TICKS = 16;

    /** How far below a mob's destination there must be ground (no flinging into the void). */
    private static final double MOB_GROUND_REACH = 4;

    private JetEngineRuntime() {}

    /** 玩家松键之后的飞行。 */
    private static final class Flight implements LiveSkill<ServerPlayer> {
        private final Vec3 start;
        private final Vec3 target;
        private final float damage;
        private final float priorWalkSpeed;
        private int tick;

        private Flight(ServerPlayer player, Vec3 target, float damage, float priorWalkSpeed) {
            this.start = player.position();
            this.target = target;
            this.damage = damage;
            this.priorWalkSpeed = priorWalkSpeed;
        }

        @Override
        public boolean tick(ServerPlayer player) {
            if (player.isPassenger()) player.stopRiding();

            tick++;
            Vec3 velocity = target.subtract(start).scale(1d / TRAVEL_DIVISOR);
            // VecUtils.lerp was intentionally not clamped. The legacy context
            // continued through its terminating tick and ended at factor 16/8.
            Vec3 wanted = start.add(velocity.scale(tick));
            Vec3 before = player.position();
            if (!canTravel(player, wanted, wanted.subtract(before))) {
                player.setDeltaMovement(Vec3.ZERO);
                return false;
            }

            player.teleportTo(wanted.x, wanted.y, wanted.z);
            player.setDeltaMovement(velocity);
            player.fallDistance = 0;

            LivingEntity hit = firstLiving(player, before, wanted);
            if (hit != null) {
                PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
                PassiveDamageHelper.meltdownerAttack(player, data, hit, "jet_engine", damage);
            }

            // Damage hooks can synchronously terminate or replace this context (death/dimension change).
            // Never emit its remaining effects after a lifecycle callback removed it.
            if (!LiveSkills.contains(player, this)) return true;

            EffectHelper.jetMesh(player.serverLevel(), before, wanted);
            EffectHelper.meltdownBurst(player.serverLevel(), player.getX(), player.getY() + .8,
                    player.getZ(), 11, .3);
            return tick < LIFETIME_TICKS;
        }

        @Override
        public void end(ServerPlayer player, EndReason reason) {
            player.getAbilities().setWalkingSpeed(priorWalkSpeed);
            player.onUpdateAbilities();
            if (reason != EndReason.FINISHED && reason != EndReason.REPLACED) player.setDeltaMovement(Vec3.ZERO);
        }
    }

    static void start(ServerPlayer player, Vec3 target, float damage) {
        Flight previous = LiveSkills.get(player, Flight.class);
        LiveSkills.start(player, new Flight(player, target, damage,
                previous == null ? player.getAbilities().getWalkingSpeed() : previous.priorWalkSpeed));
        if (player.isPassenger()) player.stopRiding();
        player.getAbilities().setWalkingSpeed(.07f);
        player.onUpdateAbilities();
    }

    /** 怪物的突进，最多 {@link #TRAVEL_DIVISOR} tick。 */
    private static final class MobFlight implements LiveSkill<LivingEntity> {
        private final Vec3 start;
        private final Vec3 target;
        private final float damage;
        private int tick;

        private MobFlight(LivingEntity caster, Vec3 target, float damage) {
            this.start = caster.position();
            this.target = target;
            this.damage = damage;
        }

        @Override
        public boolean tick(LivingEntity caster) {
            if (!caster.isAlive() || !(caster.level() instanceof ServerLevel level)) return false;
            if (caster.isPassenger()) caster.stopRiding();
            tick++;
            // Mobs stop at the destination (factor 8/8) instead of the player's 16/8 overshoot.
            Vec3 wanted = start.add(target.subtract(start).scale((double) tick / TRAVEL_DIVISOR));
            Vec3 before = caster.position();
            Vec3 movement = wanted.subtract(before);
            AABB beforeBox = caster.getBoundingBox();
            caster.setDeltaMovement(Vec3.ZERO);
            if (!canTravel(caster, wanted, movement)) return false;
            caster.teleportTo(wanted.x, wanted.y, wanted.z);
            caster.fallDistance = 0;
            LivingEntity hit = rammed(caster, beforeBox, movement);
            if (hit != null) {
                AcademyDamageHelper.hurt(caster, hit, com.mohistmc.academy.skill.SkillDamageSource.attack(caster),
                        DynamicSkillRules.damage("jet_engine", damage));
            }
            if (!LiveSkills.contains(caster, this)) return true;
            EffectHelper.jetMesh(level, before, wanted);
            EffectHelper.meltdownBurst(level, caster.getX(), caster.getY() + .8, caster.getZ(), 11, .3);
            return tick < TRAVEL_DIVISOR;
        }
    }

    static void startMob(LivingEntity caster, Vec3 target, float damage) {
        if (caster.isPassenger()) caster.stopRiding();
        LiveSkills.start(caster, new MobFlight(caster, target, damage));
    }

    /**
     * The destination itself if a mob may stand there, else the nearest safe point pulled back toward
     * the caster along the path; null when there is none (or it would not move at all).
     */
    static @Nullable Vec3 safeMobDestination(LivingEntity caster, ServerLevel level, Vec3 destination) {
        Vec3 start = caster.position();
        Vec3 back = start.subtract(destination);
        double length = back.length();
        if (!Double.isFinite(length) || length < 1) return null;
        Vec3 step = back.scale(.5 / length);
        Vec3 feet = destination;
        for (double moved = 0; moved <= length - 1; moved += .5, feet = feet.add(step)) {
            if (!withinBounds(caster, level, feet)) continue;
            AABB box = caster.getBoundingBox().move(feet.subtract(start));
            if (!LoadedRaycast.isAreaLoaded(level, box.inflate(1).expandTowards(0, -MOB_GROUND_REACH, 0))
                    || !level.noCollision(caster, box)) continue;
            if (level.noCollision(caster, box.expandTowards(0, -MOB_GROUND_REACH, 0))) continue;
            return feet;
        }
        return null;
    }

    /** A mob hits the first living entity its body sweeps through (its feet line would pass under most). */
    private static @Nullable LivingEntity rammed(LivingEntity caster, AABB box, Vec3 movement) {
        Vec3 from = box.getCenter();
        LivingEntity nearest = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity candidate : caster.level().getEntitiesOfClass(LivingEntity.class,
                box.expandTowards(movement), candidate -> candidate != caster && candidate.isAlive())) {
            double distance = from.distanceToSqr(candidate.getBoundingBox().getCenter());
            if (distance < best) {
                best = distance;
                nearest = candidate;
            }
        }
        return nearest;
    }

    /** Like TeleportDestinations.isWithinBounds, for any entity's box at the given feet position. */
    private static boolean withinBounds(LivingEntity entity, ServerLevel level, Vec3 feet) {
        if (!Double.isFinite(feet.x) || !Double.isFinite(feet.y) || !Double.isFinite(feet.z)) return false;
        AABB box = entity.getBoundingBox().move(feet.subtract(entity.position()));
        var border = level.getWorldBorder();
        return box.minY >= level.getMinBuildHeight() && box.maxY <= level.getMaxBuildHeight()
                && box.minX >= border.getMinX() && box.maxX <= border.getMaxX()
                && box.minZ >= border.getMinZ() && box.maxZ <= border.getMaxZ();
    }

    private static boolean canTravel(LivingEntity player, Vec3 wanted, Vec3 movement) {
        var level = (ServerLevel) player.level();
        if (!(player instanceof ServerPlayer serverPlayer
                ? TeleportDestinations.isWithinBounds(serverPlayer, level, wanted)
                : withinBounds(player, level, wanted))) return false;
        AABB box = player.getBoundingBox();
        AABB swept = box.expandTowards(movement);
        // Also require neighboring chunks consulted for protruding block shapes. Refuse an
        // unexpected long jump instead of letting a changed player position trigger an unbounded scan.
        if (swept.getXsize() > 32 || swept.getZsize() > 32
                || !LoadedRaycast.isAreaLoaded(level, swept.inflate(1))) return false;
        Vec3 center = box.getCenter();
        Vec3 end = center.add(movement);
        // Sweep the player's full box along the straight teleport segment against each voxel box.
        // The tiny inset allows contact with a floor without treating it as penetration.
        for (var shape : level.getBlockCollisions(player, swept)) {
            for (AABB solid : shape.toAabbs()) {
                AABB obstacle = solid.inflate(box.getXsize() / 2 - 1.0E-7,
                        box.getYsize() / 2 - 1.0E-7, box.getZsize() / 2 - 1.0E-7);
                if (obstacle.contains(center) || obstacle.clip(center, end).isPresent()) return false;
            }
        }
        return level.noCollision(player, box.move(movement));
    }

    private static LivingEntity firstLiving(LivingEntity player, Vec3 from, Vec3 to) {
        HitResult block = LoadedRaycast.clip(player.level(), new ClipContext(from, to,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double best = block.getType() == HitResult.Type.MISS
                ? from.distanceToSqr(to) : from.distanceToSqr(block.getLocation());
        LivingEntity nearest = null;
        for (LivingEntity candidate : player.level().getEntitiesOfClass(LivingEntity.class,
                new AABB(from, to).inflate(1), candidate -> candidate != player && candidate.isAlive())) {
            var intercept = candidate.getBoundingBox().inflate(.3).clip(from, to);
            if (intercept.isEmpty()) continue;
            double distance = from.distanceToSqr(intercept.get());
            if (distance <= best) {
                best = distance;
                nearest = candidate;
            }
        }
        return nearest;
    }
}
