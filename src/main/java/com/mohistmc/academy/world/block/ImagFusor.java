package com.mohistmc.academy.world.block;

import com.mohistmc.academy.world.AcademyBlockEntities;
import com.mohistmc.academy.world.block.entity.ImagFusorBlockEntity;
import com.mohistmc.academy.world.menu.ImagFusorMenu;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.jetbrains.annotations.Nullable;

public class ImagFusor extends HorizontalMachineBlock {
    public static final MapCodec<ImagFusor> CODEC = simpleCodec(ImagFusor::new);
    /** 0 是停机，1–4 是工作动画的四帧。 */
    private static final IntegerProperty WORKING = IntegerProperty.create("working", 0, 4);
    /** 原版每 400 毫秒换一帧。 */
    private static final long FRAME_TICKS = 8;

    public ImagFusor(Properties properties) {
        super(properties, "container.academy.imag_fusor", ImagFusorMenu::new);
        registerDefaultState(defaultBlockState().setValue(WORKING, 0));
    }

    @Override
    protected MapCodec<ImagFusor> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(WORKING);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ImagFusorBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, AcademyBlockEntities.IMAG_FUSOR.get(), (tickLevel, pos, tickState, fusor) -> {
            if (tickLevel.isClientSide()) {
                MachineClientTick.run(fusor);
                return;
            }
            fusor.tick();
            int frame = fusor.isWorking() ? 1 + (int) (tickLevel.getGameTime() / FRAME_TICKS % 4) : 0;
            BlockState current = fusor.getBlockState();
            if (current.getValue(WORKING) != frame) {
                tickLevel.setBlock(pos, current.setValue(WORKING, frame), Block.UPDATE_ALL);
            }
        });
    }

    public static boolean isWorkingState(BlockState state) {
        return state != null && state.getBlock() instanceof ImagFusor && state.getValue(WORKING) > 0;
    }
}
