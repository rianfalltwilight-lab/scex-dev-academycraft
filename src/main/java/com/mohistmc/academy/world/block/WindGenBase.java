package com.mohistmc.academy.world.block;

import com.mohistmc.academy.world.block.entity.WindGenBaseBlockEntity;
import com.mohistmc.academy.world.block.entity.WindGenMainBlockEntity;
import com.mohistmc.academy.world.menu.WindGenBaseMenu;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.jetbrains.annotations.Nullable;

public class WindGenBase extends HorizontalMachineBlock {
    public static final MapCodec<WindGenBase> CODEC = simpleCodec(WindGenBase::new);
    /** AcademyCraft 1.0.7 WindGenerator.MIN_PILLARS / MAX_PILLARS. */
    public static final int MIN_PILLARS = 8;
    public static final int MAX_PILLARS = 40;
    /** Runtime structure state used by the block model and synced to clients. */
    public static final BooleanProperty ENABLE = BooleanProperty.create("enable");

    public WindGenBase(Properties properties) {
        super(properties, "block.academy.windgen_base", WindGenBaseMenu::new);
        registerDefaultState(defaultBlockState().setValue(ENABLE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ENABLE);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WindGenBaseBlockEntity(pos, state);
    }

    @Override
    protected MapCodec<WindGenBase> codec() {
        return CODEC;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level p_153212_, BlockState p_153213_, BlockEntityType<T> p_153214_) {
        return (level, pos, p_155255_, p_155256_) -> {
            int mainHeight = 0;
            int mainY = pos.getY() + 2;
            boolean middleComplete = false;
            boolean structureComplete = false;
            boolean working = false;
            // The two-block base occupies y and y+1.  Pillars start at y+2,
            // and the legacy turbine accepts exactly 8..40 of them.  Stop as
            // soon as the maximum is exceeded instead of scanning a tall
            // pillar column every tick.
            for (int i = 2; i <= MAX_PILLARS + 2; i++) {
                BlockPos scanPos = pos.above(i);
                Block block = level.getBlockState(scanPos).getBlock();
                if (block instanceof WindGenPillar) {
                    mainHeight++;
                    middleComplete = mainHeight >= MIN_PILLARS;
                    if (mainHeight > MAX_PILLARS) break;
                    continue;
                } else if (block instanceof WindGenMain) {
                    mainY = scanPos.getY();
                    if (mainHeight >= MIN_PILLARS && mainHeight <= MAX_PILLARS) {
                        BlockEntity mainEntity = level.getBlockEntity(scanPos);
                        if (mainEntity instanceof WindGenMainBlockEntity wind) {
                            working = wind.refreshIfDue(level, scanPos,
                                    level.getBlockState(scanPos).getValue(WindGenMain.FACING));
                            structureComplete = wind.isStructureComplete();
                        }
                    }
                    break;
                }
                break;
            }

            BlockEntity entity = level.getBlockEntity(pos);
            if (entity instanceof WindGenBaseBlockEntity blockEntity) {
                blockEntity.tick(structureComplete, middleComplete, working, mainY);
            }
        };
    }

    @Override
    public void destroy(LevelAccessor level, BlockPos pos, BlockState state) {
        BlockPos subPos = pos.above();
        if (level.getBlockState(subPos).getBlock() instanceof WindGenBaseSubBlock) {
            level.destroyBlock(subPos, false);
        }
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos neighbor, boolean p_60514_) {
        if (!level.isClientSide && neighbor.equals(pos.above())
                && !(level.getBlockState(neighbor).getBlock() instanceof WindGenBaseSubBlock)) {
            Block.popResource(level, pos, new ItemStack(this));
            level.destroyBlock(pos, false);
        }
        super.neighborChanged(state, level, pos, block, neighbor, p_60514_);
    }

    /** 上半格也要一起拆；整个结构由 WindGenBaseBlockItem 一次放好，这里不负责放置。 */
    @Override
    protected void removed(BlockState state, ServerLevel level, BlockPos pos, @Nullable BlockEntity machine) {
        if (level.getBlockState(pos.above()).getBlock() instanceof WindGenBaseSubBlock) level.destroyBlock(pos.above(), false);
    }
}
