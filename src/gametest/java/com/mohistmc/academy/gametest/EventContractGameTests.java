package com.mohistmc.academy.gametest;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.api.event.TerminalEvents;
import com.mohistmc.academy.api.event.WirelessEvents;
import com.mohistmc.academy.energy.api.block.IWirelessGenerator;
import com.mohistmc.academy.energy.api.block.IWirelessNode;
import com.mohistmc.academy.energy.impl.WirelessSystem;
import com.mohistmc.academy.gametest.recheck.RecheckPlayers;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.world.AcademyBlocks;
import com.mohistmc.academy.world.AcademyItems;
import com.mohistmc.academy.world.block.entity.MatrixBlockEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 给其他模组用的事件：可取消的在改动之前发出，通知类的在改动之后发出。 */
@GameTestHolder(AcademyCraft.MODID)
@PrefixGameTestTemplate(false)
public final class EventContractGameTests {
    private EventContractGameTests() {}

    @GameTest(template = "empty")
    public static void canceledWirelessEventsChangeNothing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos matrixPos = helper.absolutePos(new BlockPos(3, 1, 3)), nodePos = matrixPos.east(3), generatorPos = nodePos.east(2);
        level.setBlock(matrixPos, AcademyBlocks.MATRIX.get().defaultBlockState(), 3);
        level.setBlock(nodePos, AcademyBlocks.NODE_BASIC.get().defaultBlockState(), 3);
        level.setBlock(generatorPos, AcademyBlocks.PHASE_GEN.get().defaultBlockState(), 3);
        MatrixBlockEntity matrix = (MatrixBlockEntity) level.getBlockEntity(matrixPos);
        IWirelessNode node = (IWirelessNode) level.getBlockEntity(nodePos);
        IWirelessGenerator generator = (IWirelessGenerator) level.getBlockEntity(generatorPos);
        matrix.getItems().set(MatrixBlockEntity.CORE_SLOT, new ItemStack(AcademyItems.MAT_CORE_0.get()));
        for (int slot = MatrixBlockEntity.PLATE_SLOT_0; slot <= MatrixBlockEntity.PLATE_SLOT_2; slot++)
            matrix.getItems().set(slot, new ItemStack(AcademyItems.CONSTRAINT_PLATE.get()));
        matrix.setInitialized(true);

        during(WirelessEvents.Create.class, EventContractGameTests::cancel, () -> helper.assertFalse(
                WirelessSystem.createNetwork(level, matrix, "events", ""), "a canceled Create was reported as successful"));
        helper.assertTrue(WirelessSystem.createNetwork(level, matrix, "events", ""), "a canceled Create still occupied the matrix");
        during(WirelessEvents.LinkNode.class, EventContractGameTests::cancel, () -> helper.assertFalse(
                WirelessSystem.linkNode(level, matrix, node, "") || WirelessSystem.getNetwork(level, node) != null,
                "a canceled LinkNode still linked the node"));
        helper.assertTrue(WirelessSystem.linkNode(level, matrix, node, ""), "the node could not be linked");
        during(WirelessEvents.LinkUser.class, EventContractGameTests::cancel, () -> helper.assertFalse(
                WirelessSystem.linkGenerator(level, node, generator, false, "")
                        || WirelessSystem.getUserConnection(level, generator) != null,
                "a canceled LinkUser still linked the generator"));
        helper.assertTrue(WirelessSystem.linkGenerator(level, node, generator, false, ""), "the generator could not be linked");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void terminalEventSeesTheInstalledTerminal(GameTestHelper helper) {
        try (var session = RecheckPlayers.connect(helper)) {
            ServerPlayer player = session.player();
            List<Boolean> installed = new ArrayList<>();
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AcademyItems.TERMINAL_INSTALLER.get()));
            during(TerminalEvents.Installed.class, event -> {
                if (event.player == player) installed.add(player.getData(AcademyAttachments.PLAYER_ABILITY).terminal().isInstalled());
            }, () -> {
                player.getMainHandItem().use(player.level(), player, InteractionHand.MAIN_HAND);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AcademyItems.TERMINAL_INSTALLER.get()));
                player.getMainHandItem().use(player.level(), player, InteractionHand.MAIN_HAND);
            });
            helper.assertValueEqual(installed, List.of(true), "Installed events");
        }
        helper.succeed();
    }

    private static void cancel(ICancellableEvent event) { event.setCanceled(true); }

    private static <T extends Event> void during(Class<T> type, Consumer<T> listener, Runnable action) {
        NeoForge.EVENT_BUS.addListener(type, listener);
        try {
            action.run();
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
    }
}
