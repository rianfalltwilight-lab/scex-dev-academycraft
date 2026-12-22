package com.mohistmc.academy.energy.impl;

import com.mohistmc.academy.config.MachineConfig;
import com.mohistmc.academy.energy.api.block.IWirelessGenerator;
import com.mohistmc.academy.energy.api.block.IWirelessMatrix;
import com.mohistmc.academy.energy.api.block.IWirelessNode;
import com.mohistmc.academy.energy.api.block.IWirelessReceiver;
import com.mohistmc.academy.energy.api.block.IWirelessUser;
import com.mohistmc.academy.energy.impl.VBlocks.VNGenerator;
import com.mohistmc.academy.energy.impl.VBlocks.VNNode;
import com.mohistmc.academy.energy.impl.VBlocks.VNReceiver;
import com.mohistmc.academy.energy.impl.VBlocks.VWMatrix;
import com.mohistmc.academy.energy.impl.VBlocks.VWNode;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.HashCommon;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

/**
 * 维度级无线能源世界数据。
 * 存储所有 WirelessNet 和 NodeConn，每 tick 更新醒着的那些；没有能量流动的会休眠（见 {@link SleepAware}）。
 */
public class WiWorldData extends SavedData {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DATA_ID = "academy_wen";

    // ==================== 工厂 ====================

    public static WiWorldData get(ServerLevel level) {
        WiWorldData data = level.getDataStorage().computeIfAbsent(
                FACTORY,
                DATA_ID
        );
        // Callers may create/link a network before the next server tick. Every
        // virtual block lookup requires the owning level immediately.
        data.bindLevel(level);
        return data;
    }

    public static WiWorldData getNonCreate(ServerLevel level) {
        var existing = level.getDataStorage().get(FACTORY, DATA_ID);
        if (existing != null) {
            existing.bindLevel(level);
        }
        return existing;
    }

    private static final SavedData.Factory<WiWorldData> FACTORY = new SavedData.Factory<>(
            WiWorldData::new,
            (tag, provider) -> {
                WiWorldData data = new WiWorldData();
                data.load(tag, provider);
                return data;
            }
    );

    // ==================== 实例 ====================

    Level level;

    private final Map<Long, Set<WirelessNet>> networksByChunk = new HashMap<>();
    private final Map<Long, Set<NodeConn>> nodesByChunk = new HashMap<>();
    /** 矩阵或节点所在区块已加载的网络和连接。 */
    private final Set<WirelessNet> activeNetworks = new HashSet<>();
    private final Set<NodeConn> activeNodes = new HashSet<>();
    /** 其中醒着的，只有它们每 tick 更新。 */
    private final Set<WirelessNet> awakeNetworks = new HashSet<>();
    private final Set<NodeConn> awakeNodes = new HashSet<>();

    /** 每隔这么多 tick 把休眠的也检查一次，防止有没想到的变化没有通知。 */
    private static final int RECHECK_TICKS = 100;
    private long ticks;
    private int machineConfigRevision;
    private final Random random = new Random();

    public WiWorldData() {}

    private void bindLevel(ServerLevel owner) {
        if (level == owner) return;
        level = owner;
        activeNetworks.clear();
        activeNodes.clear();
        awakeNetworks.clear();
        awakeNodes.clear();
        for (WirelessNet net : netList) {
            net.level = owner;
            if (net.ownerLoaded()) activeNetworks.add(net);
        }
        for (NodeConn conn : nodeList) if (conn.ownerLoaded()) activeNodes.add(conn);
        wakeAll();
    }

    /** Chunk lifecycle changes only visit the owners indexed in that chunk. */
    void chunkStateChanged(long key, boolean loaded) {
        changeActive(networksByChunk.get(key), activeNetworks, awakeNetworks, loaded);
        changeActive(nodesByChunk.get(key), activeNodes, awakeNodes, loaded);
    }

    private static <T> void changeActive(Set<T> owners, Set<T> active, Set<T> awake, boolean loaded) {
        if (owners == null) return;
        if (loaded) {
            active.addAll(owners);
            awake.addAll(owners);
        } else {
            active.removeAll(owners);
            awake.removeAll(owners);
        }
    }

    // ==================== 休眠 ====================

    void sleep(WirelessNet net) { awakeNetworks.remove(net); }
    void sleep(NodeConn conn) { awakeNodes.remove(conn); }
    void wake(WirelessNet net) { if (activeNetworks.contains(net)) awakeNetworks.add(net); }
    void wake(NodeConn conn) { if (activeNodes.contains(conn)) awakeNodes.add(conn); }

    void wakeAll() {
        awakeNetworks.addAll(activeNetworks);
        awakeNodes.addAll(activeNodes);
    }

