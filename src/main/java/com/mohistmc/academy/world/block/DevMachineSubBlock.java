package com.mohistmc.academy.world.block;

import com.mohistmc.academy.data.DevMachineType;
import com.mohistmc.academy.utils.LoadedChunks;
import com.mohistmc.academy.world.block.entity.DevMachineSubBlockEntity;
import com.mojang.serialization.MapCodec;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

/** 开发机除主方块以外的部分；所有操作都转给主方块。 */
public class DevMachineSubBlock extends BaseEntityBlock implements IDevMachine {
    private final DevMachineType type;

    public DevMachineSubBlock(DevMachineType type, Properties properties) {
        super(properties);
        this.type = type;
    }

    public DevMachineType type() {
        return type;
    }

    @Override
    public String getDescriptionId() {
        return DevMachineBlock.titleKey(type);
    }

    @Override
    protected MapCodec<DevMachineSubBlock> codec() {
        return simpleCodec(properties -> new DevMachineSubBlock(type, properties));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DevMachineSubBlockEntity(pos, state);
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        BlockPos mainPos = findMainBlock((Level) level, pos);
        if (mainPos != null) {
            Item item = level.getBlockState(mainPos).getBlock().asItem();
            if (item != Items.AIR) {
                return new ItemStack(item);
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                                       boolean willHarvest, FluidState fluid) {
        if (!level.isClientSide) {
            BlockPos mainPos = findMainBlock(level, pos);
            if (mainPos != null) {
                level.destroyBlock(mainPos, !player.getAbilities().instabuild, player);
                return false;
            }
        }
        return super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (!level.isClientSide() && !newState.is(state.getBlock())) {
            BlockPos mainPos = findMainBlock(level, pos, state.getBlock());
            if (mainPos != null) {
                BlockState mainState = level.getBlockState(mainPos);
                // A non-player removal has no vanilla loot path. Drop exactly
                // one main-machine item, then let the main block's onRemove own
                // proxy and inventory cleanup.  findMainBlock has already
                // proven that this exact proxy belongs to this oriented main.
                Item mainItem = mainState.getBlock().asItem();
                if (mainItem != Items.AIR) {
                    Block.popResource(level, mainPos, new ItemStack(mainItem));
                }
                level.destroyBlock(mainPos, false);
            }
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }

    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        BlockPos mainPos = findMainBlock(level, pos);
        if (mainPos != null) {
            BlockState mainState = level.getBlockState(mainPos);
            if (mainState.getBlock() instanceof DevMachineBlock base) {
                return base.useWithoutItem(mainState, level, mainPos, player, hitResult);
            }
        }
        return InteractionResult.PASS;
    }

    @Nullable
    private BlockPos findMainBlock(Level level, BlockPos subPos) {
        return findMainBlock(level, subPos, level.getBlockState(subPos).getBlock());
    }

    /**
     * Never trust only the persisted UUID/mainPos pair.  Structure blocks can
     * be copied by admin/world-edit tools and old/corrupt NBT can contain an
     * arbitrary mainPos.  Requiring the same tier and exact rotated footprint
     * prevents one proxy from opening or destroying an unrelated developer.
     */
    @Nullable
    private BlockPos findMainBlock(Level level, BlockPos subPos, Block expectedSubBlock) {
        BlockEntity be = level.getBlockEntity(subPos);
        if (!(be instanceof IDevSubStructure sub)) return null;
        BlockEntity main = validatedMainForProxy(level, subPos, expectedSubBlock, sub);
        return main == null ? null : main.getBlockPos();
    }

    /** Shared by proxy interaction/removal and the NeoForge energy capability. */
    @Nullable
    public static BlockEntity validatedMainForProxy(Level level, BlockPos subPos,
                                                     Block expectedSubBlock, IDevSubStructure sub) {
        if (level == null || subPos == null || expectedSubBlock == null || sub == null) return null;
        BlockPos mainPos = sub.getMainPos();
        if (mainPos == null || !LoadedChunks.contains(level, mainPos)
                || Math.abs(mainPos.getX() - subPos.getX()) > 2
                || Math.abs(mainPos.getY() - subPos.getY()) > 2
                || Math.abs(mainPos.getZ() - subPos.getZ()) > 2) return null;
        BlockState mainState = level.getBlockState(mainPos);
        if (!(mainState.getBlock() instanceof DevMachineBlock base)
                || base.getStructureSubBlock() != expectedSubBlock) return null;
        Direction direction = mainState.getValue(DevMachineBlock.FACING).getOpposite();
        boolean exactProxy = base.getRotatedSubBlocks(direction).stream()
                .map(offset -> mainPos.offset(offset.dx(), offset.dy(), offset.dz()))
                .anyMatch(subPos::equals);
        if (!exactProxy) return null;
        BlockEntity mainBe = level.getBlockEntity(mainPos);
        if (!(mainBe instanceof IDevStructure main)) return null;
        UUID subId = sub.getStructureId();
        return subId != null && subId.equals(main.getStructureId()) ? mainBe : null;
    }
    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos,
                     RandomSource random) {
        if (level.getBlockEntity(pos) instanceof IDevSubStructure sub) {
            BlockPos main = sub.getMainPos();
            if (main != null && Math.abs(main.getX() - pos.getX()) <= 2
                    && Math.abs(main.getY() - pos.getY()) <= 2 && Math.abs(main.getZ() - pos.getZ()) <= 2
                    && !LoadedChunks.contains(level, main)) {
                level.scheduleTick(pos, this, 20); return;
            }
            if (validatedMainForProxy(level, pos, this, sub) != null) return;
        }
        level.destroyBlock(pos, false);
    }
}
