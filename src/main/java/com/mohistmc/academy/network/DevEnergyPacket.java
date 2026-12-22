package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Owner-only idle developer energy snapshot; never a learning result or nonce renewal. */
public record DevEnergyPacket(UUID nonce, int energy, int maxEnergy) implements CustomPacketPayload {
    public static final Type<DevEnergyPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "dev_energy"));
    public static final StreamCodec<ByteBuf, DevEnergyPacket> STREAM_CODEC = StreamCodec.ofMember(
            (p, b) -> { b.writeLong(p.nonce.getMostSignificantBits()); b.writeLong(p.nonce.getLeastSignificantBits());
                b.writeInt(p.energy); b.writeInt(p.maxEnergy); },
            b -> new DevEnergyPacket(new UUID(b.readLong(), b.readLong()), b.readInt(), b.readInt()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
