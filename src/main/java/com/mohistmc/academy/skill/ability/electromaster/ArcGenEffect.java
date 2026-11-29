package com.mohistmc.academy.skill.ability.electromaster;

import com.mohistmc.academy.skill.ability.LoadedRaycast;
import com.mohistmc.academy.api.mob.MobCastContext;
import com.mohistmc.academy.api.mob.MobCastable;
import com.mohistmc.academy.skill.AcademyDamageHelper;

import com.mohistmc.academy.config.DynamicSkillRules;

import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.SkillEffect;
import com.mohistmc.academy.world.AcademyEntities;
import com.mohistmc.academy.world.AcademySounds;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.config.DynamicSkillRules;

import static com.mohistmc.academy.utils.MathUtils.lerpf;

/** 电弧激发 —— 向前方发射电弧，命中实体造成伤害，命中水面有概率电出熟鱼，命中方块有概率点火 */
@EventBusSubscriber(modid = AcademyCraft.MODID)
public class ArcGenEffect implements SkillEffect, MobCastable {
    private static final Map<UUID, Long> LAST_CAST = new ConcurrentHashMap<>();

    @SubscribeEvent public static void logout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_CAST.remove(event.getEntity().getUUID());
    }
    @SubscribeEvent public static void dimension(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent event) {
        LAST_CAST.remove(event.getEntity().getUUID());
    }

    @Override public boolean appliesBaseResourceCost() { return false; }
    @Override public boolean grantsActivationProficiency() { return false; }

    @Override
    public String getId() {
        return "arc_gen";
    }

    @Override
    public boolean canActivate(ServerPlayer player, PlayerAbilityData data) {
        float exp = data.getProficiency(getId());
        return DynamicSkillRules.canPay(data, getId(), lerpf(30, 70, exp), lerpf(18, 11, exp));
    }

    @Override
    public void execute(ServerPlayer player, PlayerAbilityData data) {
        long now = player.serverLevel().getGameTime();
        Long previous = LAST_CAST.get(player.getUUID());
        if (previous != null && now - previous < 2) return;
        LAST_CAST.put(player.getUUID(), now);
        float exp = data.getProficiency(getId());

        // 消耗 CP 和 Overload（与旧代码一致）
        float cp = lerpf(30, 70, exp);
        float overload = lerpf(18, 11, exp);

        if (!DynamicSkillRules.tryPay(data,getId(),cp,overload)) return;

        ArcOutcome outcome = arc(player, player.serverLevel(), exp, player.getEyePosition(), player.getLookAngle(),
                true, true);
        if (outcome.fished()) {
            com.mohistmc.academy.advancement.LegacyAdvancementBridge.award(player,"electromaster/arc_gen");
        }

        float expIncr = 0f;
        if (outcome.hit() == ArcOutcome.ENTITY) expIncr = getExpIncr(exp, true);
        else if (outcome.hit() == ArcOutcome.BLOCK) expIncr = getExpIncr(exp, false);
        if (expIncr > 0 && !data.isDevMode()) {
            DynamicSkillRules.addExp(player,data, getId(), expIncr);
        }

        // 冷却时间（由 SkillRegistry 的 Builder 处理基础冷却，这里不强制设置）
    }

    /**
     * Mob cast: no CP, no exp, no LAST_CAST entry (the mob cooldown already exceeds its 2-tick guard).
     * Ignition is griefing, so it needs {@link MobCastContext#mayDestroyBlocks()}; the water branch only
     * drops a cooked fish and stays on.
     */
    @Override
    public boolean mobCast(MobCastContext context) {
        // No fishing for mobs: like virtual psycho needles, mob casts must not be farmable for items.
        arc(context.caster(), context.level(), context.proficiency(), context.eye(), context.look(),
                context.mayDestroyBlocks(), false);
        return true;
    }

    @Override
    public int mobCooldownTicks(float proficiency) {
        return getCooldownTicks(proficiency);
    }

    private record ArcOutcome(int hit, boolean fished) {
        static final int NONE = 0, BLOCK = 1, ENTITY = 2;
    }

    /** The arc after CP payment, shared by players and mob casters. */
    private ArcOutcome arc(LivingEntity caster, ServerLevel level, float exp, Vec3 eyePos, Vec3 lookVec,
                           boolean allowIgnite, boolean allowFish) {
        float range = lerpf(6, 15, exp);
        float damage = lerpf(5, 9, exp);
        float igniteProb = lerpf(0, 0.6f, exp);
        double fishProb = exp > 0.5f ? 0.1 : 0;
        TraceResult result = trace(caster, level, eyePos, lookVec, range);

        Vec3 visualEnd = eyePos.add(lookVec.scale(range));
        if (result != null) {
            if (result.isEntity && result.entity != null) visualEnd = result.entity.getEyePosition();
            else if (result.hitPos != null) visualEnd = result.hitPos;
        }
        com.mohistmc.academy.world.effect.ArcEffects.fromHand(level, com.mohistmc.academy.world.effect.ArcStyle.WEAK, caster, visualEnd, 10);

        AcademySounds.playSound(level, caster.getX(), caster.getY(), caster.getZ(),
                AcademySounds.EM_ARC_WEAK, caster instanceof Player ? SoundSource.PLAYERS : SoundSource.HOSTILE,
                0.5f, 1.0f);

        int hit = ArcOutcome.NONE;
        boolean fished = false;

        if (result != null) {
            if (result.isEntity && result.entity != null) {
                // === 命中实体 ===
                Entity target = result.entity;
                ElectromasterDamageHelper.attack(caster,target,com.mohistmc.academy.skill.SkillDamageSource.attack(caster),
                        DynamicSkillRules.damage(getId(),damage));

                hit = ArcOutcome.ENTITY;
            } else if (result.blockPos != null && LoadedRaycast.isLoaded(level, result.blockPos)) {
                // === 命中方块 ===
                BlockState state = level.getBlockState(result.blockPos);

                if (state.is(Blocks.WATER)) {
                    if (level.random.nextDouble() < fishProb && allowFish) {
                        Vec3 pos = result.hitPos != null ? result.hitPos : Vec3.atCenterOf(result.blockPos);
                        if (authorized(caster, level, result.blockPos)) {
                            ItemEntity fish = new ItemEntity(level,
                                    pos.x, pos.y, pos.z,
                                    new ItemStack(Items.COOKED_COD));
                            // addFreshEntity itself posts NeoForge's cancellable join event.
                            fished = level.addFreshEntity(fish);
                        }
                    }
                } else {
                    if (level.random.nextDouble() < igniteProb && allowIgnite) {
                        BlockPos firePos = result.blockPos.above();
                        if (authorized(caster, level, firePos) && level.isEmptyBlock(firePos)) {
                            BlockEvent.EntityPlaceEvent permission = new BlockEvent.EntityPlaceEvent(
                                    BlockSnapshot.create(level.dimension(), level, firePos),
                                    level.getBlockState(result.blockPos), caster);
                            NeoForge.EVENT_BUS.post(permission);
                            if (!permission.isCanceled()) {
                                level.setBlockAndUpdate(firePos, Blocks.FIRE.defaultBlockState());
                            }
                        }
                    }
                }

                hit = ArcOutcome.BLOCK;
            }
        }
        return new ArcOutcome(hit, fished);
    }

    private static boolean authorized(LivingEntity caster, ServerLevel level, BlockPos pos) {
        return LoadedRaycast.isLoaded(level, pos) && level.getWorldBorder().isWithinBounds(pos)
                // Spawn protection is a player rule; a mob's ignition is gated by mayDestroyBlocks instead.
                && (!(caster instanceof Player player) || level.mayInteract(player, pos));
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { LAST_CAST.clear(); }


    /** 射线追踪，检测实体和方块（包括水）。 */
    private TraceResult trace(LivingEntity caster, ServerLevel level, Vec3 start, Vec3 dir, double range) {

        Vec3 end = start.add(dir.scale(range));
        // LambdaLib's filNormal used exact collision shapes and ArcGen added
        // water to that selector. Vanilla's collider + any-fluid clip is the
        // 1.21.1 equivalent; fixed 0.3-block stepping skipped slabs/fences.
        BlockHitResult blockHit = LoadedRaycast.clip(level, new ClipContext(start, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, caster));
        Vec3 entityEnd = blockHit.getType() == HitResult.Type.MISS ? end : blockHit.getLocation();
        EntityHitResult entityHit = rayTraceEntities(caster, start, entityEnd);
        if (entityHit != null) {
            TraceResult result = new TraceResult();
            result.isEntity = true;
            result.entity = entityHit.getEntity();
            result.hitPos = entityHit.getLocation();
            return result;
        }
        if (blockHit.getType() == HitResult.Type.BLOCK) {
            TraceResult result = new TraceResult();
            result.blockPos = blockHit.getBlockPos();
            result.hitPos = blockHit.getLocation();
            return result;
        }
        return null;
    }

    private EntityHitResult rayTraceEntities(LivingEntity caster, Vec3 start, Vec3 end) {
        AABB searchArea = new AABB(start, end).inflate(1.0);
        List<Entity> entities = caster.level().getEntities(caster, searchArea,
                e -> e != caster && e.isAlive() && e.isPickable()
                        // Legacy Raytrace.traceLiving: only living entities are targets.
                        && e instanceof net.minecraft.world.entity.LivingEntity);

        Entity closest = null;
        double closestDist = Double.MAX_VALUE;
        Vec3 closestHit = null;

        for (Entity entity : entities) {
            AABB box = entity.getBoundingBox().inflate(0.3);
            var result = box.clip(start, end);
            if (result.isPresent()) {
                double dist = start.distanceTo(result.get());
                if (dist < closestDist) {
                    closestDist = dist;
                    closest = entity;
                    closestHit = result.get();
                }
            }
        }

        if (closest != null) {
            return new EntityHitResult(closest, closestHit);
        }
        return null;
    }

    private float getExpIncr(float exp, boolean effectiveHit) {
        if (effectiveHit) {
            return lerpf(0.0048f, 0.0072f, exp);
        } else {
            return lerpf(0.0018f, 0.0027f, exp);
        }
    }

    @Override
    public int getCooldownTicks(float proficiency) {
        return (int) lerpf(15, 5, proficiency);
    }

    // ==================== 内部类 ====================

    private static class TraceResult {
        boolean isEntity;
        Entity entity;
        BlockPos blockPos;
        Vec3 hitPos;
    }
}
