package com.mohistmc.academy.world.menu;

import com.mohistmc.academy.world.AcademyMenus;
import com.mohistmc.academy.world.block.entity.SolarGenBlockEntity;
import java.util.function.IntSupplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;

public class SolarGenMenu extends AcademyMenu {
    private final IntSupplier energy;
    private final IntSupplier maxEnergy;
    /** 天气由服务端判断，不读客户端的方块实体。 */
    private final IntSupplier status;

    public SolarGenMenu(int windowId, Inventory inv, FriendlyByteBuf data) {
        super(AcademyMenus.SOLAR_GEN_MENU.get(), windowId, inv, data, true);
        var machine = machine(SolarGenBlockEntity.class);
        energy = synced(machine, SolarGenBlockEntity::getEnergyStored);
        maxEnergy = synced(machine, SolarGenBlockEntity::getMaxEnergyStored);
        status = synced(machine, be -> be.getStatus().ordinal());

        addBatterySlot(0, 44, 80);
    }

    public int getEnergy() { return Math.max(0, energy.getAsInt()); }
    public int getMaxEnergy() { return Math.max(1, maxEnergy.getAsInt()); }
    public SolarGenBlockEntity.SolarStatus getStatus() {
        var values = SolarGenBlockEntity.SolarStatus.values();
        return values[Math.clamp(status.getAsInt(), 0, values.length - 1)];
    }
}
