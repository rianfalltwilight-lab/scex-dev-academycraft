package com.mohistmc.academy.world.block;

import com.mohistmc.academy.utils.LoadedChunks;
import com.mohistmc.academy.world.AcademyBlockEntities;
import com.mohistmc.academy.world.block.entity.WindGenMainBlockEntity;
import com.mohistmc.academy.world.menu.WindGenMainMenu;
import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public class WindGenMain extends HorizontalMachineBlock {
    public static final MapCodec<WindGenMain> CODEC = simpleCodec(WindGenMain::new);

    public WindGenMain(Properties properties) {
        super(properties, "block.academy.windgen_main", WindGenMainMenu::new);
    }

    @Override
    public boolean hasAnalogOutputSignal(BlockState state) {
        return false;
    }

    /**
     * The 1.0.7 wind head is a three-block multiblock.  The centre owns the
     * inventory/menu and the two blocks on its facing axis are interaction
     * proxies.  They are structural parts, not an installed-fan flag.
     */
    public static List<BlockPos> proxyPositions(BlockPos main, BlockState state) {
        Direction facing = state.getValue(FACING);
        return List.of(main.relative(facing), main.relative(facing.getOpposite()));
    }

    public static boolean hasCompleteProxySet(Level level, BlockPos main, BlockState state) {
        Direction facing = state.getValue(FACING);
        return proxyPositions(main, state).stream()
                .allMatch(pos -> LoadedChunks.contains(level, pos) && level.getBlockState(pos).getBlock() instanceof WindGenFan
                        && level.getBlockState(pos).getValue(WindGenFan.FACING) == facing);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WindGenMainBlockEntity(pos, state);
    }

    @Override
    protected MapCodec<WindGenMain> codec() {
        return CODEC;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return serverTicker(level, type, AcademyBlockEntities.WINDGEN_MAIN.get(), machine ->
                machine.refreshIfDue(machine.getLevel(), machine.getBlockPos(), machine.getBlockState().getValue(FACING)));
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                BlockPos neighbor, boolean movedByPiston) {
        if (!level.isClientSide && proxyPositions(pos, state).stream().allMatch(part -> LoadedChunks.contains(level, part))
                && !hasCompleteProxySet(level, pos, state)) {
            // Defer one tick: the transactional item places the centre before
            // its two proxies, so an immediate check would tear down a valid
            // placement halfway through its transaction.
            level.scheduleTick(pos, this, 1);
        }
        super.neighborChanged(state, level, pos, block, neighbor, movedByPiston);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!proxyPositions(pos, state).stream().allMatch(part -> LoadedChunks.contains(level, part))) { level.scheduleTick(pos, this, 20); return; }
        if (!hasCompleteProxySet(level, pos, state)) {
            Block.popResource(level, pos, new ItemStack(this));
            level.destroyBlock(pos, false);
        }
    }

    @Override
    protected void removed(BlockState state, ServerLevel level, BlockPos pos, @Nullable BlockEntity machine) {
        for (BlockPos proxy : proxyPositions(pos, state)) {
            if (LoadedChunks.contains(level, proxy) && level.getBlockState(proxy).getBlock() instanceof WindGenFan) {
                level.destroyBlock(proxy, false);
            }
        }
    }
}
