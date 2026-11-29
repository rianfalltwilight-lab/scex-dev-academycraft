package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** One glowing-ribbon shape (ring, gust, tether, jet) for the client to draw while it fades. */
public record FieldEffectPacket(int kind, Vec3 position, Vec3 direction, float size, int color, int life)
        implements CustomPacketPayload {
    public static final int MAX_LIFE = 100;
    public static final float MIN_SIZE = .05F, MAX_SIZE = 32F;

    public static final Type<FieldEffectPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "field_effect"));
    public static final StreamCodec<ByteBuf, FieldEffectPacket> STREAM_CODEC = StreamCodec.ofMember(
            (p, b) -> {
                b.writeByte(p.kind);
                b.writeDouble(p.position.x).writeDouble(p.position.y).writeDouble(p.position.z);
                b.writeFloat((float) p.direction.x).writeFloat((float) p.direction.y).writeFloat((float) p.direction.z);
                b.writeFloat(p.size);
                b.writeInt(p.color);
                b.writeByte(p.life);
            },
            b -> {
                int kind = b.readUnsignedByte();
                Vec3 position = new Vec3(b.readDouble(), b.readDouble(), b.readDouble());
                Vec3 direction = new Vec3(b.readFloat(), b.readFloat(), b.readFloat());
                float size = b.readFloat();
                if (!Double.isFinite(position.lengthSqr() + direction.lengthSqr()) || !Float.isFinite(size))
                    throw new IllegalArgumentException("Non-finite field effect");
                return new FieldEffectPacket(kind, position, direction, Mth.clamp(size, MIN_SIZE, MAX_SIZE),
                        b.readInt(), Mth.clamp(b.readUnsignedByte(), 1, MAX_LIFE));
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(FieldEffectPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> com.mohistmc.academy.client.ClientPacketBridge.field(packet));
    }
}
