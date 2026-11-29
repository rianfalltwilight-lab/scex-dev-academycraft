package com.mohistmc.academy.world.effect;

import com.mohistmc.academy.network.ArcEffectPacket;
import com.mohistmc.academy.network.FieldEffectPacket;
import com.mohistmc.academy.network.SafePayloadSender;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Server side of the arcs: nearby clients are told what to draw; no entity is created. */
public final class ArcEffects {
    private static final double VIEW_RANGE_SQ = 64 * 64;

    private ArcEffects() {}

    /** A beam fixed in the world. */
    public static void beam(ServerLevel level, ArcStyle style, Vec3 from, Vec3 to, int life) {
        send(level, new ArcEffectPacket(style, from, to, ArcEffectPacket.NO_OWNER, false, life));
    }

    /** A one-off beam leaving the caster's hand, so first person does not see it end-on. */
    public static void fromHand(ServerLevel level, ArcStyle style, Entity caster, Vec3 to, int life) {
        beam(level, style, handOrigin(caster.getEyePosition(), caster.getViewVector(1), caster.getViewYRot(1)), to, life);
    }

    /** A held beam whose start keeps following the owner's hand; the end moves with each re-send. */
    public static void tether(ServerLevel level, ArcStyle style, Entity owner, Vec3 to, int life) {
        send(level, new ArcEffectPacket(style, owner.getEyePosition(), to, owner.getId(), true, life));
    }

    /** Sparks around a fixed point; {@code owner} lets a held skill move them instead of stacking. */
    public static void surround(ServerLevel level, ArcStyle style, Vec3 centre, double width, double height,
                                Entity owner, int life) {
        send(level, new ArcEffectPacket(style, centre, new Vec3(width, height, width),
                owner == null ? ArcEffectPacket.NO_OWNER : owner.getId(), false, life));
    }

    /** Sparks that follow an entity, sized 1.3 times its box as in 1.0.7. */
    public static void surround(ServerLevel level, ArcStyle style, Entity target, int life) {
        send(level, new ArcEffectPacket(style, target.position().add(0, target.getBbHeight() / 2, 0),
                new Vec3(target.getBbWidth() * 1.3, target.getBbHeight() * 1.3, target.getBbWidth() * 1.3),
                target.getId(), true, life));
    }

    /** Body Intensify: arcs stepping down the body; {@code owner} lets them follow it. */
    public static void intensify(ServerLevel level, Vec3 feet, Entity owner) {
        send(level, new ArcEffectPacket(ArcStyle.INTENSIFY, feet, Vec3.ZERO,
                owner == null ? ArcEffectPacket.NO_OWNER : owner.getId(), owner != null,
                ArcStyle.INTENSIFY_LIFE));
    }

    public static void field(ServerLevel level, FieldEffectPacket packet) {
        for (ServerPlayer viewer : level.players())
            if (viewer.position().distanceToSqr(packet.position()) <= VIEW_RANGE_SQ)
                SafePayloadSender.send(viewer, packet);
    }

    /** Right of, below and ahead of the eye. */
    public static Vec3 handOrigin(Vec3 eye, Vec3 look, float yaw) {
        // Derived from yaw so it stays defined when looking straight up or down.
        Vec3 right = Vec3.directionFromRotation(0, yaw + 90);
        return eye.add(right.scale(0.3)).add(0, -0.2, 0).add(look.scale(0.3));
    }

    private static void send(ServerLevel level, ArcEffectPacket packet) {
        for (ServerPlayer viewer : level.players())
            if (viewer.position().distanceToSqr(packet.from()) <= VIEW_RANGE_SQ
                    || viewer.position().distanceToSqr(packet.to()) <= VIEW_RANGE_SQ)
                SafePayloadSender.send(viewer, packet);
    }
}
