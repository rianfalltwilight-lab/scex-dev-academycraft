package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.skill.AbilitySync;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** 服务端→客户端：玩家自己的能力数据里变了的部分。每个包都带着通道名，所以名字取得短。 */
public record SyncAbilityPacket(AbilitySync.Update update) implements CustomPacketPayload {
    public static final Type<SyncAbilityPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "ability"));
    public static final StreamCodec<ByteBuf, SyncAbilityPacket> STREAM_CODEC =
            AbilitySync.Update.CODEC.map(SyncAbilityPacket::new, SyncAbilityPacket::update);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
