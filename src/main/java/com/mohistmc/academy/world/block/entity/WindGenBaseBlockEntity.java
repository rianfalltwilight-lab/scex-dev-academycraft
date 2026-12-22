package com.mohistmc.academy.world.block.entity;

import com.mohistmc.academy.capability.IFEnergyStorage;
import com.mohistmc.academy.config.MachineConfig;
import com.mohistmc.academy.world.AcademyBlockEntities;
import com.mohistmc.academy.world.block.WindGenBase;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;

public class WindGenBaseBlockEntity extends GeneratorBlockEntity implements IFEnergyStorage {
    private boolean structureComplete;
    private boolean middleComplete;
    private boolean working;
    private double generationRate;
    // Legacy 1.0.7 values; live numbers come from machines.windGen in the server config.
    public static final double MIN_GENERATION_RATE = 7.5;
    public static final double MAX_GENERATION_RATE = 15.0;
    public static final int MAX_STORAGE = 20000;

    private final SidedItems items = SidedItems.charging(this);

    public IItemHandler getProxyHandler(Direction side, BooleanSupplier validProxy) {
        return MachineAutomationItems.chargingSlot(this, side, validProxy);
    }

    public WindGenBaseBlockEntity(BlockPos pos, BlockState state) {
        super(AcademyBlockEntities.WINDGEN_BASE.get(), pos, state);
    }

    public IItemHandler getHandlerForSide(Direction side) {
        return items.get(side);
    }

    public void tick(boolean structureComplete, boolean middleComplete, boolean working, int mainY) {
        // The base ticker is registered on both logical sides.  Generation,
        // inventory charging and block-state mutation are server-authoritative;
        // letting the client run this method caused duplicate local energy,
        // desynchronised fan animation and (with some loaders) a client-side
        // block update loop.  Keep the cached structure flags for rendering,
        // but never mutate energy or send updates from the client.
        if (level == null || level.isClientSide()) {
            this.structureComplete = structureComplete;
            this.middleComplete = middleComplete;
            this.working = working;
            this.generationRate = working ? generationRate(mainY) : 0;
            return;
        }
        boolean stateChanged = this.structureComplete != structureComplete
                || this.middleComplete != middleComplete || this.working != working;
        this.structureComplete = structureComplete;
        this.middleComplete = middleComplete;
        this.working = working;
        this.generationRate = working ? generationRate(mainY) : 0;

        // Keep the authoritative runtime state in the block state as well as
        // the BE cache.  Without this, the base always rendered the disabled
        // model even while it was generating power.
        if (level != null && !level.isClientSide()
                && getBlockState().hasProperty(WindGenBase.ENABLE)
                && getBlockState().getValue(WindGenBase.ENABLE) != structureComplete) {
            level.setBlock(worldPosition, getBlockState().setValue(WindGenBase.ENABLE, structureComplete), Block.UPDATE_CLIENTS);
        }

        float oldEnergy = storedEnergy;
        generate(Double.isFinite(generationRate) ? generationRate : 0);
        // 无论结构是否有效，都尝试用存储池中的整数能量给能源单元充能
        int charged = chargeSlot(0);

        // A battery can change while generation keeps the buffer unchanged.
        if (oldEnergy != storedEnergy || charged > 0 || stateChanged) markMachineChanged();
        // Energy is synchronized by the open menu's ContainerData. Only the
        // world-visible turbine status needs a block-entity broadcast.
        if (stateChanged) {
            level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** 1.0.7: 7.5 IF/t at Y<=70 rising linearly to 15 IF/t at Y>=160 (machines.windGen.*). */
    private static double generationRate(int mainY) {
        return MachineConfig.windRate(mainY);
    }

    @Override
    public int getMaxEnergyStored() {
        return MachineConfig.WIND_BUFFER.get();
    }

    @Override
    public int getContainerSize() {
        return 1;
    }

    public boolean isValidMiddle() {
        return middleComplete;
    }

    public boolean isValidMain() {
        return structureComplete;
    }

    public boolean isWorking() { return working; }
    public double getGenerationRate() { return generationRate; }

    @Override
    public double getBandwidth() {
        return MachineConfig.WIND_BANDWIDTH.get(); // 1.0.7 IFConstants.LATENCY_MK3 = 300
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        CompoundTag tag = super.getUpdateTag(provider);
        tag.putFloat("storedEnergy", storedEnergy);
        putStructureState(tag);
        return tag;
    }

    private void putStructureState(CompoundTag tag) {
        tag.putBoolean("structureComplete", structureComplete);
        tag.putBoolean("middleComplete", middleComplete);
        tag.putBoolean("working", working);
        tag.putDouble("generationRate", generationRate);
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        structureComplete = tag.getBoolean("structureComplete");
        middleComplete = tag.getBoolean("middleComplete");
        working = tag.getBoolean("working");
        double loadedRate = tag.getDouble("generationRate");
        generationRate = Double.isFinite(loadedRate)
                ? Math.clamp(loadedRate, 0.0, Math.max(MachineConfig.WIND_MIN_RATE.get(), MachineConfig.WIND_MAX_RATE.get())) : 0.0;
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        putStructureState(tag);
    }
}
