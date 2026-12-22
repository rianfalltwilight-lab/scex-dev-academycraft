package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.world.effect.BeamStyle;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** 固定在世界里的一道光束，由客户端播放 {@code life} tick。 */
public record BeamEffectPacket(BeamStyle style, Vec3 from, Vec3 to, int life) implements CustomPacketPayload {
    public static final int MAX_LIFE = 200;

    public static final Type<BeamEffectPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "beam"));
    public static final StreamCodec<ByteBuf, BeamEffectPacket> STREAM_CODEC = StreamCodec.ofMember(
            (p, b) -> {
                b.writeByte(p.style.ordinal());
                WireVec3.writePosition(b, p.from);
                WireVec3.writeOffset(b, p.to.subtract(p.from));
                b.writeByte(p.life);
            },
            b -> {
                BeamStyle style = style(b);
                Vec3 from = WireVec3.readPosition(b);
                return new BeamEffectPacket(style, from, from.add(WireVec3.readOffset(b)),
                        Mth.clamp(b.readUnsignedByte(), 1, MAX_LIFE));
            });

    static BeamStyle style(ByteBuf buffer) {
        int ordinal = buffer.readUnsignedByte();
        if (ordinal >= BeamStyle.values().length) throw new IllegalArgumentException("Unknown beam style " + ordinal);
        return BeamStyle.values()[ordinal];
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