    /** 这一 tick 检查端点的顺序。只由 tick 数和 {@code salt} 决定，所以有没有休眠过都一样。返回的是副本。 */
    <T> List<T> shuffled(List<T> endpoints, int salt) {
        List<T> order = new ArrayList<>(endpoints);
        if (order.size() > 1) {
            random.setSeed(HashCommon.mix(ticks * 31 + salt));
            Collections.shuffle(order, random);
        }
        return order;
    }

    void queueRemoval(WirelessNet net) { toRemove.add(net); }
    void queueRemoval(NodeConn conn) { nToRemove.add(conn); }


    private void load(CompoundTag tag, HolderLookup.Provider provider) {
        if (tag.contains("net")) {
            CompoundTag netTag = tag.getCompound("net");
            loadNetwork(netTag);
        }
        if (tag.contains("node")) {
            CompoundTag nodeTag = tag.getCompound("node");
            loadNode(nodeTag);
        }
    }

    // ==================== 网络数据 ====================

    final Map<Object, WirelessNet> netLookup = new HashMap<>();
    final Set<WirelessNet> netList = new HashSet<>();
    private final Set<WirelessNet> toRemove = new HashSet<>();

    boolean createNetwork(IWirelessMatrix matrix, String ssid, String password) {
        VWMatrix vm = new VWMatrix(matrix);
        if (netLookup.containsKey(vm)) {
            WirelessNet old = netLookup.get(vm);
            doRemoveNetwork(old);
        }

        WirelessNet net = new WirelessNet(this, vm, ssid, password);
        doAddNetwork(net);
        setDirty();
        return true;
    }

    boolean removeNetwork(IWirelessMatrix matrix) {
        WirelessNet net = netLookup.get(new VWMatrix(matrix));
        if (net == null) return false;
        doRemoveNetwork(net);
        setDirty();
        return true;
    }

    public Collection<WirelessNet> rangeSearch(int x, int y, int z, double range, int max) {
        Set<WirelessNet> set = new HashSet<>();
        if (level == null || !Double.isFinite(range) || range < 0 || max <= 0) return set;
        range = Math.min(range, 256);
        max = Math.min(max, 1024);

        // Search the authoritative network registry instead of sampling a coarse
        // 4-block grid.  Sampling could miss a matrix/node at arbitrary
        // coordinates, making newly linked networks appear undiscoverable.
        for (WirelessNet net : netList) {
            if (isNetworkDiscoverable(net, x, y, z, range)) {
                set.add(net);
                if (set.size() >= max) return set;
            }
        }
        return set;
    }

    /**
     * Exact legacy range-search predicate for one target network.
     *
     * <p>A node may discover a network through the Matrix <em>or any already
     * linked node</em> inside its own radio range, while the candidate node
     * still has to be inside the Matrix range.  Packet validation uses this
     * method instead of a direct node-to-Matrix distance check; the latter
     * incorrectly disabled the relay topology supported by 1.0.7.</p>
     */
    public boolean isNetworkDiscoverable(WirelessNet net, int x, int y, int z, double range) {
        return net != null && netList.contains(net) && net.validate()
                && net.hasLoadedEndpointWithin(x, y, z, range)
                && net.isInRange(x, y, z)
                && net.getLoad() < net.getCapacity();
    }

    public WirelessNet getNetwork(IWirelessMatrix matrix) {
        if (!(matrix instanceof BlockEntity)) return null;
        return privateGetNetwork(new VWMatrix(matrix));
    }

    public WirelessNet getNetwork(IWirelessNode node) {
        if (!(node instanceof BlockEntity)) return null;
        return privateGetNetwork(new VWNode(node));
    }

    private WirelessNet privateGetNetwork(Object key) {
        WirelessNet ret = netLookup.get(key);
        if (ret != null && ret.validate()) {
            return ret;
        }
        return null;
    }

    private void doRemoveNetwork(WirelessNet net) {
        netList.remove(net);
        activeNetworks.remove(net);
        awakeNetworks.remove(net);
        var owners = networksByChunk.get(net.ownerChunk());
        if (owners != null && owners.remove(net) && owners.isEmpty()) networksByChunk.remove(net.ownerChunk());
        net.onCleanup(this);
        setDirty();
    }

    private void doAddNetwork(WirelessNet net) {
        net.level = level;
        netList.add(net);
        networksByChunk.computeIfAbsent(net.ownerChunk(), key -> new HashSet<>()).add(net);
        if (net.ownerLoaded()) {
            activeNetworks.add(net);
            awakeNetworks.add(net);
        }
        net.onCreate(this);
    }

    private void loadNetwork(CompoundTag tag) {
        if (!tag.contains("networks")) return;
        ListTag list = tag.getList("networks", 10);
        for (int i = 0; i < list.size(); ++i) {
            WirelessNet net = new WirelessNet(this, list.getCompound(i));
            doAddNetwork(net);
        }
    }

