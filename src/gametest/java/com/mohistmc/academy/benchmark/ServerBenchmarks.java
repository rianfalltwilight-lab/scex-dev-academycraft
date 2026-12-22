package com.mohistmc.academy.benchmark;

import com.mohistmc.academy.energy.impl.WiWorldData;
import com.mohistmc.academy.energy.impl.WirelessSystem;
import com.mohistmc.academy.skill.AbilityCategory;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.PlayerAbilityDataCodec;
import com.mohistmc.academy.skill.Skill;
import com.mohistmc.academy.skill.SkillRegistry;
import com.mohistmc.academy.skill.ability.electromaster.OreScanner;
import com.mohistmc.academy.world.AcademyBlocks;
import com.mohistmc.academy.world.AcademyItems;
import com.mohistmc.academy.world.block.entity.ComparatorUpdates;
import com.mohistmc.academy.world.block.entity.MatrixBlockEntity;
import com.mohistmc.academy.world.block.entity.MetalFomerBlockEntity;
import com.mohistmc.academy.world.block.entity.NodeBlockEntity;
import com.mohistmc.academy.world.block.entity.SolarGenBlockEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 服务端热点路径，用 {@code ./gradlew runServerBenchmark} 运行。使用独立的命名空间，
 * 不会混入平时的 GameTest。模拟玩家没有网络通道，所以发包的开销不在测量范围内。
 */
