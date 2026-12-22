package com.mohistmc.academy.world.menu;

import com.mohistmc.academy.capability.EnergyItemHelper;
import com.mohistmc.academy.skill.AbilityInterferenceRules;
import com.mohistmc.academy.world.AcademyMenus;
import com.mohistmc.academy.world.block.entity.AbilityInterfererBlockEntity;
import java.util.function.IntSupplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Legacy layout: one battery slot plus the hotbar; the middle area belongs to the whitelist. */
public final class AbilityInterfererMenu extends AcademyMenu {
    private static final int HOTBAR_SLOTS = 9;
    private final IntSupplier energy;
    private final IntSupplier maxEnergy;
    private final IntSupplier range;
    private final IntSupplier enabled;

    public AbilityInterfererMenu(int windowId, Inventory inventory, FriendlyByteBuf buffer) {
        super(AcademyMenus.ABILITY_INTERFERER_MENU.get(), windowId, inventory, buffer, false);
        for (int slot = 0; slot < HOTBAR_SLOTS; slot++) {
            addSlot(new Slot(inventory, slot, INV_X + slot * 18, HOTBAR_Y));
        }

        var machine = machine(AbilityInterfererBlockEntity.class);
        energy = synced(machine, AbilityInterfererBlockEntity::getEnergyStored);
        maxEnergy = synced(machine, AbilityInterfererBlockEntity::getMaxEnergyStored);
        range = synced(machine, AbilityInterfererBlockEntity::getRange);
        enabled = synced(machine, be -> be.isEnabled() ? 1 : 0);

        addAcademySlot(new Slot(container, AbilityInterfererBlockEntity.BATTERY_SLOT, 141, 25) {
            @Override public boolean mayPlace(ItemStack stack) { return EnergyItemHelper.isEnergyItem(stack); }
            @Override public int getMaxStackSize() { return 1; }
            @Override public int getMaxStackSize(ItemStack stack) { return 1; }
        });
    }

    public int getEnergy() { return Math.clamp(energy.getAsInt(), 0, getMaxEnergy()); }
    public int getMaxEnergy() { return Math.max(1, maxEnergy.getAsInt()); }
    public int getRange() { return AbilityInterferenceRules.clampRange(range.getAsInt()); }
    public boolean isEnabled() { return enabled.getAsInt() != 0; }

    @Override protected int getPlayerSlotEnd() { return HOTBAR_SLOTS; }
    @Override protected int getMachineSlotStart() { return HOTBAR_SLOTS; }
    @Override protected int getMachineSlotEnd() { return HOTBAR_SLOTS + 1; }
}
