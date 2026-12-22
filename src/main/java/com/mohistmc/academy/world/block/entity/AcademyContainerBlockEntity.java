package com.mohistmc.academy.world.block.entity;

import com.mohistmc.academy.energy.impl.SleepAware;
import com.mohistmc.academy.energy.impl.Sleeper;
import com.mohistmc.academy.utils.LoadedRaycast;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public abstract class AcademyContainerBlockEntity extends BlockEntity implements SleepAware {
    private NonNullList<ItemStack> items = NonNullList.withSize(0, ItemStack.EMPTY);
    /** 等着这台机器变化的无线网络和连接，通常最多两个。 */
    private final List<Sleeper> sleepers = new ArrayList<>(0);
    /** 上次通知比较器时的输出；-1 表示还没通知过，或者当时旁边的区块没加载。 */
    private int shownSignal = -1;
    private boolean comparatorsQueued;

    public AcademyContainerBlockEntity(BlockEntityType<?> p_155228_, BlockPos p_155229_, BlockState p_155230_) {
        super(p_155228_, p_155229_, p_155230_);
    }

    @Override
    public void loadAdditional(CompoundTag p_331149_, HolderLookup.Provider p_333170_) {
        super.loadAdditional(p_331149_, p_333170_);
        // Deserialization is not an inventory mutation and must not echo a
        // client update or dirty the chunk while it is being loaded.
        this.items = deserializeContentItems(p_331149_, p_333170_);
    }

    @Override
    public void saveAdditional(CompoundTag p_187471_, HolderLookup.Provider p_327783_) {
        super.saveAdditional(p_187471_, p_327783_);
        serializeContentItems(p_187471_, p_327783_);

    }

    public NonNullList<ItemStack> deserializeContentItems(CompoundTag tag, HolderLookup.Provider provider) {
        NonNullList<ItemStack> items = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
        CompoundTag contentItems = tag.getCompound("contentItems");
        for (int i = 0; i < getContainerSize(); i++) {
            if (contentItems.contains(String.valueOf(i))) {
                items.set(i, ItemStack.parse(provider, contentItems.getCompound(String.valueOf(i))).orElse(ItemStack.EMPTY));
            }
        }
        return items;
    }

    public void serializeContentItems(CompoundTag tag, HolderLookup.Provider provider) {
        CompoundTag contentItems = new CompoundTag();
        if (items.isEmpty()) {
            items = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
        }
        for (int i = 0; i < getContainerSize(); i++) {
            if (!items.get(i).isEmpty()) {
                contentItems.put(String.valueOf(i), items.get(i).save(provider));
            }
        }
        tag.put("contentItems", contentItems);
    }

    public NonNullList<ItemStack> getItems() {
        return this.items;
    }

    public void setItems(NonNullList<ItemStack> items) {
        this.items = items;
        setChanged();
    }

    public abstract int getContainerSize();

    /** 旁边的比较器读到的 0–15。蓄能的机器都要覆盖。 */
    public int comparatorSignal() {
        return 0;
    }

    @Override
    public void setChanged() {
        if (level instanceof ServerLevel server) shownSignal = comparatorsLoaded(server) ? comparatorSignal() : -1;
        super.setChanged(); // 原版在这里通知比较器
        wakeSleepers();
    }

    /** 方块被拆掉或者区块卸载。 */
    @Override
    public void setRemoved() {
        super.setRemoved();
        wakeSleepers();
    }

    @Override
    public void wakeOnChange(Sleeper sleeper) {
        if (!sleepers.contains(sleeper)) sleepers.add(sleeper);
    }

    private void wakeSleepers() {
        if (sleepers.isEmpty()) return;
        for (Sleeper sleeper : sleepers) sleeper.wake();
        sleepers.clear();
    }

    /**
     * 能量之类每 tick 都在变的状态变了。存盘时读的是当前值，所以区块标记一次“未保存”就够；
     * 比较器只在输出跳一格时才通知（{@link ComparatorUpdates}）。不能拖到卸载时再标记：原版先存盘，后调用卸载回调。
     */
    public void markMachineChanged() {
        wakeSleepers();
        if (!(level instanceof ServerLevel server)) return;
        var chunk = server.getChunkSource().getChunkNow(worldPosition.getX() >> 4, worldPosition.getZ() >> 4);
        if (chunk == null) return;
        if (!chunk.isUnsaved()) setChanged();
        else if (!comparatorsQueued && getBlockState().hasAnalogOutputSignal()) {
            comparatorsQueued = true;
            ComparatorUpdates.add(this);
        }
    }

    /** 由 {@link ComparatorUpdates} 在 tick 末尾调用。 */
    void updateComparators() {
        comparatorsQueued = false;
        if (isRemoved() || !(level instanceof ServerLevel server)) return;
        int signal = comparatorSignal();
        if (signal == shownSignal) return;
        boolean loaded = comparatorsLoaded(server);
        shownSignal = loaded ? signal : -1;
        if (loaded) server.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
    }

    /** 比较器可以隔着一个方块读。那边没加载时等下次变化再通知，不为它加载区块。 */
    private boolean comparatorsLoaded(ServerLevel server) {
        return LoadedRaycast.isAreaLoaded(server, new AABB(worldPosition).inflate(2));
    }

    /**
     * Drops a machine's live inventory exactly once on the logical server and
     * clears it before the block entity is removed.  Keeping this boundary in
     * the common container base avoids client-side ghost entities and prevents
     * a second removal callback from duplicating the same stacks.
     */
    public static void dropAndClearContents(Level level, BlockPos pos,
                                            AcademyContainerBlockEntity container) {
        if (level == null || level.isClientSide() || container == null) return;
        for (ItemStack stack : container.getItems()) {
            if (!stack.isEmpty()) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5,
                        pos.getZ() + 0.5, stack.copy());
            }
        }
        container.getItems().clear();
        container.setChanged();
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider p_329179_) {
        // Inventories belong to the native menu slot stream. Subclasses add
        // only the state required by world rendering to this tracking packet.
        return new CompoundTag();
    }


}
