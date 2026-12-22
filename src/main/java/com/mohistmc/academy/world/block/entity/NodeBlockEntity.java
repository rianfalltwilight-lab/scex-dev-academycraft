package com.mohistmc.academy.world.block.entity;

import com.mohistmc.academy.capability.EnergyItemHelper;
import com.mohistmc.academy.config.MachineConfig;
import com.mohistmc.academy.energy.api.block.IWirelessNode;
import com.mohistmc.academy.energy.impl.EnergyBoundary;
import com.mohistmc.academy.energy.impl.ShowsConnection;
import com.mohistmc.academy.energy.impl.WirelessSystem;
import com.mohistmc.academy.utils.NetworkInputLimits;
import com.mohistmc.academy.world.block.MachineComparator;
import com.mohistmc.academy.world.block.NodeBlock;
import com.mohistmc.academy.world.block.NodeType;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 无线节点方块实体 —— 实现 IWirelessNode 接口以参与 IF 能源系统；三种等级共用，数值见 {@link NodeType}。
 * @author Mgazul
 */
public class NodeBlockEntity extends AcademyContainerBlockEntity implements IWirelessNode, ShowsConnection, OwnedMachine {

    private static final double DEFAULT_MAX_ENERGY = 5000;
    private static final double DEFAULT_BANDWIDTH = 50;

    private static final int REFRESH_TICKS = 20;

    private final NodeType nodeType;
    private double energy = 0;
    /** Client mirror only; the server reads {@link #tier()} from the machine config. */
    private double maxEnergy = DEFAULT_MAX_ENERGY;
    private double bandwidth = DEFAULT_BANDWIDTH;
    /** True once a public update tag was applied: this instance mirrors server numbers. */
    private boolean clientMirror;
    public static final String DEFAULT_NODE_NAME = "Unnamed";
    private String nodeName = DEFAULT_NODE_NAME;
    private String password = "";
    private UUID ownerUUID = null;
    /** Client-side mirror of the runtime network membership flag. */
    private boolean clientConnected = false;
    private long configRevision;
    /** Runtime identity: a replacement or reloaded node starts a new revision stream. */
    private UUID nodeInstanceId = UUID.randomUUID();
    private boolean clientPasswordConfigured;
    /** 刚放下或刚读档，方块状态可能和实际的连接、能量不一致。 */
    private boolean refreshModel = true;

    /** 等级由方块决定；状态不是节点方块时会抛出异常，读档时原版会记录并跳过。 */
    public NodeBlockEntity(BlockPos pos, BlockState state) {
        super(typeOf(state).blockEntityType(), pos, state);
        nodeType = typeOf(state);
        setItems(NonNullList.withSize(getContainerSize(), ItemStack.EMPTY));
        // Seed the client mirror; tier() only reads static config holders.
        maxEnergy = tier().maxEnergy.get();
        bandwidth = tier().bandwidth.get();
    }

    private static NodeType typeOf(BlockState state) {
        return ((NodeBlock) state.getBlock()).type();
    }

    public NodeType nodeType() {
        return nodeType;
    }

    /** Server config section of this node tier ({@code machines.node.<tier>}). */
    private MachineConfig.NodeTier tier() {
        return nodeType.config();
    }

    @Override
    public int getContainerSize() {
        return 2;
    }

    private boolean mirrorsServer() {
        return clientMirror || level != null && level.isClientSide();
    }

    /** 节点等级对应的信号范围（IWirelessNode 接口）, read from the machine config. */
    @Override
    public double getRange() {
        return tier().range.get();
    }

    /** 是否已连接到矩阵网络 */
    public boolean isConnected() {
        if (level instanceof ServerLevel server) {
            return WirelessSystem.getNetwork(server, this) != null;
        }
        return clientConnected;
    }

    /** Reconcile authoritative network membership with the block model state. */
    @Override
    public void refreshConnectionState() {
        if (!(level instanceof ServerLevel server)) return;
        boolean connected = WirelessSystem.getNetwork(server, this) != null;
        BlockState state = getBlockState();
        if (state.getValue(NodeBlock.CONNECTED) != connected) {
            level.setBlock(worldPosition, state.setValue(NodeBlock.CONNECTED, connected), Block.UPDATE_ALL);
        }
    }

    /**
     * Legacy TileNode performs both item transfers every server tick: slot 0
     * discharges an IF item into the node, then slot 1 charges an IF item from
     * the node.  Keep the two transactions bounded independently by this
     * node tier's bandwidth so energy can pass through without being created.
     */
    public void serverTick() {
        if (level == null || level.isClientSide()) return;
        // 连接变化时会直接刷新，这里只是兜底：刚加载时，以及之后每秒一次。
        boolean refresh = refreshModel || Math.floorMod(level.getGameTime() + worldPosition.hashCode(), REFRESH_TICKS) == 0;
        if (refresh) {
            refreshModel = false;
            refreshConnectionState();
        }
        // A lowered machines.node.*.maxEnergy applies to placed nodes: clamp, never grow.
        double maxEnergy = getMaxEnergy();
        if (energy > maxEnergy) setEnergy(maxEnergy);
        if (!getItems().get(0).isEmpty() || !getItems().get(1).isEmpty()) moveBatteryEnergy(maxEnergy, getBandwidth());
        // The numbered node side textures are energy quarters, not a transfer
        // animation.  This distinction was fixed in the final 1.12.2 branch.
        if (refresh) updateEnergyModel();
    }

