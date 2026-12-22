package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.skill.cast.SkillCasting;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record SkillKeyUpPacket(int slotIndex, String skillId, long epoch, float releaseValue) implements CustomPacketPayload {

    public SkillKeyUpPacket(int slotIndex, String skillId, long epoch) {
        this(slotIndex, skillId, epoch, Float.NaN);
    }

    public static final Type<SkillKeyUpPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "skill_key_up"));

    public static final StreamCodec<ByteBuf, SkillKeyUpPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, SkillKeyUpPacket::slotIndex,
            ByteBufCodecs.stringUtf8(64), SkillKeyUpPacket::skillId,
            ByteBufCodecs.VAR_LONG, SkillKeyUpPacket::epoch,
            ByteBufCodecs.FLOAT, SkillKeyUpPacket::releaseValue, SkillKeyUpPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SkillKeyUpPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player && SkillInputSessionManager.isCurrentPlayer(player))
                SkillCasting.keyUp(player, packet.slotIndex(), packet.skillId(), packet.epoch(), packet.releaseValue());
        });
    }
}
