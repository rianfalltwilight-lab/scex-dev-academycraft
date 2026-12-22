package com.mohistmc.academy.world;

import com.mohistmc.academy.capability.AcademyEnergyItemStorage;
import com.mohistmc.academy.capability.IFEnergyStorage;
import com.mohistmc.academy.capability.MachineEnergyViews;
import com.mohistmc.academy.energy.api.block.IWirelessReceiver;
import com.mohistmc.academy.utils.LoadedChunks;
import com.mohistmc.academy.world.block.DevMachineSubBlock;
import com.mohistmc.academy.world.block.entity.DevMachineSubBlockEntity;
import com.mohistmc.academy.world.block.entity.WindGenBaseBlockEntity;
import com.mohistmc.academy.world.block.entity.WindGenBaseSubBlockEntity;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

/** 机器对管道、漏斗和信息显示模组开放的物品、液体和能量接口。 */
public final class MachineCapabilities {
    private MachineCapabilities() {}

    public static void register(RegisterCapabilitiesEvent event) {
        registerItems(event);
        registerFluids(event);
        registerEnergy(event);
    }

    private static void registerItems(RegisterCapabilitiesEvent event) {
        var items = Capabilities.ItemHandler.BLOCK;
        event.registerBlockEntity(items, AcademyBlockEntities.METAL_FORMER.get(), (be, side) -> be.getHandlerForSide(side));
        event.registerBlockEntity(items, AcademyBlockEntities.IMAG_FUSOR.get(), (be, side) -> be.getHandlerForSide(side));
        event.registerBlockEntity(items, AcademyBlockEntities.PHASE_GEN.get(), (be, side) -> be.getHandlerForSide(side));
        event.registerBlockEntity(items, AcademyBlockEntities.SOLAR_GEN.get(), (be, side) -> be.getHandlerForSide(side));
        event.registerBlockEntity(items, AcademyBlockEntities.WINDGEN_BASE.get(), (be, side) -> be.getHandlerForSide(side));
        event.registerBlockEntity(items, AcademyBlockEntities.WIND_GEN_BASE_SUB.get(), MachineCapabilities::itemsOfWindBase);
    }

    private static void registerFluids(RegisterCapabilitiesEvent event) {
        var fluids = Capabilities.FluidHandler.BLOCK;
        event.registerBlockEntity(fluids, AcademyBlockEntities.PHASE_GEN.get(), (be, side) -> be.getFluidTank());
        event.registerBlockEntity(fluids, AcademyBlockEntities.IMAG_FUSOR.get(), (be, side) -> be.getFluidTank());
    }

