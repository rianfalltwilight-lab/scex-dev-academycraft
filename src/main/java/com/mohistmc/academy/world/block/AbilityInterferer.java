package com.mohistmc.academy.world.block;

import com.mohistmc.academy.world.AcademyBlockEntities;
import com.mohistmc.academy.world.block.entity.AbilityInterfererBlockEntity;
import com.mohistmc.academy.world.menu.AbilityInterfererMenu;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.jetbrains.annotations.Nullable;

public final class AbilityInterferer extends MachineBlock {
    public static final MapCodec<AbilityInterferer> CODEC = simpleCodec(AbilityInterferer::new);
    public static final IntegerProperty STATUS = IntegerProperty.create("status", 0, 1);

    public AbilityInterferer(Properties properties) {
        super(properties, "container.academy.ability_interferer", AbilityInterfererMenu::new);
        registerDefaultState(stateDefinition.any().setValue(STATUS, 0));
    }

    @Override
    protected MapCodec<AbilityInterferer> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(STATUS);
    }

    @Override
    protected void open(BlockState state, Level level, BlockPos pos, ServerPlayer player, @Nullable BlockEntity machine) {
        if (machine instanceof AbilityInterfererBlockEntity interferer && !interferer.canManage(player)) {
            player.sendSystemMessage(Component.translatable("message.academy.interferer.owner_only"));
            return;
        }
        super.open(state, level, pos, player, machine);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AbilityInterfererBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return serverTicker(level, type, AcademyBlockEntities.ABILITY_INTERFERER.get(), AbilityInterfererBlockEntity::serverTick);
    }
}
