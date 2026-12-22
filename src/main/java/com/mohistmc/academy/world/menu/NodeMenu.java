package com.mohistmc.academy.world.menu;

import com.mohistmc.academy.capability.EnergyItemHelper;
import com.mohistmc.academy.energy.impl.NodeConn;
import com.mohistmc.academy.energy.impl.WiWorldData;
import com.mohistmc.academy.utils.NetworkInputLimits;
import com.mohistmc.academy.world.block.NodeType;
import com.mohistmc.academy.world.block.entity.MachineOwnership;
import com.mohistmc.academy.world.block.entity.NodeBlockEntity;
import java.util.UUID;
import java.util.function.IntSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** 无线节点菜单；三种等级共用。 */
public class NodeMenu extends AcademyMenu {
    private final IntSupplier load;
    private final IntSupplier capacity;
    private final IntSupplier energy;
    private final IntSupplier maxEnergy;
    private final IntSupplier bandwidth;
    private final IntSupplier range;
    private final IntSupplier connected;
    private final String initialNodeName;
    private final String ownerLabel;
    private final boolean canEditNode;
    private final UUID nodeInstanceId;
    private String confirmedNodeName;
    private long confirmedConfigRevision;
    private boolean confirmedPasswordConfigured;

    public NodeMenu(NodeType type, int windowId, Inventory inv, FriendlyByteBuf data) {
        super(type.menuType(), windowId, inv, data, true);
        NodeBlockEntity node = machine(NodeBlockEntity.class);
        if (node != null) {
            initialNodeName = boundedNodeName(node.getNodeName());
            ownerLabel = MachineOwnership.ownerLabel(node);
            canEditNode = node.canManage(inv.player);
            nodeInstanceId = node.getNodeInstanceId();
            confirmedNodeName = initialNodeName;
            confirmedConfigRevision = node.getConfigRevision();
            confirmedPasswordConfigured = node.hasPasswordConfigured();
        } else {
            initialNodeName = data != null && data.readableBytes() > 0
                    ? data.readUtf(NetworkInputLimits.NODE_NAME)
                    : "Unnamed";
            ownerLabel = data != null && data.readableBytes() > 0
                    ? data.readUtf(64) : "";
            canEditNode = data != null && data.readableBytes() > 0 && data.readBoolean();
            confirmedNodeName = initialNodeName;
            confirmedConfigRevision = data != null && data.readableBytes() >= Long.BYTES ? data.readLong() : 0;
            confirmedPasswordConfigured = data != null && data.readableBytes() > 0 && data.readBoolean();
            nodeInstanceId = data != null && data.readableBytes() >= 2 * Long.BYTES ? data.readUUID() : null;
        }
        load = synced(node, be -> {
            NodeConn connection = connection(be);
            return connection == null ? 0 : connection.getLoad();
        });
        capacity = synced(node, be -> {
            NodeConn connection = connection(be);
            return connection == null ? be.getCapacity() : connection.getCapacity();
        });
        energy = synced(node, be -> whole(be.getEnergy()));
        maxEnergy = synced(node, be -> whole(be.getMaxEnergy()));
        bandwidth = synced(node, be -> whole(be.getBandwidth()));
        range = synced(node, be -> whole(be.getRange()));
        connected = synced(node, be -> be.isConnected() ? 1 : 0);

        addNodeSlot(0, 44, 10);
        addNodeSlot(1, 44, 80);
    }

    private void addNodeSlot(int index, int x, int y) {
        addAcademySlot(new Slot(container, index, x, y) {
            @Override public boolean mayPlace(ItemStack item) { return canEditNode() && EnergyItemHelper.isEnergyItem(item); }
            @Override public boolean mayPickup(Player player) { return canEditNode(); }
        });
    }

    /** 只查询，不会顺手建一个空连接。 */
    private static NodeConn connection(NodeBlockEntity node) {
        WiWorldData worldData = node.getLevel() instanceof ServerLevel level ? WiWorldData.getNonCreate(level) : null;
        return worldData == null ? null : worldData.getExistingNodeConnection(node);
    }

    public int getNodeLoad() { return Math.max(0, load.getAsInt()); }
    public int getNodeCapacity() { return Math.max(0, capacity.getAsInt()); }
    public int getNodeEnergy() { return Math.max(0, energy.getAsInt()); }
    public int getNodeMaxEnergy() { return Math.max(1, maxEnergy.getAsInt()); }
    public int getNodeBandwidth() { return Math.max(0, bandwidth.getAsInt()); }
    public int getNodeRange() { return Math.max(0, range.getAsInt()); }
    public boolean isConnected() { return connected.getAsInt() != 0; }
    public String getInitialNodeName() { return initialNodeName; }

    /** Opening data is authoritative even while the client still has the previous
     * block at this position. Revisions are comparable only within one node instance. */
    private void refreshConfirmedConfig() {
        if (pos != null && inv.player.level().getBlockEntity(pos) instanceof NodeBlockEntity node) {
            if (!inv.player.level().isClientSide() || node.getNodeInstanceId().equals(nodeInstanceId)
                    && node.getConfigRevision() > confirmedConfigRevision) {
                acceptServerConfig(node.getNodeName(), node.hasPasswordConfigured(), node.getConfigRevision());
            }
        }
    }
    public void acceptServerConfig(String name, boolean passwordConfigured, long revision) {
        if (revision < confirmedConfigRevision) return;
        confirmedNodeName = boundedNodeName(name);
        confirmedConfigRevision = Math.max(0L, revision);
        confirmedPasswordConfigured = passwordConfigured;
    }
    public String getCurrentNodeName() { refreshConfirmedConfig(); return confirmedNodeName; }
    public long getCurrentConfigRevision() { refreshConfirmedConfig(); return confirmedConfigRevision; }
    public boolean hasPasswordConfigured() { refreshConfirmedConfig(); return confirmedPasswordConfigured; }
    public String getOwnerLabel() { return ownerLabel; }
    public boolean canEditNode() {
        if (inv.player.level().isClientSide()) return canEditNode;
        return pos != null && inv.player.level().getBlockEntity(pos) instanceof NodeBlockEntity node
                && node.canManage(inv.player) && stillValid(inv.player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        // Vanilla stack merging can bypass the destination slot's mayPlace check.
        // Recheck this viewer before either direction of a shift-click transfer.
        if (!canEditNode()) return ItemStack.EMPTY;
        return super.quickMoveStack(player, slotIndex);
    }

    /** Writes the complete, bounded client opening snapshot for all node tiers. */
    public static void writeOpeningData(FriendlyByteBuf buffer, BlockPos pos,
                                        NodeBlockEntity node,
                                        Player viewer) {
        buffer.writeBlockPos(pos);
        buffer.writeUtf(boundedNodeName(node.getNodeName()), NetworkInputLimits.NODE_NAME);
        buffer.writeUtf(MachineOwnership.ownerLabel(node), 64);
        buffer.writeBoolean(node.canManage(viewer));
        buffer.writeLong(node.getConfigRevision());
        buffer.writeBoolean(node.hasPasswordConfigured());
        buffer.writeUUID(node.getNodeInstanceId());
    }

    private static String boundedNodeName(String name) {
        if (name == null) return "Unnamed";
        return name.length() <= NetworkInputLimits.NODE_NAME
                ? name
                : name.substring(0, NetworkInputLimits.NODE_NAME);
    }
}
