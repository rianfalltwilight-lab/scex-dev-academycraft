package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.data.DevMachineType;
import com.mohistmc.academy.utils.PayloadRateLimiter;
import com.mohistmc.academy.world.block.DevMachineBlock;
import com.mohistmc.academy.world.block.entity.DevMachineBlockEntity;
import com.mohistmc.academy.world.menu.DevMachineMenu;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 客户端→服务端：高级开发机控制台命令。
 */
public record ConsoleCommandPacket(BlockPos pos, String command) implements CustomPacketPayload {

    public static final int MAX_COMMAND_LENGTH = 8;

    public static final Type<ConsoleCommandPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "console_command"));

    public static final StreamCodec<ByteBuf, ConsoleCommandPacket> STREAM_CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, ConsoleCommandPacket::pos,
                    ByteBufCodecs.stringUtf8(MAX_COMMAND_LENGTH), ConsoleCommandPacket::command,
                    ConsoleCommandPacket::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ConsoleCommandPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (!PayloadRateLimiter.allow(player.getUUID(), "dev_console", player.serverLevel().getGameTime(), 20, 4)) return;
            // stillValid 已经包含区块已加载、距离和领地权限的检查。
            if (!(player.containerMenu instanceof DevMachineMenu menu) || !packet.pos().equals(menu.pos)
                    || !menu.stillValid(player)
                    || !(menu.container.getBlockEntity(menu) instanceof DevMachineBlockEntity machine)) return;

            switch (packet.command()) {
                // The wireless page is a real server menu, while the 1.0.7
                // skill tree is a client screen. Close the old container
                // before returning or its synchronizer remains active and
                // later hand/inventory changes (notably reset factors) are
                // never delivered to the client inventory menu.
                case "learn" -> DevMachineBlock.openDeveloper(player, packet.pos(), true);
                // Kept only as a compatibility return path from the
                // wireless container. Actual reset is the authenticated,
                // timed action inside SkillTreeGui and reads the player's
                // hand/inventory exactly like 1.0.7.
                case "reset" -> {
                    if (machine.type() == DevMachineType.ADVANCED) DevMachineBlock.openDeveloper(player, packet.pos(), true);
                }
                default -> {
                    player.sendSystemMessage(Component.translatable("message.academy.console.unknown_command", packet.command())
                            .withStyle(ChatFormatting.RED));
                    player.sendSystemMessage(Component.translatable("message.academy.console.available_commands", "learn, reset")
                            .withStyle(ChatFormatting.GRAY));
                }
            }
        });
    }
}
