package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.world.effect.SkillEffect;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** 放一次技能特效。 */
public record SkillEffectPacket(SkillEffect effect) implements CustomPacketPayload {
    public static final float MAX_RADIUS = 16;

    private static final int CANNON = 0, REFLECTION = 1, BLINK = 2;

    public static final Type<SkillEffectPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "skill_effect"));
    public static final StreamCodec<ByteBuf, SkillEffectPacket> STREAM_CODEC =
            StreamCodec.ofMember((p, b) -> write(b, p.effect), b -> new SkillEffectPacket(read(b)));

    private static void write(ByteBuf buffer, SkillEffect effect) {
        switch (effect) {
            case SkillEffect.Cannon cannon -> {
                VarInt.write(buffer.writeByte(CANNON), cannon.caster());
                WireVec3.writePosition(buffer, cannon.from());
                WireVec3.writeOffset(buffer, cannon.to().subtract(cannon.from()));
                buffer.writeFloat(cannon.radius()).writeFloat(cannon.power());
            }
            case SkillEffect.Reflection reflection -> {
                WireVec3.writePosition(buffer.writeByte(REFLECTION), reflection.at());
                WireVec3.writeOffset(buffer, reflection.incoming());
                WireVec3.writeOffset(buffer, reflection.outgoing());
                buffer.writeBoolean(reflection.strikes());
            }
            case SkillEffect.Blink blink -> {
                VarInt.write(buffer.writeByte(BLINK), blink.entity());
                WireVec3.writePosition(buffer, blink.from());
                WireVec3.writePosition(buffer, blink.to());
            }
        }
    }

    private static SkillEffect read(ByteBuf buffer) {
        int kind = buffer.readUnsignedByte();
        return switch (kind) {
            case CANNON -> {
                int caster = VarInt.read(buffer);
                Vec3 from = WireVec3.readPosition(buffer);
                yield new SkillEffect.Cannon(caster, from, from.add(WireVec3.readOffset(buffer)),
                        Mth.clamp(WireVec3.readFinite(buffer), .05F, MAX_RADIUS),
                        Mth.clamp(WireVec3.readFinite(buffer), 0, 1));
            }
            case REFLECTION -> new SkillEffect.Reflection(WireVec3.readPosition(buffer), WireVec3.readOffset(buffer),
                    WireVec3.readOffset(buffer), buffer.readBoolean());
            case BLINK -> new SkillEffect.Blink(VarInt.read(buffer), WireVec3.readPosition(buffer), WireVec3.readPosition(buffer));
            default -> throw new IllegalArgumentException("Unknown skill effect " + kind);
        };
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
