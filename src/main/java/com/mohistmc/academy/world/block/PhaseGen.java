package com.mohistmc.academy.world.block;

import com.mohistmc.academy.world.AcademyBlockEntities;
import com.mohistmc.academy.world.block.entity.PhaseGenBlockEntity;
import com.mohistmc.academy.world.menu.PhaseGenMenu;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.jetbrains.annotations.Nullable;

public class PhaseGen extends MachineBlock {
    public static final MapCodec<PhaseGen> CODEC = simpleCodec(PhaseGen::new);
    /** 液槽的五档贴图：round(4 × 液量 ÷ 容量)。 */
    private static final IntegerProperty WORKING = IntegerProperty.create("working", 0, 4);
    private static final BooleanProperty LIT = BooleanProperty.create("lit");

    public PhaseGen(Properties properties) {
        super(properties, "block.academy.phase_gen", PhaseGenMenu::new);
        registerDefaultState(stateDefinition.any().setValue(WORKING, 0).setValue(LIT, false));
    }

    @Override
    protected MapCodec<PhaseGen> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(WORKING, LIT);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PhaseGenBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return serverTicker(level, type, AcademyBlockEntities.PHASE_GEN.get(), machine -> {
            machine.tick();
            int frame = Math.clamp(Math.round(4.0f * machine.getFluidAmount() / Math.max(1, machine.getTankSize())), 0, 4);
            BlockState current = machine.getBlockState();
            BlockState wanted = current.setValue(LIT, machine.isWorking()).setValue(WORKING, frame);
            if (current != wanted) machine.getLevel().setBlock(machine.getBlockPos(), wanted, Block.UPDATE_ALL);
        });
    }
}
