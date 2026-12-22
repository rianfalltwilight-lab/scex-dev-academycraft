package com.mohistmc.academy.world.block;

import com.mohistmc.academy.energy.impl.WirelessSystem;
import com.mohistmc.academy.network.MatrixNodesPacket;
import com.mohistmc.academy.utils.LoadedChunks;
import com.mohistmc.academy.world.AcademyBlocks;
import com.mohistmc.academy.world.block.entity.MatrixBlockEntity;
import com.mohistmc.academy.world.menu.MatrixMenu;
import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** 放置由 MatrixBlockItem 一次完成：主方块和七个子方块都通过检查才算放下。 */
public class Matrix extends HorizontalMachineBlock {
    public static final MapCodec<Matrix> CODEC = simpleCodec(Matrix::new);

    public Matrix(Properties properties) {
        super(properties, "block.academy.matrix", MatrixMenu::new);
    }

    @Override
    public boolean hasAnalogOutputSignal(BlockState state) {
        return false;
    }

    @Override
    protected MapCodec<Matrix> codec() {
        return CODEC;
    }

    @Override
    protected void open(BlockState state, Level level, BlockPos pos, ServerPlayer player, @Nullable BlockEntity machine) {
        if (!(machine instanceof MatrixBlockEntity matrix)) return;
        if (level instanceof ServerLevel server && matrix.canManage(player)) {
            switch (WirelessSystem.reconcileMatrixNetwork(server, matrix)) {
                case RECOVERED -> tell(player, "message.academy.matrix.recovered_relink", ChatFormatting.GREEN);
                case NEEDS_REINITIALIZATION -> tell(player, "message.academy.matrix.data_missing", ChatFormatting.YELLOW);
                case RECOVERY_FAILED -> tell(player, "message.academy.matrix.recovery_rejected", ChatFormatting.RED);
                default -> {}
            }
        }
        player.openMenu(getMenuProvider(state, level, pos),
                buffer -> MatrixMenu.writeOpeningData(buffer, pos, matrix, player));
    }

    private static void tell(ServerPlayer player, String key, ChatFormatting color) {
        player.sendSystemMessage(Component.translatable(key).withStyle(color));
    }

    public static List<BlockPos> structurePositions(BlockPos pos, BlockState state) {
        Direction d = state.getValue(FACING).getOpposite();
        List<BlockPos> lower = switch (d) {
            case NORTH -> List.of(pos.south(), pos.east(), pos.east().south());
            case SOUTH -> List.of(pos.north(), pos.west(), pos.west().north());
            case WEST -> List.of(pos.east(), pos.north(), pos.north().east());
            case EAST -> List.of(pos.west(), pos.south(), pos.south().west());
            default -> List.of();
        };
        if (lower.isEmpty()) return lower;
        // AcademyCraft 1.0.7 BlockMatrix reserves the entire 2x2x2 logical
        // footprint: three peers beside the main at y=0 and all four cells at
        // y=1.  Reserving only the lower peers let blocks overlap the visible
        // upper half and made those parts impossible to interact with.
        return List.of(
                lower.get(0), lower.get(1), lower.get(2),
                pos.above(), lower.get(0).above(), lower.get(1).above(), lower.get(2).above());
    }

    public void createStructure(Level level, BlockPos pos, BlockState state) {
        BlockState sub = AcademyBlocks.MATRIX_SUB.get().defaultBlockState();
        for (BlockPos target : structurePositions(pos, state)) level.setBlock(target, sub, 19);
    }

    @Override
    public void destroy(LevelAccessor level, BlockPos pos, BlockState state) {
        MatrixNodesPacket.clearMatrix(pos);
        removeStructureParts(level, pos, state);
    }

    private static void removeStructureParts(LevelAccessor level, BlockPos pos, BlockState state) {
        for (BlockPos subPos : structurePositions(pos, state)) {
            if (LoadedChunks.contains(level, subPos) && level.getBlockState(subPos).getBlock() instanceof MatrixSubBlock) {
                level.destroyBlock(subPos, false);
            }
        }
    }

    private static boolean hasCompleteStructure(LevelAccessor level, BlockPos pos, BlockState state) {
        return structurePositions(pos, state).stream()
                .allMatch(part -> LoadedChunks.contains(level, part) && level.getBlockState(part).getBlock() instanceof MatrixSubBlock);
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos neighbor, boolean p_60514_) {
        if (!level.isClientSide && structurePositions(pos, state).contains(neighbor)
                && !(level.getBlockState(neighbor).getBlock() instanceof MatrixSubBlock)) {
            // Only a missing part owned by this main block invalidates this matrix.
            // Looking at the type of an arbitrary changed neighbour made adjacent
            // matrices recursively destroy one another.  Defer teardown one tick
            // so a placement transaction or a same-tick repair can finish first.
            level.scheduleTick(pos, this, 1);
        }
        super.neighborChanged(state, level, pos, block, neighbor, p_60514_);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!structurePositions(pos, state).stream().allMatch(part -> LoadedChunks.contains(level, part))) { level.scheduleTick(pos, this, 20); return; }
        if (!hasCompleteStructure(level, pos, state)) {
            // Structural invalidation is not a player loot path. Materialize the
            // recoverable main block explicitly, then let onRemove drop the four
            // installed components and tear down the network exactly once.
            Block.popResource(level, pos, new ItemStack(this));
            level.destroyBlock(pos, false);
        }
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MatrixBlockEntity(pos, state);
    }

    @Override
    protected void removed(BlockState state, ServerLevel level, BlockPos pos, @Nullable BlockEntity machine) {
        MatrixNodesPacket.clearMatrix(pos);
        removeStructureParts(level, pos, state);
    }
}
