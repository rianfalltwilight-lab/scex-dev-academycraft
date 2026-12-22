package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** 沿 {@code direction} 依次荡开的几圈光环（矢量操作命中、爆风）。 */
public record WaveRingsPacket(Vec3 position, Vec3 direction, float size, int rings) implements CustomPacketPayload {
    public static final int MAX_RINGS = 6;
    public static final float MIN_SIZE = .05F, MAX_SIZE = 32F;

    public static final Type<WaveRingsPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "wave_rings"));
    public static final StreamCodec<ByteBuf, WaveRingsPacket> STREAM_CODEC = StreamCodec.ofMember(
            (p, b) -> {
                WireVec3.writePosition(b, p.position);
                WireVec3.writeOffset(b, p.direction);
                b.writeFloat(p.size).writeByte(p.rings);
            },
            b -> new WaveRingsPacket(WireVec3.readPosition(b), WireVec3.readOffset(b),
                    Mth.clamp(WireVec3.readFinite(b), MIN_SIZE, MAX_SIZE), Mth.clamp(b.readUnsignedByte(), 1, MAX_RINGS)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
