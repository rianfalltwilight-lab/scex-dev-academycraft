package com.mohistmc.academy.world.menu;

import com.mohistmc.academy.world.AcademyItems;
import com.mohistmc.academy.world.AcademyMenus;
import com.mohistmc.academy.world.block.entity.WindGenMainBlockEntity;
import java.util.function.IntSupplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public class WindGenMainMenu extends AcademyMenu {
    private final IntSupplier state;

    public WindGenMainMenu(int windowId, Inventory inv, FriendlyByteBuf data) {
        super(AcademyMenus.WIND_MAIN_MENU.get(), windowId, inv, data, true);
        state = synced(machine(WindGenMainBlockEntity.class), be -> (be.isStructureComplete() ? 1 : 0)
                | (be.isFanInstalled() ? 2 : 0)
                | (be.isWorking() ? 4 : 0)
                | (be.isVisualFanVisible() ? 8 : 0));

        addAcademySlot(new Slot(container, 0, 80, 9) {
            @Override public boolean mayPlace(ItemStack item) { return item.is(AcademyItems.WINDGEN_FAN.get()); }
            @Override public int getMaxStackSize() { return 1; }
        });
    }

    public boolean isStructureComplete() { return (state.getAsInt() & 1) != 0; }
    public boolean isFanInstalled() { return (state.getAsInt() & 2) != 0; }
    public boolean isWorking() { return (state.getAsInt() & 4) != 0; }
    public boolean isVisualFanVisible() { return (state.getAsInt() & 8) != 0; }
}
