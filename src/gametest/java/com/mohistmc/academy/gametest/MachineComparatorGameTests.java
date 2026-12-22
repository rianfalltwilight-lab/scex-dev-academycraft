package com.mohistmc.academy.gametest;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.world.AcademyBlocks;
import com.mohistmc.academy.world.block.entity.AbilityInterfererBlockEntity;
import com.mohistmc.academy.world.block.entity.AcademyContainerBlockEntity;
import com.mohistmc.academy.world.block.entity.ComparatorUpdates;
import com.mohistmc.academy.world.block.entity.DevMachineBlockEntity;
import com.mohistmc.academy.world.block.entity.MetalFomerBlockEntity;
import com.mohistmc.academy.world.block.entity.NodeBlockEntity;
import com.mohistmc.academy.world.block.entity.PhaseGenBlockEntity;
import java.util.Random;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 机器的能量变化后，旁边的比较器马上跟着变，不管区块是不是刚存过盘。 */
@GameTestHolder(AcademyCraft.MODID)
@PrefixGameTestTemplate(false)
public final class MachineComparatorGameTests {
    private static final int ROUNDS = 40, ROUND_TICKS = 5;

    private MachineComparatorGameTests() {}

    @GameTest(template = "empty", timeoutTicks = ROUNDS * ROUND_TICKS + 40)
    public static void nodeComparatorsFollowEnergy(GameTestHelper helper) {
        follow(helper, AcademyBlocks.NODE_BASIC.get(), NodeBlockEntity.class,
                (node, share) -> node.setEnergy(node.getMaxEnergy() * share));
    }

    @GameTest(template = "empty", timeoutTicks = ROUNDS * ROUND_TICKS + 40)
    public static void processorComparatorsFollowEnergy(GameTestHelper helper) {
        follow(helper, AcademyBlocks.METAL_FORMER.get(), MetalFomerBlockEntity.class, (former, share) -> {
            former.pullEnergy(former.getEnergy());
            former.injectEnergy(former.getMaxEnergy() * share);
        });
    }

    @GameTest(template = "empty", timeoutTicks = ROUNDS * ROUND_TICKS + 40)
    public static void generatorComparatorsFollowEnergy(GameTestHelper helper) {
        follow(helper, AcademyBlocks.PHASE_GEN.get(), PhaseGenBlockEntity.class,
                (generator, share) -> generator.setEnergy((int) (generator.getMaxEnergyStored() * share)));
    }

    @GameTest(template = "empty", timeoutTicks = ROUNDS * ROUND_TICKS + 40)
    public static void interfererComparatorsFollowEnergy(GameTestHelper helper) {
        follow(helper, AcademyBlocks.ABILITY_INTERFERER.get(), AbilityInterfererBlockEntity.class,
                (interferer, share) -> interferer.setEnergy((int) (interferer.getMaxEnergyStored() * share)));
    }

    @GameTest(template = "empty", timeoutTicks = ROUNDS * ROUND_TICKS + 40)
    public static void developerComparatorsFollowEnergy(GameTestHelper helper) {
        follow(helper, AcademyBlocks.DEV_NORMAL.get(), DevMachineBlockEntity.class,
                (developer, share) -> developer.setEnergy((int) (developer.getMaxEnergyStored() * share)));
    }