    /**
     * Expose IF through the standard NeoForge energy capability so Jade and
     * automation mods see the same authoritative value as our machine GUI.
     * Each face is limited to the machine's IF bandwidth per tick; consumers only receive and
     * generators only give (the old unlimited two-way view let pipes drain developers).
     */
    private static void registerEnergy(RegisterCapabilitiesEvent event) {
        event.registerItem(Capabilities.EnergyStorage.ITEM,
                (stack, context) -> new AcademyEnergyItemStorage(stack),
                AcademyItems.ENERGY_UNIT.get(), AcademyItems.DEVELOPER_PORTABLE.get(),
                AcademyItems.RAY_TWISTER.get(), AcademyItems.ENERGY_UNIT_GROUP.get(),
                AcademyItems.ELECTRICALIBUR.get(), AcademyItems.AVALON.get(),
                AcademyItems.LASOR_GUN.get(), AcademyItems.AIR_JET.get(),
                AcademyItems.TELEPORTER_DEVICE.get(), AcademyItems.DROP_ITEM_MAGNET.get(),
                AcademyItems.IMAG_HELMET.get(), AcademyItems.IMAG_CHESTPLATE.get(),
                AcademyItems.IMAG_LEGGINGS.get(), AcademyItems.IMAG_BOOTS.get());

        var energy = Capabilities.EnergyStorage.BLOCK;
        for (var node : List.of(AcademyBlockEntities.NODE_BASIC, AcademyBlockEntities.NODE_STANDARD, AcademyBlockEntities.NODE_ADVANCED)) {
            event.registerBlockEntity(energy, node.get(), (be, side) -> MachineEnergyViews.node(be));
        }
        for (var developer : List.of(AcademyBlockEntities.DEV_NORMAL, AcademyBlockEntities.DEV_ADVANCED)) {
            event.registerBlockEntity(energy, developer.get(), (be, side) -> MachineEnergyViews.consumer(be, be, be::getBandwidth));
        }
        for (var part : List.of(AcademyBlockEntities.DEV_NORMAL_SUB, AcademyBlockEntities.DEV_ADVANCED_SUB)) {
            event.registerBlockEntity(energy, part.get(), (be, side) -> energyOfDeveloper(be));
        }
        event.registerBlockEntity(energy, AcademyBlockEntities.ABILITY_INTERFERER.get(),
                (be, side) -> MachineEnergyViews.consumer(be, be, be::getBandwidth));
        event.registerBlockEntity(energy, AcademyBlockEntities.IMAG_FUSOR.get(),
                (be, side) -> MachineEnergyViews.receiver(be, be::getEnergy, be::getMaxEnergy));
        event.registerBlockEntity(energy, AcademyBlockEntities.METAL_FORMER.get(),
                (be, side) -> MachineEnergyViews.receiver(be, be::getEnergy, be::getMaxEnergy));
        event.registerBlockEntity(energy, AcademyBlockEntities.SOLAR_GEN.get(),
                (be, side) -> MachineEnergyViews.generator(be, be, be::getBandwidth, () -> true));
        event.registerBlockEntity(energy, AcademyBlockEntities.WINDGEN_BASE.get(),
                (be, side) -> MachineEnergyViews.generator(be, be, be::getBandwidth, () -> true));
        event.registerBlockEntity(energy, AcademyBlockEntities.WIND_GEN_BASE_SUB.get(), (be, side) -> energyOfWindBase(be));
        event.registerBlockEntity(energy, AcademyBlockEntities.PHASE_GEN.get(),
                (be, side) -> MachineEnergyViews.source(be, be::getStoredEnergy, be::getMaxEnergyStored));
        event.registerBlockEntity(energy, AcademyBlockEntities.RF_INPUT.get(), (be, side) -> be.externalEnergy());
        event.registerBlockEntity(energy, AcademyBlockEntities.RF_OUTPUT.get(), (be, side) -> be.externalEnergy());
    }

    /** 开发机的任何一格都通向主方块；结构变了就失效。 */
    @Nullable
    private static IEnergyStorage energyOfDeveloper(DevMachineSubBlockEntity part) {
        BlockEntity main = developerOf(part);
        if (!(main instanceof IFEnergyStorage energy) || !(main instanceof IWirelessReceiver receiver)) return null;
        return MachineEnergyViews.consumer(main, energy, receiver::getBandwidth,
                () -> !part.isRemoved() && developerOf(part) == main);
    }

    @Nullable
    private static BlockEntity developerOf(DevMachineSubBlockEntity part) {
        Level level = part.getLevel();
        return level == null ? null : DevMachineSubBlock.validatedMainForProxy(
                level, part.getBlockPos(), part.getBlockState().getBlock(), part);
    }

    /**
     * A wind base is two blocks tall in 1.0.7.  Expose the lower block's one
     * authoritative store when Jade or automation queries the visible upper
     * proxy, instead of presenting two unrelated machines (or no energy at
     * all) depending on the face being looked at.
     */
    @Nullable
    private static IEnergyStorage energyOfWindBase(WindGenBaseSubBlockEntity upper) {
        WindGenBaseBlockEntity base = windBaseOf(upper);
        return base == null ? null : MachineEnergyViews.generator(base, base, base::getBandwidth, () -> windBaseOf(upper) == base);
    }

    @Nullable
    private static IItemHandler itemsOfWindBase(WindGenBaseSubBlockEntity upper, Direction side) {
        WindGenBaseBlockEntity base = windBaseOf(upper);
        return base == null ? null : base.getProxyHandler(side, () -> windBaseOf(upper) == base);
    }

    @Nullable
    private static WindGenBaseBlockEntity windBaseOf(WindGenBaseSubBlockEntity upper) {
        Level level = upper.getLevel();
        if (upper.isRemoved() || level == null) return null;
        BlockPos below = upper.getBlockPos().below();
        return LoadedChunks.contains(level, below)
                && level.getBlockEntity(below) instanceof WindGenBaseBlockEntity base ? base : null;
    }
}
