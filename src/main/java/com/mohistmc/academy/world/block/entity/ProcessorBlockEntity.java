package com.mohistmc.academy.world.block.entity;

import com.mohistmc.academy.capability.EnergyItemHelper;
import com.mohistmc.academy.energy.api.block.IWirelessReceiver;
import com.mohistmc.academy.world.block.MachineComparator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** 加工机器（金属成型机、想象熔炉）的共同部分：蓄能、无线受电、从电池槽取电、存档。 */
public abstract class ProcessorBlockEntity extends AcademyContainerBlockEntity implements IWirelessReceiver {
    private double energy;

    protected ProcessorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        setItems(NonNullList.withSize(getContainerSize(), ItemStack.EMPTY));
    }

    public abstract double getMaxEnergy();

    @Override
    public int comparatorSignal() {
        return MachineComparator.signal(energy, getMaxEnergy());
    }

    public double getEnergy() {
        return energy;
    }

    @Override
    public double getRequiredEnergy() {
        return Math.max(0, getMaxEnergy() - energy);
    }

    @Override
    public double injectEnergy(double amt) {
        if (!Double.isFinite(amt) || amt <= 0) return amt;
        double accepted = Math.min(amt, getRequiredEnergy());
        if (accepted > 0) {
            energy += accepted;
            markMachineChanged();
        }
        return amt - accepted;
    }

    @Override
    public double pullEnergy(double amt) {
        if (!Double.isFinite(amt) || amt <= 0) return 0;
        double pulled = Math.min(amt, energy);
        if (pulled > 0) {
            energy -= pulled;
            markMachineChanged();
        }
        return pulled;
    }

    /** 配置调低上限后，已放置的机器丢掉多出来的能量。 */
    protected final void clampEnergy() {
        if (energy > getMaxEnergy()) {
            energy = getMaxEnergy();
            markMachineChanged();
        }
    }

    protected final void chargeFromBattery(int slot) {
        // 大多数机器的电池槽是空的，先看电池，免得每 tick 白读配置。
        ItemStack battery = getItems().get(slot);
        if (!EnergyItemHelper.isEnergyItem(battery)) return;
        int wanted = (int) Math.min(getRequiredEnergy(), getBandwidth());
        if (wanted > 0) injectEnergy(EnergyItemHelper.extractEnergy(battery, wanted, false));
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        if (tag.contains("energy")) {
            energy = MachineStateSanitizer.clampFinite((float) tag.getDouble("energy"), (float) getMaxEnergy());
        }
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        tag.putDouble("energy", energy);
    }
}