    /** 机器在区块边缘，比较器隔着石头在邻区块：没加载时不为它加载，加载后下一次变化就通知。 */
    @GameTest(template = "empty")
    public static void unloadedComparatorsAreNotLoadedButCatchUp(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos near = new ChunkPos(new ChunkPos(helper.absolutePos(BlockPos.ZERO)).x + 300, 300);
        ChunkPos far = new ChunkPos(near.x + 1, near.z);
        level.getChunk(near.x, near.z);
        BlockPos pos = near.getBlockAt(14, 60, 8), comparator = pos.east(2);
        int quiet = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        level.setBlock(pos, AcademyBlocks.NODE_BASIC.get().defaultBlockState(), quiet);
        level.setBlock(pos.east(), Blocks.STONE.defaultBlockState(), quiet);
        NodeBlockEntity node = (NodeBlockEntity) level.getBlockEntity(pos);
        level.getChunkAt(pos).setUnsaved(true);
        helper.assertTrue(level.getChunkSource().getChunkNow(far.x, far.z) == null, "the neighbour chunk must start unloaded");
        for (int step = 1; step <= 10; step++) {
            node.setEnergy(node.getMaxEnergy() * step / 10);
            ComparatorUpdates.flush(); // 相当于过了一 tick；真等的话这两个区块就卸载了
        }
        helper.assertTrue(level.getChunkSource().getChunkNow(far.x, far.z) == null, "a comparator check loaded the neighbour chunk");

        level.getChunk(far.x, far.z);
        level.setBlock(comparator.below(), Blocks.STONE.defaultBlockState(), quiet);
        level.setBlock(comparator, Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, Direction.WEST), quiet);
        node.setEnergy(node.getMaxEnergy() - 1);
        ComparatorUpdates.flush();
        helper.assertTrue(level.getBlockTicks().hasScheduledTick(comparator, Blocks.COMPARATOR), "the comparator was not told after its chunk loaded");
        helper.succeed();
    }

    private static <T extends AcademyContainerBlockEntity> void follow(
            GameTestHelper helper, Block block, Class<T> type, BiConsumer<T, Double> setShare) {
        BlockPos pos = new BlockPos(3, 2, 2);
        helper.setBlock(pos, block);
        BlockPos beside = pos.west(), stone = pos.north(), behindStone = stone.north();
        comparator(helper, beside, Direction.EAST);
        helper.setBlock(stone, Blocks.STONE);
        comparator(helper, behindStone, Direction.SOUTH);

        Random random = new Random(7);
        for (int round = 0; round < ROUNDS; round++) {
            int now = round;
            helper.runAfterDelay(1 + (long) round * ROUND_TICKS, () -> {
                T machine = type.cast(helper.getBlockEntity(pos));
                if (now > 0) check(helper, machine, now, beside, behindStone);
                // 大多数时候区块里已经有没存盘的改动，偶尔刚存过。
                helper.getLevel().getChunkAt(machine.getBlockPos()).setUnsaved(random.nextInt(4) != 0);
                if (random.nextInt(4) == 0) machine.setItems(machine.getItems());
                // 只用五档，经常变回之前的值；同一刻里先变到别处再变到最终值，也不能停在中间。
                if (random.nextBoolean()) setShare.accept(machine, random.nextInt(5) / 4.0);
                setShare.accept(machine, random.nextInt(5) / 4.0);
                if (random.nextInt(4) == 0) machine.setItems(machine.getItems());
            });
        }
        helper.runAfterDelay(1 + (long) ROUNDS * ROUND_TICKS, () -> {
            check(helper, type.cast(helper.getBlockEntity(pos)), ROUNDS, beside, behindStone);
            helper.succeed();
        });
    }

    private static void comparator(GameTestHelper helper, BlockPos pos, Direction input) {
        helper.setBlock(pos.below(), Blocks.STONE);
        helper.setBlock(pos, Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, input));
    }

    private static void check(GameTestHelper helper, AcademyContainerBlockEntity machine, int round, BlockPos... comparators) {
        int wanted = machine.getBlockState().getAnalogOutputSignal(helper.getLevel(), machine.getBlockPos());
        for (BlockPos pos : comparators) {
            int shown = ((ComparatorBlockEntity) helper.getBlockEntity(pos)).getOutputSignal();
            if (shown != wanted) throw new GameTestAssertException(
                    "round " + round + ": comparator at " + pos.toShortString() + " shows " + shown + ", machine gives " + wanted);
        }
    }
}
