package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 服务端→客户端：打开教程界面。
 */
public record OpenTutorialGuiPacket() implements CustomPacketPayload {

    public static final OpenTutorialGuiPacket INSTANCE = new OpenTutorialGuiPacket();

    public static final Type<OpenTutorialGuiPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "open_tutorial_gui"));

    public static final StreamCodec<ByteBuf, OpenTutorialGuiPacket> STREAM_CODEC =
            StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
