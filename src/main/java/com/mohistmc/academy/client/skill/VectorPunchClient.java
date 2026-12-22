package com.mohistmc.academy.client.skill;

import com.mohistmc.academy.client.ChargingHudOverlay;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderHandEvent;

/** First-person hand of the two vector punches: raised while charging, thrust on release. Presentation only. */
final class VectorPunchClient extends ClientSkill {
    private final float baseCp, cpPerProficiency;
    private final boolean needsTarget;
    private boolean wasCharging, releaseEligible;
    private int lastTicks;
    private long chargeStartedNanos, punchStartedNanos;

    VectorPunchClient(String id, float baseCp, float cpPerProficiency, boolean needsTarget) {
        super(id);
        this.baseCp = baseCp;
        this.cpPerProficiency = cpPerProficiency;
        this.needsTarget = needsTarget;
    }

    @Override public void tick(Minecraft mc, PlayerAbilityData data) {
        if (mc.screen != null) { wasCharging = false; return; }
        boolean charging = charging();
        if (charging) {
            if (!wasCharging) chargeStartedNanos = System.nanoTime();
            lastTicks = ChargingHudOverlay.currentTicks();
            releaseEligible = data.isDevMode() || !data.isOverloadLocked()
                    && data.getCurrentCp() >= baseCp + cpPerProficiency * proficiency(data);
        } else if (wasCharging && lastTicks >= 7 && lastTicks <= 49 && releaseEligible
                && (!needsTarget || hasLivingTarget(mc, 3))) {
            punchStartedNanos = System.nanoTime();
        }
        wasCharging = charging;
    }

    @Override public void reset() {
        wasCharging = releaseEligible = false;
        lastTicks = 0;
        chargeStartedNanos = punchStartedNanos = 0;
    }

    @Override public void renderHand(RenderHandEvent event, Minecraft mc) {
        long now = System.nanoTime();
        float punch = (now - punchStartedNanos) / 300_000_000f;
        PoseStack pose = event.getPoseStack();
        if (punchStartedNanos != 0 && punch >= 0 && punch <= 1.15f) {
            float t = Math.min(1, punch);
            pose.translate(piecewise(t, 0, -.04f, .5f, -.04f, 1, 0),
                    piecewise(t, 0, .8f, .5f, .75f, 1, 0), piecewise(t, 0, 0, .3f, -.4f, 1, 0));
            pose.mulPose(Axis.XP.rotationDegrees(piecewise(t, 0, -40, .5f, -45, 1, 0)));
            pose.mulPose(Axis.YP.rotationDegrees(piecewise(t, 0, 0, .3f, 10, 1, 0)));
        } else if (wasCharging) {
            float t = Math.min(1, Math.max(0, (now - chargeStartedNanos) / 150_000_000f));
            pose.translate(-.02f * t, .4f * t, -.05f * t);
            pose.mulPose(Axis.XP.rotationDegrees(-20 * t));
        }
    }

    private static boolean hasLivingTarget(Minecraft mc, double range) {
        Vec3 start = mc.player.getEyePosition();
        Vec3 end = start.add(mc.player.getLookAngle().scale(range));
        HitResult wall = mc.level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, mc.player));
        double wallDistance = wall.getType() == HitResult.Type.MISS
                ? Double.MAX_VALUE : start.distanceTo(wall.getLocation());
        List<Entity> entities = mc.level.getEntities(mc.player, new AABB(start, end).inflate(1),
                entity -> entity.isAlive() && entity.isPickable()
                        && (entity instanceof LivingEntity || entity instanceof EnderDragonPart));
        for (Entity entity : entities) {
            var hit = entity.getBoundingBox().inflate(.3).clip(start, end);
            if (hit.isPresent() && start.distanceTo(hit.get()) < wallDistance) return true;
        }
        return false;
    }

    private static float piecewise(float t, float t0, float v0, float t1, float v1, float t2, float v2) {
        if (t <= t1) return v0 + (v1 - v0) * (t - t0) / (t1 - t0);
        return v1 + (v2 - v1) * (t - t1) / (t2 - t1);
    }
}
