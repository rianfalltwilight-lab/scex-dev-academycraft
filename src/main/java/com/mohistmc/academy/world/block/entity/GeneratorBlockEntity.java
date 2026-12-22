package com.mohistmc.academy.world.block.entity;

import com.mohistmc.academy.capability.EnergyItemHelper;
import com.mohistmc.academy.energy.api.block.IWirelessGenerator;
import com.mohistmc.academy.world.block.MachineComparator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 发电机的共同部分：蓄能、无线供电、给槽位里的物品充电、存档。
 *
 * <p>这里有 {@link com.mohistmc.academy.capability.IFEnergyStorage} 需要的全部方法，但是否实现那个接口由子类决定：
 * 实现了就表示能被直接充放电（例如电击使的充能技能）。</p>
 */
public abstract class GeneratorBlockEntity extends AcademyContainerBlockEntity implements IWirelessGenerator {
    protected float storedEnergy;

    protected GeneratorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        setItems(NonNullList.withSize(getContainerSize(), ItemStack.EMPTY));
    }

    public abstract int getMaxEnergyStored();

    @Override
    public int comparatorSignal() {
        return MachineComparator.signal(storedEnergy, getMaxEnergyStored());
    }

    public float getStoredEnergy() {
        return storedEnergy;
    }

    public int getEnergyStored() {
        return (int) storedEnergy;
    }

    public void setEnergy(int energy) {
        float bounded = Math.clamp(energy, 0, getMaxEnergyStored());
        if (storedEnergy == bounded) return;
        storedEnergy = bounded;
        markMachineChanged();
    }

    public int receiveEnergy(int amount, boolean simulate) {
        int accepted = Math.min(Math.max(0, amount), Math.max(0, (int) (getMaxEnergyStored() - storedEnergy)));
        if (!simulate && accepted > 0) {
            storedEnergy += accepted;
            markMachineChanged();
        }
        return accepted;
    }

    public int extractEnergy(int amount, boolean simulate) {
        int extracted = Math.min(Math.max(0, amount), (int) storedEnergy);
        if (!simulate && extracted > 0) {
            storedEnergy -= extracted;
            markMachineChanged();
        }
        return extracted;
    }

    @Override
    public double getProvidedEnergy(double req) {
        if (!Double.isFinite(req) || req <= 0) return 0;
        double give = Math.min(req, storedEnergy);
        storedEnergy -= (float) give;
        if (give > 0) markMachineChanged();
        return give;
    }

    /** 发出 {@code amount} 点能量，不超过上限；配置调低后多出来的也在这里去掉。 */
    protected final void generate(double amount) {
        int max = getMaxEnergyStored();
        storedEnergy = Math.min(max, Math.min(max, storedEnergy) + (float) amount);
    }

    /** 每 tick 用整数部分给槽位里的能量物品充电，返回充入的量。 */
    protected final int chargeSlot(int slot) {
        ItemStack stack = getItems().get(slot);
        if (!EnergyItemHelper.isEnergyItem(stack)) return 0;
        int available = Math.min((int) storedEnergy, (int) getBandwidth());
        if (available <= 0) return 0;
        int charged = EnergyItemHelper.receiveEnergy(stack, available, false);
        storedEnergy -= charged;
        return charged;
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        if (tag.contains("storedEnergy")) {
            storedEnergy = MachineStateSanitizer.clampFinite(tag.getFloat("storedEnergy"), getMaxEnergyStored());
        }
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        tag.putFloat("storedEnergy", storedEnergy);
    }
}