    private void saveNetwork(CompoundTag tag) {
        ListTag list = new ListTag();
        for (WirelessNet net : netList) {
            if (!net.isDisposed()) {
                list.add(net.toNBT());
            }
        }
        tag.put("networks", list);
    }

    // ==================== 节点连接数据 ====================

    final Map<Object, NodeConn> nodeLookup = new HashMap<>();
    final Set<NodeConn> nodeList = new HashSet<>();
    private final Set<NodeConn> nToRemove = new HashSet<>();

    public NodeConn getNodeConnection(IWirelessNode node) {
        if (!(node instanceof BlockEntity)) return null;
        VNNode vnn = new VNNode(node);
        NodeConn ret = privateGetNodeConn(vnn);
        if (ret == null) {
            doAddNode(ret = new NodeConn(this, vnn));
            setDirty();
        }
        return ret;
    }

    /** Read-only lookup used by discovery/UI code; never creates an empty
     * connection as a side effect. */
    public NodeConn getExistingNodeConnection(IWirelessNode node) {
        if (!(node instanceof BlockEntity)) return null;
        return privateGetNodeConn(new VNNode(node));
    }

    public NodeConn getNodeConnection(IWirelessUser user) {
        if (!(user instanceof BlockEntity)) return null;
        if (user instanceof IWirelessGenerator) {
            return privateGetNodeConn(new VNGenerator((IWirelessGenerator) user));
        } else if (user instanceof IWirelessReceiver) {
            return privateGetNodeConn(new VNReceiver((IWirelessReceiver) user));
        }
        return null;
    }

    private NodeConn privateGetNodeConn(Object key) {
        NodeConn ret = nodeLookup.get(key);
        if (ret != null && ret.validate()) {
            return ret;
        }
        return null;
    }

    private void doAddNode(NodeConn conn) {
        nodeList.add(conn);
        nodesByChunk.computeIfAbsent(conn.ownerChunk(), key -> new HashSet<>()).add(conn);
        if (conn.ownerLoaded()) {
            activeNodes.add(conn);
            awakeNodes.add(conn);
        }
        conn.onAdded(this);
    }

    private void doRemoveNode(NodeConn conn) {
        nodeList.remove(conn);
        activeNodes.remove(conn);
        awakeNodes.remove(conn);
        var owners = nodesByChunk.get(conn.ownerChunk());
        if (owners != null && owners.remove(conn) && owners.isEmpty()) nodesByChunk.remove(conn.ownerChunk());
        conn.onCleanup(this);
        setDirty();
    }

    private void loadNode(CompoundTag tag) {
        if (!tag.contains("list")) return;
        ListTag list = tag.getList("list", 10);
        for (int i = 0; i < list.size(); ++i) {
            doAddNode(new NodeConn(this, list.getCompound(i)));
        }
    }

    private void saveNode(CompoundTag tag) {
        ListTag list = new ListTag();
        for (NodeConn c : nodeList) {
            if (!c.isDisposed()) {
                list.add(c.toNBT());
            }
        }
        tag.put("list", list);
    }

    // ==================== Tick ====================

    public void tick() {
        int revision = MachineConfig.revision();
        if (++ticks % RECHECK_TICKS == 0 || revision != machineConfigRevision) wakeAll();
        machineConfigRevision = revision;
        tickNetwork();
        tickNode();
    }

    private void tickNetwork() {
        if (!toRemove.isEmpty()) {
            for (WirelessNet net : toRemove) {
                doRemoveNetwork(net);
            }
            toRemove.clear();
        }
        if (awakeNetworks.isEmpty()) return;

        for (WirelessNet net : new ArrayList<>(awakeNetworks)) {
            if (net.isDisposed()) {
                toRemove.add(net);
            } else {
                net.level = level;
                net.tick();
            }
        }
    }

    private void tickNode() {
        if (!nToRemove.isEmpty()) {
            for (NodeConn nc : nToRemove) {
                doRemoveNode(nc);
            }
            nToRemove.clear();
        }
        if (awakeNodes.isEmpty()) return;

        // A provider callback may create a connection while this tick runs.
        for (NodeConn conn : new ArrayList<>(awakeNodes)) {
            if (conn.isDisposed()) {
                nToRemove.add(conn);
            } else {
                conn.tick();
            }
        }
    }

    // ==================== SavedData ====================

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        CompoundTag netTag = new CompoundTag();
        saveNetwork(netTag);
        tag.put("net", netTag);

        CompoundTag nodeTag = new CompoundTag();
        saveNode(nodeTag);
        tag.put("node", nodeTag);

        return tag;
    }

}
