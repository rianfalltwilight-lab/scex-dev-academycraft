package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.world.effect.AttachedEffect;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** 实体身上开始一个跟随特效；{@code age} 是它已经播放了多少 tick，中途才看见的人能接着播。 */
public record AttachedEffectPacket(int ownerId, int effectId, int age, AttachedEffect effect) implements CustomPacketPayload {
    private static final int SHIELD = 0, MINE_RAY = 1, STORM_WING = 2, ELECTRON_BALL = 3, CANNON_CHARGE = 4;

    public static final Type<AttachedEffectPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "attach"));
    public static final StreamCodec<ByteBuf, AttachedEffectPacket> STREAM_CODEC = StreamCodec.ofMember(
            (p, b) -> {
                VarInt.write(b, p.ownerId);
                VarInt.write(b, p.effectId);
                VarInt.write(b, p.age);
                write(b, p.effect);
            },
            b -> new AttachedEffectPacket(VarInt.read(b), VarInt.read(b), Math.max(0, VarInt.read(b)), read(b)));

    private static void write(ByteBuf buffer, AttachedEffect effect) {
        switch (effect) {
            case AttachedEffect.Shield shield -> buffer.writeByte(SHIELD);
            case AttachedEffect.MineRay ray -> buffer.writeByte(MINE_RAY).writeByte(ray.style().ordinal());
            case AttachedEffect.StormWing wing -> {
                buffer.writeByte(STORM_WING);
                VarInt.write(buffer, wing.chargeTicks());
            }
            case AttachedEffect.ElectronBall ball -> {
                buffer.writeByte(ELECTRON_BALL);
                WireVec3.writeOffset(buffer, ball.offset());
                VarInt.write(buffer, ball.life());
            }
            case AttachedEffect.CannonCharge charge -> {
                buffer.writeByte(CANNON_CHARGE).writeByte(charge.balls());
                VarInt.write(buffer, charge.minTicks());
                VarInt.write(buffer, charge.fullTicks());
            }
        }
    }

    private static AttachedEffect read(ByteBuf buffer) {
        int kind = buffer.readUnsignedByte();
        return switch (kind) {
            case SHIELD -> new AttachedEffect.Shield();
            case MINE_RAY -> new AttachedEffect.MineRay(BeamEffectPacket.style(buffer));
            case STORM_WING -> new AttachedEffect.StormWing(Math.max(1, VarInt.read(buffer)));
            case ELECTRON_BALL -> {
                Vec3 offset = WireVec3.readOffset(buffer);
                yield new AttachedEffect.ElectronBall(offset, Math.max(0, VarInt.read(buffer)));
            }
            case CANNON_CHARGE -> new AttachedEffect.CannonCharge(Math.clamp(buffer.readUnsignedByte(), 1, 16),
                    Math.max(0, VarInt.read(buffer)), Math.max(1, VarInt.read(buffer)));
            default -> throw new IllegalArgumentException("Unknown attached effect " + kind);
        };
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
