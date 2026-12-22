package com.mohistmc.academy.world.block;

import com.mohistmc.academy.energy.impl.WirelessSystem;
import com.mohistmc.academy.world.block.entity.AcademyContainerBlockEntity;
import com.mohistmc.academy.world.block.entity.OwnedMachine;
import io.netty.buffer.Unpooled;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * 机器方块的共同部分：比较器读能量、右键打开菜单、记下放置的人、拆除时断开无线并掉落物品。
 * 每种机器只写自己不同的地方。
 */
public abstract class MachineBlock extends BaseEntityBlock {
    /** 对应菜单类的 {@code (int, Inventory, FriendlyByteBuf)} 构造方法。 */
    @FunctionalInterface
    public interface MenuFactory {
        AbstractContainerMenu create(int windowId, Inventory inventory, FriendlyByteBuf opening);
    }

    /** 没有界面的机器。 */
    protected static final MenuFactory NO_MENU = (windowId, inventory, opening) -> null;

    private final String titleKey;
    private final MenuFactory menu;

    protected MachineBlock(Properties properties, String titleKey, MenuFactory menu) {
        super(properties);
        this.titleKey = titleKey;
        this.menu = menu;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    /** 比较器输出机器的蓄能比例。 */
    @Override
    public boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof AcademyContainerBlockEntity machine ? machine.comparatorSignal() : 0;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide() && placer instanceof Player player
                && level.getBlockEntity(pos) instanceof OwnedMachine machine) {
            machine.assignOwner(player);
        }
    }

    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
            BlockEntity machine = level.getBlockEntity(pos);
            if (machine instanceof OwnedMachine owned) owned.claimLegacyOwnerIfAbsent(serverPlayer);
            open(state, level, pos, serverPlayer, machine);
        }
        return InteractionResult.CONSUME;
    }

    /** 服务端右键之后做什么；默认打开菜单。开界面数据必须带上位置，否则客户端的菜单找不到机器。 */
    protected void open(BlockState state, Level level, BlockPos pos, ServerPlayer player, @Nullable BlockEntity machine) {
        player.openMenu(getMenuProvider(state, level, pos), pos);
    }

    @Nullable
    @Override
    public MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
        return menu == NO_MENU ? null : new SimpleMenuProvider((windowId, inventory, player) ->
                menu.create(windowId, inventory, new FriendlyByteBuf(Unpooled.buffer()).writeBlockPos(pos)),
                Component.translatable(titleKey));
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (state.is(newState.getBlock())) return;
        if (level instanceof ServerLevel server) {
            BlockEntity machine = level.getBlockEntity(pos);
            WirelessSystem.detachOnRemoval(server, machine);
            if (machine instanceof AcademyContainerBlockEntity container) {
                AcademyContainerBlockEntity.dropAndClearContents(level, pos, container);
            }
            removed(state, server, pos, machine);
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }

    /** 方块在服务端被拆掉时调用；无线已断开、物品已掉落，方块实体还在。 */
    protected void removed(BlockState state, ServerLevel level, BlockPos pos, @Nullable BlockEntity machine) {}

    /** 只在服务端运行的 tick。 */
    @Nullable
    protected static <T extends BlockEntity, M extends BlockEntity> BlockEntityTicker<T> serverTicker(
            Level level, BlockEntityType<T> actual, BlockEntityType<M> expected, Consumer<? super M> tick) {
        return level.isClientSide() ? null
                : createTickerHelper(actual, expected, (tickLevel, pos, state, machine) -> tick.accept(machine));
    }
}
