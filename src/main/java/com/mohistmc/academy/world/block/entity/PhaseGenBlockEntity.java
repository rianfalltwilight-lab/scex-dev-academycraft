package com.mohistmc.academy.world.block.entity;

import com.mohistmc.academy.capability.EnergyItemHelper;
import com.mohistmc.academy.config.MachineConfig;
import com.mohistmc.academy.data.AcademyDataMaps;
import com.mohistmc.academy.energy.api.block.IWirelessGenerator;
import com.mohistmc.academy.world.AcademyBlockEntities;
import com.mohistmc.academy.world.AcademyFluids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * 虚相位能量发生机 —— 消耗 PhaseLiquid 单元产生 IF 能量,实现 IWirelessGenerator 向无线能源网络供电。
 * @author Mgazul
 */
public class PhaseGenBlockEntity extends GeneratorBlockEntity {

    public static final int TANK_SIZE = 8000;
    public static final int PER_UNIT = 1000;
    // Legacy 1.0.7 values; live numbers come from machines.phaseGen in the server config.
    public static final int CONSUME_PER_TICK = 100;
    public static final double GEN_PER_MB = 0.5;
    public static final double MAX_BANDWIDTH = 50; // 100 mB * .5 IF/mB
    public static final int MAX_STORAGE = 6000;

    private final SidedItems items = new SidedItems(
            itemView(new int[]{0}, true, false), itemView(new int[]{2}, true, false),
            itemView(new int[]{1, 2}, false, true), itemView(new int[]{0, 1, 2}, true, true));
    private final FluidTank tank = new FluidTank(TANK_SIZE,
            fs -> fs.getFluid() == AcademyFluids.PHASE_LIQUID.get()
                    || AcademyDataMaps.phaseGenFuel(fs.getFluid()) != null) {
        @Override protected void onContentsChanged() { markMachineChanged(); }
    };

    public PhaseGenBlockEntity(BlockPos pos, BlockState state) {
        super(AcademyBlockEntities.PHASE_GEN.get(), pos, state);
    }

    public IItemHandler getHandlerForSide(Direction side) {
        return items.get(side);
    }

    @Override
    public int getContainerSize() {
        return 3; // liquid input, empty container output, energy item
    }

    public void tick() {
        if (level == null || level.isClientSide) return;

        boolean changed = false;

        // TileGeneratorBase in 1.0.7 fills its 6000 IF buffer every server
        // tick, before the machine handles containers and charges its output
        // item.  Draining the tank only when NodeConn asked for energy left an
        // unbound generator permanently at 0 IF and made its battery slot a
        // no-op.
        int maxStorage = getMaxEnergyStored();
        if (storedEnergy > maxStorage) {
            storedEnergy = maxStorage;
            changed = true;
        }
        var customFuel = tank.isEmpty() ? null
                : AcademyDataMaps.phaseGenFuel(tank.getFluid().getFluid());
        double perMb = customFuel != null ? customFuel.energyPerMb() : MachineConfig.PHASE_ENERGY_PER_MB.get();
        int maxDrainCap = customFuel != null && customFuel.maxDrainPerTick().isPresent()
                ? customFuel.maxDrainPerTick().get() : MachineConfig.PHASE_MAX_DRAIN.get();
        double required = Math.max(0.0, maxStorage - storedEnergy);
        int maxDrain = perMb <= 0 ? 0
                : (int) Math.min(maxDrainCap, Math.floor(required / perMb));
        if (maxDrain > 0) {
            FluidStack drained = tank.drain(maxDrain,
                    IFluidHandler.FluidAction.EXECUTE);
            if (!drained.isEmpty()) {
                generate(drained.getAmount() * perMb);
                changed = true;
            }
        }

        if (PhaseFluidContainers.emptyOne(getItems(), 0, 1, tank)) changed = true;
        if (chargeSlot(2) > 0) changed = true;
        if (changed) markMachineChanged();
    }

    /** 直接调用时也不超过自己的带宽；无线网络本来就会再限制一次。 */
    @Override
    public double getProvidedEnergy(double req) {
        return Double.isFinite(req) ? super.getProvidedEnergy(Math.min(req, getBandwidth())) : 0;
    }

    @Override
    public int getMaxEnergyStored() {
        return MachineConfig.PHASE_BUFFER.get();
    }

    @Override
    public double getBandwidth() {
        return MachineConfig.PHASE_BANDWIDTH.get();
    }

    public int getFluidAmount() { return tank.getFluidAmount(); }
    public int getTankSize() { return TANK_SIZE; }
    public FluidTank getFluidTank() { return tank; }

    private IItemHandler itemView(int[] slots, boolean insert, boolean extract) {
        return new MachineAutomationItems(this, slots,
                (slot, stack) -> insert && (slot == 0 ? PhaseFluidContainers.isInput(stack)
                        : slot == 2 && EnergyItemHelper.isEnergyItem(stack)),
                (slot, stack) -> extract && (slot == 1 || slot == 2 && MachineAutomationItems.fullyCharged(stack)),
                () -> true);
    }

    /** 是否正在工作中 */
    public boolean isWorking() {
        return tank.getFluidAmount() > 0 && storedEnergy < getMaxEnergyStored();
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        if (tag.contains("tank")) {
            tank.readFromNBT(provider, tag.getCompound("tank"));
            FluidStack loaded = tank.getFluid();
            if (!loaded.isEmpty() && !tank.isFluidValid(loaded)) tank.setFluid(FluidStack.EMPTY);
            else if (loaded.getAmount() > TANK_SIZE) tank.setFluid(loaded.copyWithAmount(TANK_SIZE));
        }
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        tag.put("tank", tank.writeToNBT(provider, new CompoundTag()));
    }
}
