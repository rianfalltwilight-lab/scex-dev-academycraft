package com.mohistmc.academy.world.block;

import com.mohistmc.academy.world.AcademyBlockEntities;
import com.mohistmc.academy.world.block.entity.MetalFomerBlockEntity;
import com.mohistmc.academy.world.menu.MetalFomerMenu;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public class MetalFomer extends HorizontalMachineBlock {
    public static final MapCodec<MetalFomer> CODEC = simpleCodec(MetalFomer::new);

    public MetalFomer(Properties properties) {
        super(properties, "container.academy.metal_former", MetalFomerMenu::new);
    }

    @Override
    protected MapCodec<MetalFomer> codec() {
        return CODEC;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MetalFomerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, AcademyBlockEntities.METAL_FORMER.get(), (tickLevel, pos, tickState, former) -> {
            if (tickLevel.isClientSide()) MachineClientTick.run(former);
            else former.serverTick();
        });
    }
}
