package com.mohistmc.academy.world.menu;

import com.mohistmc.academy.world.AcademyMenus;
import com.mohistmc.academy.world.block.entity.PhaseFluidContainers;
import com.mohistmc.academy.world.block.entity.PhaseGenBlockEntity;
import java.util.function.IntSupplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;

public class PhaseGenMenu extends AcademyMenu {
    private final IntSupplier fluidAmount;
    private final IntSupplier tankSize;
    private final IntSupplier energy;
    private final IntSupplier maxEnergy;

    public PhaseGenMenu(int windowId, Inventory inv, FriendlyByteBuf data) {
        super(AcademyMenus.PHASE_GEN_MENU.get(), windowId, inv, data, true);
        var machine = machine(PhaseGenBlockEntity.class);
        fluidAmount = synced(machine, PhaseGenBlockEntity::getFluidAmount);
        tankSize = synced(machine, PhaseGenBlockEntity::getTankSize);
        energy = synced(machine, PhaseGenBlockEntity::getEnergyStored);
        maxEnergy = synced(machine, PhaseGenBlockEntity::getMaxEnergyStored);

        addInputSlot(0, 47, 12, PhaseFluidContainers::isInput);
        addOutputSlot(1, 114, 51);
        addBatterySlot(2, 44, 80);
    }

    public int getFluidAmount() { return Math.max(0, fluidAmount.getAsInt()); }
    public int getTankSize() { return Math.max(1, tankSize.getAsInt()); }
    public int getEnergy() { return Math.max(0, energy.getAsInt()); }
    public int getMaxEnergy() { return Math.max(1, maxEnergy.getAsInt()); }
}
