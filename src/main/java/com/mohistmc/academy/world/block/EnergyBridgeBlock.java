package com.mohistmc.academy.world.block;

import com.mohistmc.academy.world.block.entity.EnergyBridgeOutputBlockEntity;
import com.mohistmc.academy.world.menu.EnergyBridgeMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Shared interaction shell for the two 1.0.7 RF energy bridges. */
public abstract class EnergyBridgeBlock extends MachineBlock {
    protected EnergyBridgeBlock(Properties properties, String translationKey) {
        super(properties, translationKey, EnergyBridgeMenu::new);
    }

    @Override
    public boolean hasAnalogOutputSignal(BlockState state) {
        return false;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : (tickLevel, pos, tickState, entity) -> {
            if (entity instanceof EnergyBridgeOutputBlockEntity output) output.serverTick();
        };
    }
}
