package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** One glowing-ribbon shape (ring, gust, tether, jet) for the client to draw while it fades. */
public record FieldEffectPacket(int kind, Vec3 position, Vec3 direction, float size, int color, int life)
        implements CustomPacketPayload {
    public static final int SHOCKWAVE = 1, WAVE = 2, WIND = 3, PSYCHO = 4, TETHER = 5, JET = 6;
    public static final int MAX_LIFE = 100;
    public static final float MIN_SIZE = .05F, MAX_SIZE = 32F;

    public static final Type<FieldEffectPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "field_effect"));
    public static final StreamCodec<ByteBuf, FieldEffectPacket> STREAM_CODEC = StreamCodec.ofMember(
            (p, b) -> {
                b.writeByte(p.kind);
                WireVec3.writePosition(b, p.position);
                WireVec3.writeOffset(b, p.direction);
                b.writeFloat(p.size);
                b.writeInt(p.color);
                b.writeByte(p.life);
            },
            b -> new FieldEffectPacket(b.readUnsignedByte(), WireVec3.readPosition(b), WireVec3.readOffset(b),
                    Mth.clamp(WireVec3.readFinite(b), MIN_SIZE, MAX_SIZE), b.readInt(),
                    Mth.clamp(b.readUnsignedByte(), 1, MAX_LIFE)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
