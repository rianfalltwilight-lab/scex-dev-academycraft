package com.mohistmc.academy.world.effect;

import com.mohistmc.academy.network.SafePayloadSender;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** 决定固定在世界里的特效发给谁。跟着实体走的特效见 {@link AttachedEffects}。 */
final class EffectViewers {
    private static final double NEAR_SQ = 64 * 64;

    private EffectViewers() {}

    /** 小特效：离两点之一不到 64 格的玩家。 */
    static void near(ServerLevel level, CustomPacketPayload packet, Vec3 a, Vec3 b) {
        for (ServerPlayer viewer : level.players())
            if (viewer.position().distanceToSqr(a) <= NEAR_SQ || viewer.position().distanceToSqr(b) <= NEAR_SQ)
                SafePayloadSender.send(viewer, packet);
    }

    /** 远处也看得见的特效：两点之一所在的区块在玩家视野里就发，和实体的可见范围一样。 */
    static void inView(ServerLevel level, CustomPacketPayload packet, Vec3 a, Vec3 b) {
        for (ServerPlayer viewer : level.players())
            if (sees(viewer, a) || sees(viewer, b)) SafePayloadSender.send(viewer, packet);
    }

    private static boolean sees(ServerPlayer viewer, Vec3 at) {
        return viewer.getChunkTrackingView().contains(SectionPos.blockToSectionCoord(at.x), SectionPos.blockToSectionCoord(at.z));
    }
}
