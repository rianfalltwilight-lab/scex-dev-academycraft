package com.mohistmc.academy.energy.impl;

import com.mohistmc.academy.energy.api.block.IWirelessGenerator;
import com.mohistmc.academy.energy.api.block.IWirelessMatrix;
import com.mohistmc.academy.energy.api.block.IWirelessNode;
import com.mohistmc.academy.energy.api.block.IWirelessReceiver;
import com.mohistmc.academy.energy.api.block.IWirelessTile;
import com.mohistmc.academy.utils.LoadedChunks;
import it.unimi.dsi.fastutil.HashCommon;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 虚拟方块 —— 用坐标定位方块实体，支持延迟加载。
 * 替代旧版 LambdaLib2 的世界查找。
 */
public final class VBlocks {

    private VBlocks() {}

    /**
     * 虚拟方块基类。
     */
    public static abstract class VBlock<T extends IWirelessTile> {

        protected final int x, y, z;
        private final BlockPos pos;
        private final int hash;
        /** 上次找到的方块实体；它被移除后重新查。 */
        private BlockEntity resolved;

        protected VBlock(BlockEntity be) {
            this(be.getBlockPos());
        }

        protected VBlock(CompoundTag tag) {
            this(new BlockPos(tag.getInt("x"), tag.getInt("y"), tag.getInt("z")));
        }

        private VBlock(BlockPos pos) {
            this.pos = pos.immutable();
            x = pos.getX();
            y = pos.getY();
            z = pos.getZ();
            hash = (int) HashCommon.mix(pos.asLong());
        }

        public double distSq(VBlock<?> another) {
            double dx = another.x - x, dy = another.y - y, dz = another.z - z;
            return dx * dx + dy * dy + dz * dz;
        }

        long chunkKey() { return ChunkPos.asLong(x >> 4, z >> 4); }

        public boolean isLoaded(Level level) {
            return level != null && LoadedChunks.contains(level, pos);
        }

        @SuppressWarnings("unchecked")
        public T get(Level level) {
            // A registry lookup must never act as a chunk ticket. Even matrix
            // and owning-node endpoints may be unloaded during UI/removal calls.
            if (!isLoaded(level)) return null;
            BlockEntity be = resolved;
            if (be == null || be.isRemoved() || be.getLevel() != level) {
                be = level.getBlockEntity(pos);
                resolved = be = be != null && isAcceptable(be) ? be : null;
            }
            return (T) be;
        }

        public CompoundTag toNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("x", x);
            tag.putInt("y", y);
            tag.putInt("z", z);
            return tag;
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object obj) {
            if (obj == null || obj.getClass() != this.getClass())
                return false;
            VBlock<?> vb = (VBlock<?>) obj;
            return vb.x == x && vb.y == y && vb.z == z;
        }

        @Override
        public String toString() {
            return getClass().getSimpleName() + "[" + x + ", " + y + ", " + z + "]";
        }

        protected abstract boolean isAcceptable(BlockEntity be);
    }

    // ==================== 网络虚拟块 ====================

    public static final class VWMatrix extends VBlock<IWirelessMatrix> {
        public VWMatrix(IWirelessMatrix matrix) {
            super((BlockEntity) matrix);
        }
        public VWMatrix(CompoundTag tag) {
            super(tag);
        }
        @Override
        protected boolean isAcceptable(BlockEntity be) {
            return be instanceof IWirelessMatrix;
        }
    }

    public static final class VWNode extends VBlock<IWirelessNode> {
        public VWNode(IWirelessNode node) {
            super((BlockEntity) node);
        }
        public VWNode(CompoundTag tag) {
            super(tag);
        }
        @Override
        protected boolean isAcceptable(BlockEntity be) {
            return be instanceof IWirelessNode;
        }
    }

    // ==================== 节点连接虚拟块 ====================

    public static final class VNNode extends VBlock<IWirelessNode> {
        public VNNode(IWirelessNode node) {
            super((BlockEntity) node);
        }
        public VNNode(CompoundTag tag) {
            super(tag);
        }
        @Override
        protected boolean isAcceptable(BlockEntity be) {
            return be instanceof IWirelessNode;
        }
    }

    public static final class VNGenerator extends VBlock<IWirelessGenerator> {
        public VNGenerator(IWirelessGenerator gen) {
            super((BlockEntity) gen);
        }
        public VNGenerator(CompoundTag tag) {
            super(tag);
        }
        @Override
        protected boolean isAcceptable(BlockEntity be) {
            return be instanceof IWirelessGenerator;
        }
    }

    public static final class VNReceiver extends VBlock<IWirelessReceiver> {
        public VNReceiver(IWirelessReceiver rec) {
            super((BlockEntity) rec);
        }
        public VNReceiver(CompoundTag tag) {
            super(tag);
        }
        @Override
        protected boolean isAcceptable(BlockEntity be) {
            return be instanceof IWirelessReceiver;
        }
    }
}
