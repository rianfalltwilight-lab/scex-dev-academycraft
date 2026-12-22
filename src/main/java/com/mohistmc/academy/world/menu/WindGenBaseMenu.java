package com.mohistmc.academy.world.menu;

import com.mohistmc.academy.world.AcademyMenus;
import com.mohistmc.academy.world.block.entity.WindGenBaseBlockEntity;
import java.util.function.IntSupplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;

public class WindGenBaseMenu extends AcademyMenu {
    private final IntSupplier energy;
    private final IntSupplier maxEnergy;
    private final IntSupplier state;
    /** 每 tick 发电量，单位是千分之一 IF。 */
    private final IntSupplier generationRate;

    public WindGenBaseMenu(int windowId, Inventory inv, FriendlyByteBuf data) {
        super(AcademyMenus.WIND_BASE_MENU.get(), windowId, inv, data, true);
        var machine = machine(WindGenBaseBlockEntity.class);
        energy = synced(machine, WindGenBaseBlockEntity::getEnergyStored);
        maxEnergy = synced(machine, WindGenBaseBlockEntity::getMaxEnergyStored);
        state = synced(machine, be -> (be.isValidMain() ? 1 : 0)
                | (be.isValidMiddle() ? 2 : 0)
                | (be.isWorking() ? 4 : 0));
        generationRate = synced(machine, be -> whole(Math.round(be.getGenerationRate() * 1000.0)));

        addBatterySlot(0, 44, 80);
    }

    public int getEnergy() { return Math.max(0, energy.getAsInt()); }
    public int getMaxEnergy() { return Math.max(1, maxEnergy.getAsInt()); }
    public boolean isStructureComplete() { return (state.getAsInt() & 1) != 0; }
    public boolean isMiddleComplete() { return (state.getAsInt() & 2) != 0; }
    public boolean isWorking() { return (state.getAsInt() & 4) != 0; }
    public double getGenerationRate() { return Math.max(0, generationRate.getAsInt()) / 1000.0; }
}