    private void moveBatteryEnergy(double maxEnergy, double bandwidth) {
        int limit = !Double.isFinite(bandwidth) || bandwidth <= 0
                ? 0 : (int) Math.min(Integer.MAX_VALUE, Math.floor(bandwidth));
        boolean chargingIn = false;
        boolean chargingOut = false;
        double nextEnergy = energy;

        if (limit > 0) {
            ItemStack input = getItems().get(0);
            int room = (int) Math.min(Integer.MAX_VALUE,
                    Math.max(0, Math.floor(maxEnergy - nextEnergy)));
            int pulled = EnergyItemHelper.extractEnergy(
                    input, Math.min(limit, room), false);
            if (pulled > 0) {
                nextEnergy += pulled;
                chargingIn = true;
            }

            ItemStack output = getItems().get(1);
            int available = (int) Math.min(Integer.MAX_VALUE,
                    Math.max(0, Math.floor(nextEnergy)));
            int pushed = EnergyItemHelper.receiveEnergy(
                    output, Math.min(limit, available), false);
            if (pushed > 0) {
                nextEnergy -= pushed;
                chargingOut = true;
            }
        }

        if (Double.compare(nextEnergy, energy) != 0) {
            setEnergy(nextEnergy);
        }
        if (chargingIn || chargingOut) {
            // ItemStack energy can change while the node's net energy stays
            // constant (direct pass-through), so persist the inventory too.
            markMachineChanged();
        }
    }

