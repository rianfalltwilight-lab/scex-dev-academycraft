package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.world.effect.ArcStyle;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * One arc for the client to simulate and draw.  A beam runs from {@code from} to {@code to}; for a
 * surround style {@code from} is the centre and {@code to} the box size.
 */
public record ArcEffectPacket(ArcStyle style, Vec3 from, Vec3 to, int ownerId, boolean follow, int life)
        implements CustomPacketPayload {
    public static final int NO_OWNER = -1;
    public static final int MAX_LIFE = 200;

    public static final Type<ArcEffectPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "arc_effect"));
    public static final StreamCodec<ByteBuf, ArcEffectPacket> STREAM_CODEC = StreamCodec.ofMember(
            (p, b) -> {
                b.writeByte(p.style.ordinal());
                WireVec3.writePosition(b, p.from);
                WireVec3.writePosition(b, p.to);
                b.writeInt(p.ownerId);
                b.writeBoolean(p.follow);
                b.writeShort(p.life);
            },
            b -> new ArcEffectPacket(style(b.readUnsignedByte()), WireVec3.readPosition(b), WireVec3.readPosition(b),
                    b.readInt(), b.readBoolean(), Mth.clamp(b.readShort(), 1, MAX_LIFE)));

    private static ArcStyle style(int ordinal) {
        if (ordinal >= ArcStyle.values().length) throw new IllegalArgumentException("Unknown arc style " + ordinal);
        return ArcStyle.values()[ordinal];
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
