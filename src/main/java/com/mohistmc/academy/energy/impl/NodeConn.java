package com.mohistmc.academy.energy.impl;

import com.mohistmc.academy.energy.api.block.IWirelessGenerator;
import com.mohistmc.academy.energy.api.block.IWirelessNode;
import com.mohistmc.academy.energy.api.block.IWirelessReceiver;
import com.mohistmc.academy.energy.impl.VBlocks.VBlock;
import com.mohistmc.academy.energy.impl.VBlocks.VNGenerator;
import com.mohistmc.academy.energy.impl.VBlocks.VNNode;
import com.mohistmc.academy.energy.impl.VBlocks.VNReceiver;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

/**
 * 节点连接 —— 一个节点 + M 个发电机 + K 个接收器。
 * 每 tick 先从发电机收集能量到节点，再从节点分配能量到接收器；什么都不动时休眠，直到某个端点变化。
 */
public class NodeConn implements Sleeper {

    private static final Logger LOGGER = LogUtils.getLogger();

    private final WiWorldData data;
    private final VNNode node;

    private boolean disposed = false;
    /** 这一 tick 里有机器连上或断开过，结果还不稳定，不能休眠。 */
    private boolean relinked;
    private final List<VNReceiver> receivers = new ArrayList<>();
    private final List<VNGenerator> generators = new ArrayList<>();

    public NodeConn(WiWorldData data, VNNode node) {
        this.data = data;
        this.node = node;
    }

    public NodeConn(WiWorldData data, CompoundTag tag) {
        this.data = data;
        this.node = new VNNode(tag.getCompound("node"));

        ListTag recList = tag.getList("receivers", 10);
        for (int i = 0; i < recList.size(); ++i) {
            VNReceiver receiver = new VNReceiver(recList.getCompound(i));
            if (!receivers.contains(receiver)) receivers.add(receiver);
            NodeConn previous = data.nodeLookup.put(receiver, this);
            if (previous != null && previous != this) previous.unlinkReceiver(receiver);
        }

        ListTag genList = tag.getList("generators", 10);
        for (int i = 0; i < genList.size(); ++i) {
            VNGenerator generator = new VNGenerator(genList.getCompound(i));
            if (!generators.contains(generator)) generators.add(generator);
            NodeConn previous = data.nodeLookup.put(generator, this);
            if (previous != null && previous != this) previous.unlinkGenerator(generator);
        }
    }

    // ==================== NBT ====================

    CompoundTag toNBT() {
        Level level = getLevel();
        CompoundTag ret = new CompoundTag();

        ListTag list = new ListTag();
        for (VNReceiver r : receivers) {
            if (data.nodeLookup.get(r) == this
                    && (!r.isLoaded(level) || r.get(level) != null)) {
                list.add(r.toNBT());
            }
        }
        ret.put("receivers", list);

        list = new ListTag();
        for (VNGenerator g : generators) {
            if (data.nodeLookup.get(g) == this
                    && (!g.isLoaded(level) || g.get(level) != null)) {
                list.add(g.toNBT());
            }
        }
        ret.put("generators", list);

        ret.put("node", node.toNBT());
        return ret;
    }

    // ==================== 生命周期 ====================

    public void dispose() {
        if (disposed) return;
        disposed = true;
        data.queueRemoval(this);
        data.setDirty();
    }
    public boolean isDisposed() { return disposed; }
    long ownerChunk() { return node.chunkKey(); }
    boolean ownerLoaded() { return node.isLoaded(getLevel()); }

    void onAdded(WiWorldData data) {
        data.nodeLookup.put(node, this);
    }

    void onCleanup(WiWorldData data) {
        // A user may already have been rebound to a newer NodeConn while this
        // old connection is waiting for its cleanup tick.  Conditional remove
        // prevents the old connection from deleting the new authoritative
        // lookup entry for the same virtual block.
        data.nodeLookup.remove(node, this);
        for (VNGenerator gen : generators) data.nodeLookup.remove(gen, this);
        for (VNReceiver rec : receivers) data.nodeLookup.remove(rec, this);
    }

    boolean validate() {
        Level level = getLevel();
        if (!disposed && node.isLoaded(level)) {
            if (node.get(level) == null || (generators.isEmpty() && receivers.isEmpty())) {
                dispose();
            }
        }
        return !disposed;
    }

    // ==================== 添加/移除 ====================

    boolean addReceiver(VNReceiver receiver) {
        if (receiver == null || disposed) return false;
        if (receivers.contains(receiver) && data.nodeLookup.get(receiver) == this) return true;
        if (getLoad() >= getCapacity() || !checkRange(receiver)) return false;
        NodeConn old = data.nodeLookup.get(receiver);
        if (old != null) old.unlinkReceiver(receiver);
        // Iteration uses a snapshot, so A -> B -> A during an energy callback
        // can replace the authoritative edge immediately without duplicates.
        if (!receivers.contains(receiver)) receivers.add(receiver);
        data.nodeLookup.put(receiver, this);
        changed();
        return true;
    }

    /** Unlink exactly one machine; all other machines keep their connection. */
    public boolean unlinkReceiver(VNReceiver receiver) {
        if (receiver == null) return false;
        data.nodeLookup.remove(receiver, this);
        boolean removed = receivers.removeIf(receiver::equals);
        if (removed) changed();
        return removed;
    }

    boolean addGenerator(VNGenerator generator) {
        if (generator == null || disposed) return false;
        if (generators.contains(generator) && data.nodeLookup.get(generator) == this) return true;
        if (getLoad() >= getCapacity() || !checkRange(generator)) return false;
        NodeConn old = data.nodeLookup.get(generator);
        if (old != null) old.unlinkGenerator(generator);
        if (!generators.contains(generator)) generators.add(generator);
        data.nodeLookup.put(generator, this);
        changed();
        return true;
    }

