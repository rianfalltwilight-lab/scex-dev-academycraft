package com.mohistmc.academy.world.menu;

import com.mohistmc.academy.utils.NetworkInputLimits;
import com.mohistmc.academy.world.AcademyItems;
import com.mohistmc.academy.world.AcademyMenus;
import com.mohistmc.academy.world.block.entity.MachineOwnership;
import com.mohistmc.academy.world.block.entity.MatrixBlockEntity;
import java.util.function.IntSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * 无线虚能矩阵菜单 —— 矩阵核心槽 + 约束金属板槽。
 */
public class MatrixMenu extends AcademyMenu {
    private final IntSupplier initialized;
    private final IntSupplier capacity;
    private final IntSupplier bandwidth;
    private final IntSupplier range;
    private final IntSupplier password;
    private final IntSupplier materials;
    private final String initialSsid;
    private final String ownerLabel;
    private final boolean canEdit;

    public MatrixMenu(int windowId, Inventory inv, FriendlyByteBuf data) {
        super(AcademyMenus.MATRIX_MENU.get(), windowId, inv, data, true);

        MatrixBlockEntity matrix = machine(MatrixBlockEntity.class);
        if (matrix != null) {
            initialSsid = matrix.getSSID();
            ownerLabel = MachineOwnership.ownerLabel(matrix);
            canEdit = matrix.canManage(inv.player);
        } else {
            initialSsid = data != null && data.readableBytes() > 0
                    ? data.readUtf(NetworkInputLimits.SSID) : "";
            ownerLabel = data != null && data.readableBytes() > 0 ? data.readUtf(64) : "";
            canEdit = data != null && data.readableBytes() > 0 && data.readBoolean();
        }
        initialized = synced(matrix, be -> be.isInitialized() ? 1 : 0);
        capacity = synced(matrix, MatrixBlockEntity::getCapacity);
        bandwidth = synced(matrix, be -> whole(be.getBandwidth()));
        range = synced(matrix, be -> whole(be.getRange()));
        password = synced(matrix, be -> be.hasPasswordConfigured() ? 1 : 0);
        materials = synced(matrix, be -> be.hasInitializationMaterials() ? 1 : 0);

        // Preserve the final 1.12.2 ContainerMatrix order: three plate slots
        // are menu/container slots 0..2, followed by the core at slot 3.
        int[][] platePos = {{80, 11}, {55, 60}, {106, 60}};
        for (int i = 0; i < 3; i++) {
            addAcademySlot(new Slot(container, i, platePos[i][0], platePos[i][1]) {
                @Override public int getMaxStackSize() { return 1; }
                @Override public int getMaxStackSize(ItemStack stack) { return 1; }
                @Override public boolean mayPickup(Player player) { return canEdit; }
                @Override
                public boolean mayPlace(ItemStack item) {
                    return canEdit && item.is(AcademyItems.CONSTRAINT_PLATE.get());
                }
            });
        }

        addAcademySlot(new Slot(container, MatrixBlockEntity.CORE_SLOT, 80, 36) {
            @Override public int getMaxStackSize() { return 1; }
            @Override public int getMaxStackSize(ItemStack stack) { return 1; }
            @Override public boolean mayPickup(Player player) { return canEdit; }
            @Override
            public boolean mayPlace(ItemStack item) {
                return canEdit && (item.is(AcademyItems.MAT_CORE_0.get())
                        || item.is(AcademyItems.MAT_CORE_1.get())
                        || item.is(AcademyItems.MAT_CORE_2.get()));
            }
        });
    }

    public boolean isInitialized() { return initialized.getAsInt() != 0; }
    public boolean isOperational() { return isInitialized() && hasInitializationMaterials(); }
    public int getCapacity() { return Math.max(0, capacity.getAsInt()); }
    public int getBandwidth() { return Math.max(0, bandwidth.getAsInt()); }

    public int getRange() { return Math.max(0, range.getAsInt()); }
    public boolean hasPasswordConfigured() { return password.getAsInt() != 0; }
    public boolean hasInitializationMaterials() { return materials.getAsInt() != 0; }
    public String getCurrentSsid() {
        if (inv.player.level().getBlockEntity(pos) instanceof MatrixBlockEntity matrix) return matrix.getSSID();
        return initialSsid;
    }
    public String getInitialSsid() { return initialSsid; }
    public String getOwnerLabel() { return ownerLabel; }
    public boolean canEdit() { return canEdit; }

    /** Writes the bounded client opening snapshot separately from live data slots. */
    public static void writeOpeningData(FriendlyByteBuf buffer, BlockPos pos,
                                        MatrixBlockEntity matrix, Player viewer) {
        buffer.writeBlockPos(pos);
        buffer.writeUtf(matrix.getSSID(), NetworkInputLimits.SSID);
        buffer.writeUtf(MachineOwnership.ownerLabel(matrix), 64);
        buffer.writeBoolean(matrix.canManage(viewer));
    }
}
