package com.mohistmc.academy.world.menu;

import com.mohistmc.academy.data.DevMachineType;
import com.mohistmc.academy.world.AcademyMenus;
import com.mohistmc.academy.world.block.entity.DevMachineBlockEntity;
import java.util.function.IntSupplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;

/**
 * Slotless authenticated bridge used only by the developer wireless page.
 * The 1.0.7 developers have no machine/player inventory page.
 */
public class DevMachineMenu extends AcademyMenu {
    private final DevMachineType type;
    private final IntSupplier energy;
    private final IntSupplier maxEnergy;

    public DevMachineMenu(DevMachineType type, int windowId, Inventory inv, FriendlyByteBuf data) {
        super(type == DevMachineType.ADVANCED ? AcademyMenus.DEV_ADVANCED_MENU.get() : AcademyMenus.DEV_NORMAL_MENU.get(),
                windowId, inv, data, false);
        this.type = type;
        var machine = machine(DevMachineBlockEntity.class);
        energy = synced(machine, DevMachineBlockEntity::getEnergyStored);
        maxEnergy = synced(machine, DevMachineBlockEntity::getMaxEnergyStored);
    }

    public DevMachineType type() { return type; }
    public int getEnergy() { return Math.max(0, energy.getAsInt()); }
    public int getMaxEnergy() { return Math.max(1, maxEnergy.getAsInt()); }
}
