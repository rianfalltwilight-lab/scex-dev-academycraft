package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** 结束 {@link AttachedEffectPacket} 开始的特效。 */
public record AttachedEffectEndPacket(int effectId) implements CustomPacketPayload {
    public static final Type<AttachedEffectEndPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "detach"));
    public static final StreamCodec<ByteBuf, AttachedEffectEndPacket> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(AttachedEffectEndPacket::new, AttachedEffectEndPacket::effectId);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