    private void updateEnergyModel() {
        if (level == null || level.isClientSide()) return;
        BlockState state = getBlockState();
        double maxEnergy = getMaxEnergy();
        int wanted = maxEnergy > 0 && Double.isFinite(maxEnergy)
                ? Math.clamp((int) Math.round(4.0 * energy / maxEnergy), 0, 4) : 0;
        if (state.getValue(NodeBlock.WORKING) != wanted) {
            level.setBlock(worldPosition, state.setValue(NodeBlock.WORKING, wanted), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public double getMaxEnergy() { return mirrorsServer() ? maxEnergy : tier().maxEnergy.get(); }

    @Override
    public int comparatorSignal() {
        return MachineComparator.signal(energy, getMaxEnergy());
    }

    @Override
    public double getEnergy() { return energy; }

    @Override
    public void setEnergy(double value) {
        double bounded = EnergyBoundary.bounded(value, getMaxEnergy());
        if (Double.compare(energy, bounded) == 0) return;
        this.energy = bounded;
        markMachineChanged();
        updateEnergyModel();
    }

    @Override
    public double getBandwidth() { return mirrorsServer() ? bandwidth : tier().bandwidth.get(); }

    /** Maximum linked generators plus receivers ({@code machines.node.<tier>.maxConnections}). */
    @Override
    public int getCapacity() {
        return tier().maxConnections.get();
    }

    @Override
    public String getNodeName() { return nodeName; }

    public UUID getNodeInstanceId() { return nodeInstanceId; }

    @Override
    public String getPassword() { return password; }

    public boolean setNodeName(String name) {
        if (!NetworkInputLimits.validRequired(name, NetworkInputLimits.NODE_NAME)) return false;
        if (!name.equals(this.nodeName)) advanceConfigRevision();
        this.nodeName = name;
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
        return true;
    }
    public void setPassword(String password) {
        if (password == null || password.length() > 64) return;
        if (!password.equals(this.password)) advanceConfigRevision();
        this.password = password;
        clientPasswordConfigured = !password.isEmpty();
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public long getConfigRevision() { return configRevision; }
    public boolean hasPasswordConfigured() {
        return level != null && level.isClientSide() ? clientPasswordConfigured : !password.isEmpty();
    }
    private void advanceConfigRevision() {
        if ((level == null || !level.isClientSide()) && configRevision < Long.MAX_VALUE) configRevision++;
    }

    @Override public UUID getOwnerUUID() { return ownerUUID; }
    public void setOwnerUUID(UUID uuid) { this.ownerUUID = uuid; setChanged(); }
    @Override public void assignOwner(Player player) { setOwnerUUID(player.getUUID()); }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        refreshModel = true;
        // Only update tags carry node_public_config; saved node_maxEnergy/node_bandwidth are
        // informational, the server always uses the current machine config.
        if (tag.getBoolean("node_public_config")) clientMirror = true;
        if (tag.contains("node_maxEnergy")) maxEnergy = boundedFinite(tag.getDouble("node_maxEnergy"), DEFAULT_MAX_ENERGY, 1_000_000_000);
        // Final 1.12.2 used energy/nodeName/password.  Earlier rebuilt jars
        // switched to snake_case without an importer, so an upgraded node
        // silently reopened as Unnamed. Prefer the current schema but accept
        // the official keys once and persist them in the current form later.
        if (tag.contains("node_energy")) energy = EnergyBoundary.bounded(tag.getDouble("node_energy"), getMaxEnergy());
        else if (tag.contains("energy")) energy = EnergyBoundary.bounded(tag.getDouble("energy"), getMaxEnergy());
        if (tag.contains("node_bandwidth")) bandwidth = boundedFinite(tag.getDouble("node_bandwidth"), DEFAULT_BANDWIDTH, 1_000_000);
        long loadedRevision = Math.max(0L, tag.getLong("node_config_revision"));
        boolean newInstance = tag.hasUUID("node_instance_id")
                && !tag.getUUID("node_instance_id").equals(nodeInstanceId);
        if (tag.hasUUID("node_instance_id")) nodeInstanceId = tag.getUUID("node_instance_id");
        // Public BE updates can arrive after a newer menu/ack snapshot. Ignore
        // older configuration while still applying unrelated energy/inventory data.
        boolean acceptConfig = level == null || !level.isClientSide()
                || newInstance || !tag.getBoolean("node_public_config") || loadedRevision >= configRevision;
        if (acceptConfig) {
            String loadedName = tag.contains("node_name") ? tag.getString("node_name")
                    : tag.contains("nodeName") ? tag.getString("nodeName") : DEFAULT_NODE_NAME;
            // 0.0.15 and the original tile could persist names longer than the
            // current network field.  Loading is a migration boundary: preserve
            // the usable prefix instead of turning the whole saved identity into
            // Unnamed. New C2S edits remain strictly bounded and are never silently
            // truncated.
            loadedName = bounded(loadedName, NetworkInputLimits.NODE_NAME);
            nodeName = NetworkInputLimits.validRequired(loadedName, NetworkInputLimits.NODE_NAME)
                    ? loadedName : DEFAULT_NODE_NAME;
            if (tag.contains("node_pass")) password = bounded(tag.getString("node_pass"), NetworkInputLimits.PASSWORD);
            else if (tag.contains("password")) password = bounded(tag.getString("password"), NetworkInputLimits.PASSWORD);
            configRevision = loadedRevision;
            clientPasswordConfigured = tag.contains("node_has_password")
                    ? tag.getBoolean("node_has_password") : !password.isEmpty();
        }
        if (tag.contains("ownerUUID")) ownerUUID = parseUuid(tag.getString("ownerUUID"));
        if (tag.contains("node_connected")) clientConnected = tag.getBoolean("node_connected");
    }

    private static String bounded(String value, int max) { return value == null ? "" : value.substring(0, Math.min(value.length(), max)); }
    private static double boundedFinite(double value, double fallback, double max) { return Double.isFinite(value) && value >= 0 ? Math.min(value, max) : fallback; }
    private static UUID parseUuid(String value) { try { return UUID.fromString(value); } catch (RuntimeException ignored) { return null; } }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        tag.putDouble("node_energy", energy);
        tag.putDouble("node_maxEnergy", getMaxEnergy());
        tag.putDouble("node_bandwidth", getBandwidth());
        tag.putString("node_name", nodeName);
        tag.putString("node_pass", password);
        tag.putLong("node_config_revision", configRevision);
        if (ownerUUID != null) tag.putString("ownerUUID", ownerUUID.toString());
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        CompoundTag tag = super.getUpdateTag(provider);
        // The normal save tag is server-private because it contains
        // node_pass.  Never reuse saveAdditional for a client update packet:
        // every tracking client would otherwise receive the plaintext node
        // password.  Only state required by the screen/model is mirrored.
        tag.putDouble("node_energy", energy);
        tag.putDouble("node_maxEnergy", getMaxEnergy());
        tag.putDouble("node_bandwidth", getBandwidth());
        tag.putString("node_name", nodeName);
        tag.putBoolean("node_public_config", true);
        // Deliberately absent from saveAdditional: identity belongs to this loaded instance.
        tag.putUUID("node_instance_id", nodeInstanceId);
        tag.putLong("node_config_revision", configRevision);
        tag.putBoolean("node_has_password", !password.isEmpty());
        if (ownerUUID != null) tag.putString("ownerUUID", ownerUUID.toString());
        if (level instanceof ServerLevel server) {
            tag.putBoolean("node_connected", WirelessSystem.getNetwork(server, this) != null);
        }
        return tag;
    }
}