    public boolean unlinkGenerator(VNGenerator generator) {
        if (generator == null) return false;
        data.nodeLookup.remove(generator, this);
        boolean removed = generators.removeIf(generator::equals);
        if (removed) changed();
        return removed;
    }

    /** 连着的机器变了：要存档，也要重新检查。 */
    private void changed() {
        relinked = true;
        data.setDirty();
        wake();
    }

    private boolean checkRange(VBlock<?> block) {
        IWirelessNode inode = node.get(getLevel());
        if (inode == null) return false;
        double range = Math.min(EnergyBoundary.nonNegative(inode.getRange()), 256);
        return block.distSq(node) <= range * range;
    }

    // ==================== Accessors ====================

    public IWirelessNode getNode() {
        return node.get(getLevel());
    }

    private Level getLevel() {
        return data.level;
    }

    public int getLoad() {
        return receivers.size() + generators.size();
    }

    public int getCapacity() {
        Level level = getLevel();
        IWirelessNode inode = level == null ? null : node.get(getLevel());
        return inode == null ? EnergyBoundary.MAX_CONNECTIONS : EnergyBoundary.capacity(inode.getCapacity());
    }

    // ==================== Tick ====================

    @Override
    public void wake() { data.wake(this); }

    void tick() {
        if (disposed) return;
        Level level = getLevel();
        IWirelessNode hub = node.get(level);
        if (hub == null) {
            if (node.isLoaded(level)) dispose();
            return;
        }
        if (generators.isEmpty() && receivers.isEmpty()) {
            dispose();
            return;
        }
        relinked = false;
        boolean idle = collect(hub, level);
        idle &= distribute(hub, level);
        if (idle && !relinked && !disposed && watchEndpoints(hub, level)) data.sleep(this);
    }

    private boolean watchEndpoints(IWirelessNode hub, Level level) {
        if (!SleepAware.watch(hub, this)) return false;
        for (VNGenerator generator : generators) if (!SleepAware.watch(generator.get(level), this)) return false;
        for (VNReceiver receiver : receivers) if (!SleepAware.watch(receiver.get(level), this)) return false;
        return true;
    }

    // Callbacks may unlink/rebind users or create another connection. Each
    // endpoint present at the start of a phase is considered at most once.

    /**
     * 从发电机收集能量。返回 true 表示每个发电机都已加载，而且什么都没动；
     * 端点不变的话下一 tick 的结果也一样，和检查的先后顺序无关。
     */
    private boolean collect(IWirelessNode hub, Level level) {
        if (generators.isEmpty()) return true;
        double transferLeft = EnergyBoundary.transfer(hub.getBandwidth());
        if (transferLeft <= 0) return false;
        double max = EnergyBoundary.energy(hub.getMaxEnergy());
        boolean idle = true;
        List<VNGenerator> order = data.shuffled(generators, node.hashCode());
        for (int i = 0; i < order.size() && transferLeft > 0 && !disposed; i++) {
            VNGenerator generator = order.get(i);
            IWirelessGenerator source = data.nodeLookup.get(generator) == this ? generator.get(level) : null;
            if (source == null) {
                idle = false;
                if (data.nodeLookup.get(generator) == this && generator.isLoaded(level)) unlinkGenerator(generator);
                continue;
            }
            double current = EnergyBoundary.bounded(hub.getEnergy(), max);
            double required = Math.min(transferLeft,
                    Math.min(EnergyBoundary.transfer(source.getBandwidth()), max - current));
            if (required <= 0) continue;
            double raw = source.getProvidedEnergy(required);
            double amount = EnergyBoundary.bounded(raw, required);
            if (raw != amount) LOGGER.warn("Energy input overflow for generator {}", source);
            if (amount <= 0) continue;
            idle = false;
            hub.setEnergy(current + amount);
            transferLeft -= amount;
        }
        return idle;
    }

    /** 把能量分给用电机器；返回值和 {@link #collect} 相同。 */
    private boolean distribute(IWirelessNode hub, Level level) {
        if (receivers.isEmpty()) return true;
        double transferLeft = EnergyBoundary.transfer(hub.getBandwidth());
        if (transferLeft <= 0) return false;
        double max = EnergyBoundary.energy(hub.getMaxEnergy());
        boolean idle = true;
        List<VNReceiver> order = data.shuffled(receivers, node.hashCode());
        for (int i = 0; i < order.size() && transferLeft > 0 && !disposed; i++) {
            VNReceiver receiver = order.get(i);
            IWirelessReceiver target = data.nodeLookup.get(receiver) == this ? receiver.get(level) : null;
            if (target == null) {
                idle = false;
                if (data.nodeLookup.get(receiver) == this && receiver.isLoaded(level)) unlinkReceiver(receiver);
                continue;
            }
            double current = EnergyBoundary.bounded(hub.getEnergy(), max);
            double give = Math.min(current,
                    Math.min(transferLeft, EnergyBoundary.transfer(target.getBandwidth())));
            if (give > 0) give = Math.min(EnergyBoundary.transfer(target.getRequiredEnergy()), give);
            if (give <= 0) continue;
            double remainder = EnergyBoundary.bounded(target.injectEnergy(give), give);
            double accepted = give - remainder;
            if (accepted <= 0) continue;
            idle = false;
            hub.setEnergy(current - accepted);
            transferLeft -= accepted;
        }
        return idle;
    }
}
