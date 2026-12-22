package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.utils.LoadedRaycast;
import com.mohistmc.academy.utils.PayloadRateLimiter;
import com.mohistmc.academy.utils.SafePayloadSender;
import com.mohistmc.academy.world.block.DevMachineBlock;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Opens a block developer's wireless page from its authenticated skill tree. */
public record OpenDevNetworkPacket(BlockPos pos, UUID nonce) implements CustomPacketPayload {
    public static final Type<OpenDevNetworkPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "open_dev_network"));
    public static final StreamCodec<ByteBuf, OpenDevNetworkPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OpenDevNetworkPacket::pos,
            net.minecraft.core.UUIDUtil.STREAM_CODEC, OpenDevNetworkPacket::nonce,
            OpenDevNetworkPacket::new);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(OpenDevNetworkPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (!PayloadRateLimiter.allow(player.getUUID(), "dev_network", player.serverLevel().getGameTime(), 20, 4)) return;
            var level = player.serverLevel();
            BlockPos pos = packet.pos();
            if (!LoadedRaycast.isLoaded(level, pos)
                    || player.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) > 64
                    || !level.mayInteract(player, pos)) return;
            var state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof DevMachineBlock developer)
                    || !DevLearningSessionManager.validate(player, packet.nonce(), developer.type(), Optional.of(pos))) return;
            player.openMenu(developer.getMenuProvider(state, level, pos), pos)
                    .ifPresent(containerId -> {
                        SafePayloadSender.send(player, new OpenDevNetworkPagePacket(pos, containerId));
                        // Legacy showed the wireless page as a cover of the developer UI;
                        // closing it returns to the developer instead of the world.
                        DevNetworkReturn.expect(player, pos, containerId);
                    });
        });
    }
}
