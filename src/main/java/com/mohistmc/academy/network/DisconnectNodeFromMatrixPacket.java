package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.energy.impl.WiWorldData;
import com.mohistmc.academy.energy.impl.WirelessNet;
import com.mohistmc.academy.energy.impl.WirelessSystem;
import com.mohistmc.academy.utils.PayloadRateLimiter;
import com.mohistmc.academy.world.block.entity.NodeBlockEntity;
import com.mohistmc.academy.world.menu.NodeMenu;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Disconnects only the open node from its current Matrix network. */
public record DisconnectNodeFromMatrixPacket(MenuActionToken actionToken, BlockPos nodePos) implements CustomPacketPayload {
    public static final Type<DisconnectNodeFromMatrixPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "disconnect_node_from_matrix"));
    public static final StreamCodec<ByteBuf, DisconnectNodeFromMatrixPacket> STREAM_CODEC =
            StreamCodec.composite(
                    MenuActionToken.STREAM_CODEC, DisconnectNodeFromMatrixPacket::actionToken,BlockPos.STREAM_CODEC, DisconnectNodeFromMatrixPacket::nodePos,
                    DisconnectNodeFromMatrixPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(DisconnectNodeFromMatrixPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            ServerLevel level = player.serverLevel();
            if (!(player.containerMenu instanceof NodeMenu menu)
                    || !packet.nodePos().equals(menu.pos) || !menu.stillValid(player) || !menu.acceptAction(packet.actionToken(), player)
                    || !PayloadRateLimiter.allow(player.getUUID(), "node_matrix_disconnect",
                    level.getGameTime(), 20, 4)
                    || !com.mohistmc.academy.utils.LoadedRaycast.isLoaded(level, packet.nodePos())
                    || !level.mayInteract(player, packet.nodePos())
                    || !(level.getBlockEntity(packet.nodePos()) instanceof NodeBlockEntity node)) {
                return;
            }

            if (!node.canManage(player)) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                        "message.academy.node.owner_only"));
                return;
            }

            WiWorldData data = WiWorldData.getNonCreate(level);
            WirelessNet network = data == null ? null : data.getNetwork(node);
            var matrix = network == null ? null : network.getMatrix();
            boolean unlinked = matrix != null && WirelessSystem.unlinkNode(level, matrix, node);
            player.sendSystemMessage(unlinked
                    ? net.minecraft.network.chat.Component.translatable("message.academy.matrix.node_left").withStyle(net.minecraft.ChatFormatting.GREEN)
                    : net.minecraft.network.chat.Component.translatable("message.academy.matrix.node_not_linked").withStyle(net.minecraft.ChatFormatting.RED));
        });
    }
}
