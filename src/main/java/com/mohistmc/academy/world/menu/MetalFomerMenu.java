package com.mohistmc.academy.world.menu;

import com.mohistmc.academy.crafting.MetalFormerRecipes.Mode;
import com.mohistmc.academy.world.AcademyMenus;
import com.mohistmc.academy.world.block.entity.MetalFomerBlockEntity;
import java.util.function.IntSupplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;

/**
 * 金属成型机菜单 —— 输入槽 + 输出槽 + 电池槽，同步能量/进度/模式。
 */
public class MetalFomerMenu extends AcademyMenu {
    private final IntSupplier energy;
    /** 千分之几。 */
    private final IntSupplier progress;
    private final IntSupplier mode;

    public MetalFomerMenu(int windowId, Inventory inv, FriendlyByteBuf data) {
        super(AcademyMenus.METAL_FORMER_MENU.get(), windowId, inv, data, true);
        var machine = machine(MetalFomerBlockEntity.class);
        energy = synced(machine, be -> whole(be.getEnergy()));
        progress = synced(machine, be -> (int) (be.getWorkProgress() * 1000));
        mode = synced(machine, be -> be.getMode().ordinal());

        addInputSlot(MetalFomerBlockEntity.SLOT_IN, 15, 49,
                item -> MetalFomerBlockEntity.isSlotValid(inv.player.level(), MetalFomerBlockEntity.SLOT_IN, item));
        addOutputSlot(MetalFomerBlockEntity.SLOT_OUT, 145, 49);
        addBatterySlot(MetalFomerBlockEntity.SLOT_BATTERY, 44, 80);
    }

    public int getEnergy() { return energy.getAsInt(); }
    public double getProgress() { return progress.getAsInt() / 1000.0; }
    public Mode getMode() { return Mode.byOrdinal(mode.getAsInt()); }
}
