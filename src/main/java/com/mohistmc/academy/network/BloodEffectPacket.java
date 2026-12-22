package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** 一次命中溅出的所有血花和墙上、地上的血迹；位置都相对 {@code origin}。 */
public record BloodEffectPacket(Vec3 origin, List<Splash> splashes, List<Stain> stains) implements CustomPacketPayload {
    public static final int STAIN_VARIANTS = 3;
    private static final int MAX_PARTS = 64;

    /** 半空中炸开的血花。 */
    public record Splash(Vec3 offset, float scale) {
        static final StreamCodec<ByteBuf, Splash> STREAM_CODEC = StreamCodec.ofMember(
                (p, b) -> {
                    WireVec3.writeOffset(b, p.offset);
                    b.writeFloat(p.scale);
                },
                b -> new Splash(WireVec3.readOffset(b), Mth.clamp(WireVec3.readFinite(b), .1F, 4F)));
    }

    /** 贴在方块表面的血迹，{@code variant} 选贴图。 */
    public record Stain(Vec3 offset, Direction face, int variant) {
        static final StreamCodec<ByteBuf, Stain> STREAM_CODEC = StreamCodec.ofMember(
                (p, b) -> {
                    WireVec3.writeOffset(b, p.offset);
                    b.writeByte(p.face.get3DDataValue()).writeByte(p.variant);
                },
                b -> new Stain(WireVec3.readOffset(b), Direction.from3DDataValue(b.readUnsignedByte()),
                        b.readUnsignedByte() % STAIN_VARIANTS));
    }

    public static final Type<BloodEffectPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "blood"));
    public static final StreamCodec<ByteBuf, BloodEffectPacket> STREAM_CODEC = StreamCodec.composite(
            StreamCodec.of(WireVec3::writePosition, WireVec3::readPosition), BloodEffectPacket::origin,
            Splash.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_PARTS)), BloodEffectPacket::splashes,
            Stain.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_PARTS)), BloodEffectPacket::stains,
            BloodEffectPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
