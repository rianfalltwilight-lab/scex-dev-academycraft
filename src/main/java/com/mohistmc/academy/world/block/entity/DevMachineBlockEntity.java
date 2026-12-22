package com.mohistmc.academy.world.block.entity;

import com.mohistmc.academy.capability.IFEnergyStorage;
import com.mohistmc.academy.config.MachineConfig;
import com.mohistmc.academy.data.DevMachineType;
import com.mohistmc.academy.energy.api.block.IWirelessReceiver;
import com.mohistmc.academy.world.AcademyBlockEntities;
import com.mohistmc.academy.world.block.DevMachineBlock;
import com.mohistmc.academy.world.block.IDevStructure;
import com.mohistmc.academy.world.block.MachineComparator;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 能力开发机方块实体 —— 接收 IF 能量；普通和高级共用。
 * @author Mgazul
 */
public class DevMachineBlockEntity extends AcademyContainerBlockEntity
        implements IFEnergyStorage, IDevStructure, IWirelessReceiver {

    /** AcademyCraft 1.0.7 的容量；带宽见 {@link #getBandwidth()}。 */
    public static final int NORMAL_MAX_ENERGY = 50_000;
    public static final int ADVANCED_MAX_ENERGY = 200_000;

    private final DevMachineType devType;
    private int energy = 0;
    private UUID structureId;

    /** 等级由方块决定；状态不是开发机方块时会抛出异常，读档时原版会记录并跳过。 */
    public DevMachineBlockEntity(BlockPos pos, BlockState state) {
        super(typeOf(state) == DevMachineType.ADVANCED ? AcademyBlockEntities.DEV_ADVANCED.get()
                : AcademyBlockEntities.DEV_NORMAL.get(), pos, state);
        devType = typeOf(state);
        setItems(NonNullList.withSize(getContainerSize(), ItemStack.EMPTY));
    }

    private static DevMachineType typeOf(BlockState state) {
        return ((DevMachineBlock) state.getBlock()).type();
    }

    public DevMachineType type() {
        return devType;
    }

    /** 按当前平衡档换算后的容量。 */
    public static int maxEnergy(DevMachineType type) {
        return MachineConfig.scale(type == DevMachineType.ADVANCED ? ADVANCED_MAX_ENERGY : NORMAL_MAX_ENERGY,
                MachineConfig.Scale.STORAGE);
    }

    /** 只有高级机有两个旧版留下的槽位，见 {@link #returnLegacyStagingItems}。 */
    @Override
    public int getContainerSize() {
        return devType == DevMachineType.ADVANCED ? 2 : 0;
    }

    /**
     * One-time, lossless migration for the experimental 0.0.10 machine slots.
     * AcademyCraft 1.0.7 reads reset materials from the player's hand and main
     * inventory, so new interactions never write these slots again.
     */
    public boolean returnLegacyStagingItems(ServerPlayer player) {
        boolean movedAny = false;
        for (int slot = 0; slot < getItems().size(); slot++) {
            ItemStack stored = getItems().get(slot);
            if (stored.isEmpty()) continue;
            ItemStack moving = stored.copy();
            getItems().set(slot, ItemStack.EMPTY);
            player.getInventory().add(moving);
            if (!moving.isEmpty() && level != null) {
                Block.popResource(level, worldPosition, moving);
            }
            movedAny = true;
        }
        if (movedAny) {
            setChanged();
            player.sendSystemMessage(Component.translatable(
                    "message.academy.developer.legacy_items_returned")
                    .withStyle(ChatFormatting.YELLOW));
        }
        return movedAny;
    }

    @Override
    public UUID getStructureId() {
        return structureId;
    }

    @Override
    public void setStructureId(UUID structureId) {
        this.structureId = structureId;
        setChanged();
    }

    @Override
    public int getEnergyStored() {
        return energy;
    }

    @Override
    public int comparatorSignal() {
        return MachineComparator.signal(energy, getMaxEnergyStored());
    }

    @Override
    public int getMaxEnergyStored() {
        return maxEnergy(devType);
    }

    @Override
    public void setEnergy(int energy) {
        int bounded = Math.clamp(energy, 0, getMaxEnergyStored());
        if (this.energy == bounded) return;
        this.energy = bounded;
        markMachineChanged(); // Open menus already use incremental ContainerData.
    }

    @Override
    public double getRequiredEnergy() {
        return energy < getMaxEnergyStored() ? Math.min(getBandwidth(), getMaxEnergyStored() - energy) : 0;
    }

    @Override
    public double injectEnergy(double amt) {
        if (!Double.isFinite(amt) || amt <= 0) return amt;
        int accepted = (int) Math.floor(Math.min(amt, getMaxEnergyStored() - energy));
        if (accepted > 0) setEnergy(energy + accepted);
        return amt - accepted;
    }

    @Override
    public double pullEnergy(double amt) {
        return 0;
    }

    @Override
    public double getBandwidth() {
        return MachineConfig.scale(devType == DevMachineType.ADVANCED ? 300 : 100, MachineConfig.Scale.BANDWIDTH);
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        if (tag.contains("energy")) {
            this.energy = Math.clamp(tag.getInt("energy"), 0, getMaxEnergyStored());
        }
        if (tag.contains("structureId")) {
            this.structureId = IDevStructure.parseStructureId(tag.getString("structureId"));
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        CompoundTag tag = super.getUpdateTag(provider);
        tag.putInt("energy", energy);
        return tag;
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        tag.putInt("energy", energy);
        if (structureId != null) {
            tag.putString("structureId", structureId.toString());
        }
    }

    /** 加载后检查一次结构。 */
    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide()) level.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }
}
