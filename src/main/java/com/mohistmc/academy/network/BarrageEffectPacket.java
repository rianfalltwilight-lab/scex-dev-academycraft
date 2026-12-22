package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** 弹幕从一点散开的 25–29 道短光束；每道的方向由 {@code seed} 决定，所有人看到的一样。 */
public record BarrageEffectPacket(Vec3 origin, float yaw, float pitch, int seed, int rays) implements CustomPacketPayload {
    public static final int MIN_RAYS = 25, MAX_RAYS = 29;

    public static final Type<BarrageEffectPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "barrage"));
    public static final StreamCodec<ByteBuf, BarrageEffectPacket> STREAM_CODEC = StreamCodec.ofMember(
            (p, b) -> {
                WireVec3.writePosition(b, p.origin);
                b.writeFloat(p.yaw).writeFloat(p.pitch).writeInt(p.seed).writeByte(p.rays);
            },
            b -> new BarrageEffectPacket(WireVec3.readPosition(b), WireVec3.readFinite(b), WireVec3.readFinite(b),
                    b.readInt(), Mth.clamp(b.readUnsignedByte(), MIN_RAYS, MAX_RAYS)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
