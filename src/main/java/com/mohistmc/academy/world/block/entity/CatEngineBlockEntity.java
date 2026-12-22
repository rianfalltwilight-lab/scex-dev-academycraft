package com.mohistmc.academy.world.block.entity;

import com.mohistmc.academy.config.MachineConfig;
import com.mohistmc.academy.energy.api.block.IWirelessGenerator;
import com.mohistmc.academy.energy.impl.WiWorldData;
import com.mohistmc.academy.world.AcademyBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 风力猫引擎 —— 实现 IWirelessGenerator 向无线能源网络供电。
 * @author Mgazul
 */
public class CatEngineBlockEntity extends GeneratorBlockEntity {

    /** Transient client animation; the renderer only interpolates this tick-owned state. */
    private double previousSpinDegrees;
    private double spinDegrees;
    public boolean enable = false;

    /** AcademyCraft 1.0.7 TileCatEngine: buffer 2000, bandwidth 200, generation 500/t (machines.catEngine). */
    public static final int MAX_STORAGE = 2000;
    public static final double BANDWIDTH = 200;
    public static final double MAX_GENERATION = 500;

    private double thisTickGeneration;
    private boolean linked;
    private double lastSyncedGeneration;
    private long lastGenerationSyncTick = Long.MIN_VALUE;

    public CatEngineBlockEntity(BlockPos pos, BlockState state) {
        super(AcademyBlockEntities.CAT_ENGINE.get(), pos, state);
    }

    @Override public int getContainerSize() { return 0; }

    @Override
    public int getMaxEnergyStored() {
        return MachineConfig.CAT_BUFFER.get();
    }

    public static void tickAnim(Level level, BlockPos blockPos, BlockState blockState, CatEngineBlockEntity e) {
        e.previousSpinDegrees = e.spinDegrees;
        // Upstream: elapsed milliseconds * actual generation * .01 degrees.
        e.spinDegrees += e.thisTickGeneration * .5;
        if (e.spinDegrees >= 360) {
            double turns = Math.floor(e.spinDegrees / 360) * 360;
            e.spinDegrees -= turns;
            e.previousSpinDegrees -= turns;
        }
    }

    public float interpolatedSpinDegrees(float partialTick) {
        return (float) (previousSpinDegrees + (spinDegrees - previousSpinDegrees)
                * Math.clamp(partialTick, 0, 1));
    }

    /** Fill the legacy finite buffer; wireless transfer happens later in the server tick. */
    public void tick(Level level, BlockPos pos, BlockState state) {
        if (level.isClientSide) return;
        float before = storedEnergy;
        thisTickGeneration = Math.min(Math.max(0, getMaxEnergyStored() - storedEnergy), MachineConfig.CAT_GENERATION.get());
        generate(thisTickGeneration);

        boolean nowLinked = linked;
        if (level instanceof ServerLevel server
                && (lastGenerationSyncTick == Long.MIN_VALUE || (level.getGameTime() % 10) == 0)) {
            WiWorldData data = WiWorldData.getNonCreate(server);
            nowLinked = data != null && data.getNodeConnection(this) != null;
        }
        boolean runtimeChanged = linked != nowLinked || enable != (thisTickGeneration > 0);
        linked = nowLinked;
        enable = thisTickGeneration > 0;
        if (before != storedEnergy || runtimeChanged) markMachineChanged();

        boolean generationSyncDue = thisTickGeneration != lastSyncedGeneration
                && (lastGenerationSyncTick == Long.MIN_VALUE
                    || level.getGameTime() - lastGenerationSyncTick >= 10);
        if (runtimeChanged || generationSyncDue) {
            lastSyncedGeneration = thisTickGeneration;
            lastGenerationSyncTick = level.getGameTime();
            level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public double getBandwidth() {
        return MachineConfig.CAT_BANDWIDTH.get();
    }

    public double getThisTickGeneration() { return thisTickGeneration; }
    public boolean isLinked() { return linked; }

    public void setLinkedForSync(boolean value) {
        if (linked == value) return;
        linked = value;
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(),
                    Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        if (tag.contains("thisTickGeneration")) {
            double loaded = tag.getDouble("thisTickGeneration");
            thisTickGeneration = Double.isFinite(loaded) ? Math.clamp(loaded, 0, MachineConfig.CAT_GENERATION.get()) : 0;
        }
        if (tag.contains("linked")) linked = tag.getBoolean("linked");
        if (tag.contains("enable")) enable = tag.getBoolean("enable");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        CompoundTag tag = super.getUpdateTag(provider);
        tag.putFloat("storedEnergy", storedEnergy);
        tag.putDouble("thisTickGeneration", thisTickGeneration);
        tag.putBoolean("linked", linked);
        tag.putBoolean("enable", enable);
        return tag;
    }
}
