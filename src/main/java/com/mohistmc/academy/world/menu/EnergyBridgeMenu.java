package com.mohistmc.academy.world.menu;

import com.mohistmc.academy.capability.ExternalEnergyConversion;
import com.mohistmc.academy.world.AcademyMenus;
import com.mohistmc.academy.world.block.entity.EnergyBridgeBlockEntity;
import com.mohistmc.academy.world.block.entity.EnergyBridgeInputBlockEntity;
import java.util.function.IntSupplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;

/** Zero-slot menu carrying the authoritative bridge buffer into its wireless UI. */
public final class EnergyBridgeMenu extends AcademyMenu {
    private final IntSupplier storedFe;
    private final IntSupplier maxFe;
    private final IntSupplier input;

    public EnergyBridgeMenu(int windowId, Inventory inventory, FriendlyByteBuf buffer) {
        super(AcademyMenus.ENERGY_BRIDGE_MENU.get(), windowId, inventory, buffer, false);
        var bridge = machine(EnergyBridgeBlockEntity.class);
        storedFe = synced(bridge, EnergyBridgeBlockEntity::getStoredFe);
        maxFe = synced(bridge, be -> EnergyBridgeBlockEntity.maxFe());
        input = synced(bridge, be -> be instanceof EnergyBridgeInputBlockEntity ? 1 : 0);
    }

    public double getStoredIf() { return Math.max(0, storedFe.getAsInt()) / (double) ExternalEnergyConversion.fePerIf(); }
    public double getMaxIf() { return Math.max(1, maxFe.getAsInt()) / (double) ExternalEnergyConversion.fePerIf(); }
    public boolean isInput() { return input.getAsInt() != 0; }
}
