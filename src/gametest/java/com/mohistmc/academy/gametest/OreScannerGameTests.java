package com.mohistmc.academy.gametest;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.network.MineDetectResultPacket.Entry;
import com.mohistmc.academy.skill.ability.electromaster.ElectromasterRules;
import com.mohistmc.academy.skill.ability.electromaster.OreScanner;
import com.mohistmc.academy.world.AcademyBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 用最直接的逐格查找对照 {@link OreScanner} 的结果。 */
@GameTestHolder(AcademyCraft.MODID)
@PrefixGameTestTemplate(false)
public final class OreScannerGameTests {
    private static final int RESULT_LIMIT = 8400;

    private OreScannerGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void scanMatchesPlainBlockByBlockSearch(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockState[] palette = {Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                Blocks.IRON_BLOCK.defaultBlockState(), Blocks.COAL_ORE.defaultBlockState(),
                Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState(), Blocks.NETHER_QUARTZ_ORE.defaultBlockState(),
                Blocks.OBSIDIAN.defaultBlockState(), AcademyBlocks.CRYSTAL_ORE.get().defaultBlockState()};
        BlockPos centre = helper.absolutePos(new BlockPos(24, 8, 24));
        Random random = new Random(7);
        BlockPos.betweenClosed(centre.offset(-12, -6, -12), centre.offset(12, 6, 12)).forEach(pos ->
                level.setBlock(pos, palette[random.nextInt(palette.length)], 2));
        ServerPlayer player = player(helper);
        try {
            // 非整数坐标：球形范围以玩家的精确位置为中心。
            player.setPos(centre.getX() + .3, centre.getY() + .7, centre.getZ() - .4);
            for (float range : new float[] {3.5F, 11}) {
                for (boolean advanced : new boolean[] {false, true}) {
                    List<Entry> expected = plainSearch(level, player, range, advanced);
                    if (expected.isEmpty() || !expected.equals(OreScanner.scan(player, range, advanced))) {
                        helper.fail("scan differs from a plain search at range " + range + ", advanced " + advanced);
                        return;
                    }
                }
            }
        } finally {
            player.server.getPlayerList().remove(player);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void scanStopsAtTheLegacyResultLimit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos centre = helper.absolutePos(new BlockPos(24, 14, 24));
        BlockPos.betweenClosed(centre.offset(-13, -13, -13), centre.offset(13, 13, 13)).forEach(pos ->
                level.setBlock(pos, Blocks.IRON_ORE.defaultBlockState(), 2));
        ServerPlayer player = player(helper);
        try {
            player.setPos(centre.getX(), centre.getY(), centre.getZ());
            List<Entry> all = plainSearch(level, player, 13, false), found = OreScanner.scan(player, 13, false);
            if (all.size() <= RESULT_LIMIT || !found.equals(all.subList(0, RESULT_LIMIT))) {
                helper.fail("expected the first " + RESULT_LIMIT + " of " + all.size() + " ores, got " + found.size());
                return;
            }
        } finally {
            player.server.getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static List<Entry> plainSearch(ServerLevel level, ServerPlayer player, float range, boolean advanced) {
        List<Entry> found = new ArrayList<>();
        BlockPos at = player.blockPosition();
        int reach = (int) range + 2;
        for (int x = at.getX() - reach; x <= at.getX() + reach; x++)
            for (int y = at.getY() - reach; y <= at.getY() + reach; y++)
                for (int z = at.getZ() - reach; z <= at.getZ() + reach; z++) {
                    if (player.position().distanceToSqr(x, y, z) > range * range) continue;
                    BlockState state = level.getBlockState(new BlockPos(x, y, z));
                    if (OreScanner.isOre(state)) found.add(new Entry(new BlockPos(x, y, z), !advanced ? 0
                            : ElectromasterRules.mineDetectColorLevel(state.is(BlockTags.INCORRECT_FOR_WOODEN_TOOL),
                                    state.is(BlockTags.INCORRECT_FOR_STONE_TOOL))));
                }
        return found;
    }

    @SuppressWarnings("removal")
    private static ServerPlayer player(GameTestHelper helper) {
        return helper.makeMockServerPlayerInLevel();
    }
}
