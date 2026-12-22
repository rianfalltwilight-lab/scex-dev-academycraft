package com.mohistmc.academy.world.menu;

import com.mohistmc.academy.crafting.AcademyRecipeTypes;
import com.mohistmc.academy.world.AcademyMenus;
import com.mohistmc.academy.world.block.entity.ImagFusorBlockEntity;
import com.mohistmc.academy.world.block.entity.PhaseFluidContainers;
import java.util.function.IntSupplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;

public class ImagFusorMenu extends AcademyMenu {
    private final IntSupplier fluidAmount;
    private final IntSupplier maxFluid;
    private final IntSupplier processingTime;
    private final IntSupplier processingDuration;
    private final IntSupplier energy;
    private final IntSupplier maxEnergy;
    private final IntSupplier recipePhaseLiquid;

    public ImagFusorMenu(int windowId, Inventory inv, FriendlyByteBuf data) {
        super(AcademyMenus.IMAG_FUSOR_MENU.get(), windowId, inv, data, true);
        var machine = machine(ImagFusorBlockEntity.class);
        fluidAmount = synced(machine, ImagFusorBlockEntity::getFluidAmount);
        maxFluid = synced(machine, ImagFusorBlockEntity::getMaxFluid);
        processingTime = synced(machine, ImagFusorBlockEntity::getProcessingTime);
        processingDuration = synced(machine, ImagFusorBlockEntity::getProcessingDuration);
        energy = synced(machine, be -> whole(be.getEnergy()));
        maxEnergy = synced(machine, be -> whole(be.getMaxEnergy()));
        recipePhaseLiquid = synced(machine, ImagFusorBlockEntity::getCurrentRecipePhaseLiquid);

        addInputSlot(ImagFusorBlockEntity.FLUID_INPUT_SLOT, 15, 10, PhaseFluidContainers::isInput);
        addOutputSlot(ImagFusorBlockEntity.EMPTY_UNIT_SLOT, 145, 10);
        // Accept ingredient kinds before the player has assembled the full recipe count.
        // The machine's processing recipe remains responsible for quantity checks.
        addInputSlot(ImagFusorBlockEntity.INPUT_SLOT, 15, 49, item -> inv.player.level().getRecipeManager()
                .getAllRecipesFor(AcademyRecipeTypes.IMAG_FUSOR.get()).stream()
                .anyMatch(holder -> holder.value().input().test(item)));
        addOutputSlot(ImagFusorBlockEntity.OUTPUT_SLOT, 145, 49);
        addBatterySlot(ImagFusorBlockEntity.ENERGY_INPUT_SLOT, 44, 80);
    }

    public int getFluidAmount() { return Math.max(0, fluidAmount.getAsInt()); }
    public int getMaxFluid() { return Math.max(1, maxFluid.getAsInt()); }
    public int getProcessingTime() { return Math.max(0, processingTime.getAsInt()); }
    public int getProcessingDuration() { return Math.max(1, processingDuration.getAsInt()); }
    public int getEnergy() { return Math.max(0, energy.getAsInt()); }
    public int getMaxEnergy() { return Math.max(1, maxEnergy.getAsInt()); }
    public int getCurrentRecipePhaseLiquid() { return Math.max(0, recipePhaseLiquid.getAsInt()); }
}
