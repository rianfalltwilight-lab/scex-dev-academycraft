package com.mohistmc.academy.world.block.entity;

import com.mohistmc.academy.capability.IFEnergyStorage;
import com.mohistmc.academy.config.MachineConfig;
import com.mohistmc.academy.energy.api.block.IWirelessGenerator;
import com.mohistmc.academy.world.AcademyBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * 太阳能发电机 —— 实现 IWirelessGenerator 接口以向 IF 能源网络供电。
 * @author Mgazul
 */
public class SolarGenBlockEntity extends GeneratorBlockEntity implements IFEnergyStorage {

    // Legacy 1.0.7 values; live numbers come from machines.solarGen in the server config.
    public static final float STRONG_RATE = 3.0f;
    public static final float WEAK_RATE = 0.6f;
    public static final int MAX_STORAGE = 1000;

    private final SidedItems items = SidedItems.charging(this);

    public SolarGenBlockEntity(BlockPos pos, BlockState state) {
        super(AcademyBlockEntities.SOLAR_GEN.get(), pos, state);
    }

    public IItemHandler getHandlerForSide(Direction side) {
        return items.get(side);
    }

    @Override
    public int getContainerSize() {
        return 1;
    }

    public void serverTick() {
        if (level == null || level.isClientSide()) return;
        float before = storedEnergy;
        generate(switch (getStatus()) {
            case STRONG -> MachineConfig.SOLAR_DAY_RATE.get();
            case WEAK -> MachineConfig.SOLAR_RAIN_RATE.get();
            case STOPPED -> 0;
        });
        int charged = chargeSlot(0);
        if (before != storedEnergy || charged > 0) markMachineChanged();
    }

    @Override
    public int getMaxEnergyStored() {
        return MachineConfig.SOLAR_BUFFER.get();
    }

    @Override
    public double getBandwidth() {
        return MachineConfig.SOLAR_BANDWIDTH.get(); // 1.0.7 IFConstants.LATENCY_MK2 = 100
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        // The fractional value is authoritative; accept the old integer key
        // only when loading a save without it.
        if (!tag.contains("storedEnergy") && tag.contains("if_energy")) {
            storedEnergy = Math.clamp(tag.getInt("if_energy"), 0, getMaxEnergyStored());
        }
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        serializeEnergy(tag);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        CompoundTag tag = super.getUpdateTag(provider);
        tag.putFloat("storedEnergy", storedEnergy);
        return tag;
    }

    public enum SolarStatus { STRONG, STOPPED, WEAK }

    public SolarStatus getStatus() {
        if (level == null) return SolarStatus.STOPPED;
        long time = level.getDayTime() % 24000;
        if (time < 0 || time > 12500 || !level.canSeeSky(worldPosition.above())) return SolarStatus.STOPPED;
        if (level.isRaining() || level.isThundering()) return SolarStatus.WEAK;
        return SolarStatus.STRONG;
    }
}
