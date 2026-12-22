package com.mohistmc.academy.world.block;

import com.mohistmc.academy.world.block.entity.NodeBlockEntity;
import com.mohistmc.academy.world.menu.NodeMenu;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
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

/** 无线节点；三种等级共用这个类。 */
public class NodeBlock extends HorizontalMachineBlock {
    /** 侧面显示的电量，四分之一一格。 */
    public static final IntegerProperty WORKING = IntegerProperty.create("working", 0, 4);
    /** 是否连上了矩阵网络。 */
    public static final BooleanProperty CONNECTED = BooleanProperty.create("connected");

    private final NodeType type;

    public NodeBlock(NodeType type, Properties properties) {
        super(properties, type.titleKey, (windowId, inventory, opening) -> new NodeMenu(type, windowId, inventory, opening));
        this.type = type;
        registerDefaultState(defaultBlockState().setValue(CONNECTED, false).setValue(WORKING, 0));
    }

    public NodeType type() {
        return type;
    }

    @Override
    protected MapCodec<NodeBlock> codec() {
        return simpleCodec(properties -> new NodeBlock(type, properties));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(WORKING, CONNECTED);
    }

    @Override
    protected void open(BlockState state, Level level, BlockPos pos, ServerPlayer player, @Nullable BlockEntity machine) {
        if (machine instanceof NodeBlockEntity node) {
            player.openMenu(getMenuProvider(state, level, pos),
                    buffer -> NodeMenu.writeOpeningData(buffer, pos, node, player));
        }
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new NodeBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual) {
        return serverTicker(level, actual, type.blockEntityType(), NodeBlockEntity::serverTick);
    }
}