@GameTestHolder(ServerBenchmarks.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class ServerBenchmarks {
    static final String NAMESPACE = "academy_bench";
    private static final int PLAYERS = 20;

    private ServerBenchmarks() {}

    @GameTest(template = "empty", batch = "bench_players", timeoutTicks = 4000)
    public static void players(GameTestHelper helper) {
        List<ServerPlayer> players = new ArrayList<>();
        for (int i = 0; i < PLAYERS; i++) {
            ServerPlayer player = learned(helper, AbilityCategory.VECMANIP);
            player.setGameMode(GameType.SURVIVAL);
            players.add(player);
        }
        Bench.report(PLAYERS + " idle level 5 players: PlayerTickEvent.Post", Bench.measure(4000, 2000, () -> {
            for (ServerPlayer player : players) {
                player.tickCount++;
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            }
        }));
        PlayerAbilityData data = players.getFirst().getData(AcademyAttachments.PLAYER_ABILITY);
        Bench.report("ability sync check, one player", Bench.measure(20_000, 20_000, () -> data.syncTo(players.getFirst())));
        Bench.report("ability save, one player", Bench.measure(20_000, 20_000, () -> PlayerAbilityDataCodec.save(data)));
        players.forEach(player -> player.server.getPlayerList().remove(player));
        helper.succeed();
    }

    /** 石头里掺 1% 矿石：每个区段都通过调色板检查，相当于在矿层里使用。 */
    @GameTest(template = "empty", batch = "bench_ores", timeoutTicks = 4000)
    public static void mineDetect(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = learned(helper, AbilityCategory.ELECTROMASTER);
        BlockPos centre = helper.absolutePos(BlockPos.ZERO).atY(100);
        Random random = new Random(3);
        BlockPos.betweenClosed(centre.offset(-29, -29, -29), centre.offset(29, 29, 29)).forEach(pos ->
                level.setBlock(pos, (random.nextInt(100) == 0 ? Blocks.IRON_ORE : Blocks.STONE).defaultBlockState(), 2));
        player.setPos(centre.getX(), centre.getY(), centre.getZ());
        Bench.report("mine_detect scan, 28 blocks, in ore-bearing stone",
                Bench.measure(100, 40, () -> OreScanner.scan(player, 28, true)));
        Bench.line("  ores found: " + OreScanner.scan(player, 28, true).size());
        player.setPos(centre.getX(), centre.getY() + 70, centre.getZ());
        Bench.report("mine_detect scan, 28 blocks, in open air",
                Bench.measure(400, 200, () -> OreScanner.scan(player, 28, true)));
        player.server.getPlayerList().remove(player);
        helper.succeed();
    }

    /** 40 个矩阵，每个矩阵 8 个节点，每个节点 4 台用电机器。 */
    @GameTest(template = "empty", batch = "bench_wireless", timeoutTicks = 4000)
    public static void wireless(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        int chunkX = origin.getX() >> 4, chunkZ = origin.getZ() >> 4;
        forceChunks(level, chunkX, chunkZ, true);
        helper.runAfterDelay(60, () -> {
            List<NodeBlockEntity> nodes = new ArrayList<>();
            List<MetalFomerBlockEntity> formers = new ArrayList<>();
            List<SolarGenBlockEntity> solars = new ArrayList<>();
            for (int m = 0; m < 40; m++) {
                BlockPos at = new BlockPos((chunkX << 4) + 12 + m % 8 * 14, 60, (chunkZ << 4) + 12 + m / 8 * 18);
                level.setBlock(at, AcademyBlocks.MATRIX.get().defaultBlockState(), 2);
                MatrixBlockEntity matrix = (MatrixBlockEntity) level.getBlockEntity(at);
                matrix.getItems().set(MatrixBlockEntity.CORE_SLOT, new ItemStack(AcademyItems.MAT_CORE_0.get()));
                for (int slot = MatrixBlockEntity.PLATE_SLOT_0; slot <= MatrixBlockEntity.PLATE_SLOT_2; slot++)
                    matrix.getItems().set(slot, new ItemStack(AcademyItems.CONSTRAINT_PLATE.get()));
                matrix.setInitialized(true);
                matrix.setSSID("bench" + m);
                WirelessSystem.createNetwork(level, matrix, "bench" + m, "");
                for (int n = 0; n < 8; n++) {
                    BlockPos nodeAt = at.offset(n % 4 * 3 - 4, 3 + n / 4 * 4, n % 2 * 3);
                    level.setBlock(nodeAt, AcademyBlocks.NODE_BASIC.get().defaultBlockState(), 2);
                    NodeBlockEntity node = (NodeBlockEntity) level.getBlockEntity(nodeAt);
                    if (WirelessSystem.linkNode(level, matrix, node, "")) nodes.add(node);
                    for (int r = 0; r < 4; r++) {
                        BlockPos receiverAt = nodeAt.offset(r % 2, 1 + r / 2, 0);
                        level.setBlock(receiverAt, AcademyBlocks.METAL_FORMER.get().defaultBlockState(), 2);
                        MetalFomerBlockEntity receiver = (MetalFomerBlockEntity) level.getBlockEntity(receiverAt);
                        if (WirelessSystem.linkReceiver(level, node, receiver, false, "")) formers.add(receiver);
                    }
                }
            }
            if (nodes.size() != 320 || formers.size() != 1280) {
                helper.fail("benchmark fixture linked " + nodes.size() + " nodes, " + formers.size() + " receivers");
                return;
            }
            WiWorldData wireless = WiWorldData.get(level);
            nodes.forEach(node -> node.setEnergy(0));
            Bench.report("wireless tick, 320 nodes / 1280 receivers, idle", Bench.measure(1500, 400, wireless::tick));
            Bench.report("node block entity ticks, 320 nodes, idle",
                    Bench.measure(1500, 400, () -> nodes.forEach(NodeBlockEntity::serverTick)));
            Random random = new Random(1);
            Bench.report("wireless tick, 320 nodes / 1280 receivers, charging", Bench.measure(600, 200, () -> {
                nodes.get(random.nextInt(nodes.size())).setEnergy(random.nextInt(15_000));
                wireless.tick();
                ComparatorUpdates.flush();
            }));
            Bench.report("machine ticks, 1280 metal formers, no input",
                    Bench.measure(600, 200, () -> formers.forEach(MetalFomerBlockEntity::serverTick)));
            // 全部充满之后的稳定状态：大基地绝大多数时间都是这样。
            for (int i = 0; i < 200; i++) {
                nodes.forEach(node -> node.setEnergy(node.getMaxEnergy()));
                formers.forEach(former -> former.injectEnergy(former.getRequiredEnergy()));
                wireless.tick();
            }
            Bench.report("wireless tick, 320 nodes / 1280 receivers, all full", Bench.measure(1500, 400, wireless::tick));
            // 每个节点一台太阳能，1280 台机器都在用电。
            for (NodeBlockEntity node : nodes) {
                node.setEnergy(node.getMaxEnergy() / 2);
                BlockPos solarAt = node.getBlockPos().offset(0, 0, 1);
                level.setBlock(solarAt, AcademyBlocks.SOLAR_GEN.get().defaultBlockState(), 2);
                SolarGenBlockEntity solar = (SolarGenBlockEntity) level.getBlockEntity(solarAt);
                if (WirelessSystem.linkGenerator(level, node, solar, false, "")) solars.add(solar);
            }
            if (solars.size() != 320) {
                helper.fail("benchmark fixture linked " + solars.size() + " generators");
                return;
            }
            Bench.report("wireless tick, 320 nodes / 320 generators / 1280 receivers, all working", Bench.measure(600, 200, () -> {
                solars.forEach(solar -> solar.setEnergy(50));
                formers.forEach(former -> former.pullEnergy(10));
                wireless.tick();
                ComparatorUpdates.flush();
            }));
            forceChunks(level, chunkX, chunkZ, false);
            helper.succeed();
        });
    }

    private static void forceChunks(ServerLevel level, int chunkX, int chunkZ, boolean forced) {
        for (int x = 0; x < 8; x++)
            for (int z = 0; z < 8; z++) level.setChunkForced(chunkX + x, chunkZ + z, forced);
    }

    @SuppressWarnings("removal")
    private static ServerPlayer learned(GameTestHelper helper, AbilityCategory category) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
        data.setCurrentAbility(category);
        data.setPlayerLevel(5);
        for (Skill skill : SkillRegistry.getSkillsByCategory(category)) {
            data.learnSkill(skill.getId());
            data.setProficiency(skill.getId(), .5F);
        }
        data.setAbilityActive(true);
        data.recoverAll();
        return player;
    }
}
