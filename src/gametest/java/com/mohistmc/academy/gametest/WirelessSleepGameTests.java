package com.mohistmc.academy.gametest;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.config.MachineConfig;
import com.mohistmc.academy.energy.api.block.IWirelessGenerator;
import com.mohistmc.academy.energy.api.block.IWirelessNode;
import com.mohistmc.academy.energy.api.block.IWirelessReceiver;
import com.mohistmc.academy.energy.impl.NodeConn;
import com.mohistmc.academy.energy.impl.WiWorldData;
import com.mohistmc.academy.energy.impl.WirelessNet;
import com.mohistmc.academy.energy.impl.WirelessSystem;
import com.mohistmc.academy.world.AcademyBlocks;
import com.mohistmc.academy.world.AcademyItems;
import com.mohistmc.academy.world.block.entity.AbilityInterfererBlockEntity;
import com.mohistmc.academy.world.block.entity.DevMachineBlockEntity;
import com.mohistmc.academy.world.block.entity.EnergyBridgeOutputBlockEntity;
import com.mohistmc.academy.world.block.entity.MatrixBlockEntity;
import com.mohistmc.academy.world.block.entity.MetalFomerBlockEntity;
import com.mohistmc.academy.world.block.entity.NodeBlockEntity;
import com.mohistmc.academy.world.block.entity.SolarGenBlockEntity;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 空闲的无线网络会休眠；休眠不能让任何能量晚到、少到或者多出来。 */
@GameTestHolder(AcademyCraft.MODID)
@PrefixGameTestTemplate(false)
public final class WirelessSleepGameTests {
    private static final String BATCH = "wireless_sleep";
    private static final int NODES = 3, TICKS = 1500;
    private static final int ACTIONS = 15;

    private WirelessSleepGameTests() {}

    /** 同一套随机操作跑两遍：一遍每 tick 强制叫醒全部网络，一遍允许休眠；每 tick 每台机器的能量必须完全相同。 */
    @GameTest(template = "empty", batch = BATCH)
    public static void sleepingNetworksMoveExactlyTheSameEnergy(GameTestHelper h) throws Exception {
        int slept = 0;
        Set<Integer> used = new TreeSet<>();
        for (int seed = 1; seed <= 6; seed++) {
            var always = new Run(h, seed, true).play();
            var sleeping = new Run(h, seed, false).play();
            for (int tick = 0; tick < TICKS; tick++) {
                check(always.log.get(tick).equals(sleeping.log.get(tick)), "seed " + seed + " tick " + tick
                        + " differs after " + sleeping.actions.get(tick)
                        + "\n  awake    " + always.log.get(tick) + "\n  sleeping " + sleeping.log.get(tick));
            }
            slept += sleeping.sleepingTicks;
            used.addAll(sleeping.used);
        }
        check(used.size() == ACTIONS, "some changes were never tried: " + used);
        check(slept > TICKS, "networks hardly ever slept: " + slept + " of " + 6 * TICKS);
        h.succeed();
    }

    /** 别的模组直接实现接口的机器不会通知变化，连着它的节点不能休眠。 */
    @GameTest(template = "empty", batch = BATCH)
    public static void foreignMachinesKeepTheirNodeAwake(GameTestHelper h) throws Exception {
        ServerLevel level = h.getLevel();
        BlockPos nodePos = h.absolutePos(new BlockPos(2, 2, 2)), foreignPos = nodePos.east();
        level.setBlock(nodePos, AcademyBlocks.NODE_BASIC.get().defaultBlockState(), 3);
        level.setBlock(foreignPos, Blocks.CHEST.defaultBlockState(), 3);
        var foreign = new ForeignReceiver(foreignPos);
        level.setBlockEntity(foreign);
        var node = (NodeBlockEntity) level.getBlockEntity(nodePos);
        node.setEnergy(1000);
        check(WirelessSystem.linkReceiver(level, node, foreign, false, ""), "foreign receiver did not link");
        var data = WiWorldData.get(level);
        for (int i = 0; i < 10; i++) data.tick();
        check(foreign.received == 0 && node.getEnergy() == 1000, "energy moved without demand");
        foreign.wanted = 30;
        data.tick();
        check(foreign.received == 30 && node.getEnergy() == 970, "foreign receiver had to wait: " + foreign.received);
        level.setBlock(nodePos, Blocks.AIR.defaultBlockState(), 3);
        h.succeed();
    }

    /** 方块实体不经过拆除流程就消失时，休眠的连接也要马上清掉它，不能留到同一位置的新机器上。 */
    @GameTest(template = "empty", batch = BATCH)
    public static void vanishedMachinesWakeTheirNode(GameTestHelper h) throws Exception {
        var run = new Run(h, 1, false);
        for (int i = 0; i < 40; i++) run.data.tick();
        check(run.asleep(), "idle network did not fall asleep");
        BlockPos at = run.formers.getFirst();
        NodeConn conn = run.data.getNodeConnection(run.at(at, MetalFomerBlockEntity.class));
        int before = conn.getLoad();
        run.vanish(at);
        run.data.tick();
        check(conn.getLoad() == before - 1, "vanished machine is still linked");
        BlockPos matrix = run.matrix;
        run.vanish(matrix);
        run.data.tick();
        run.data.tick();
        check(WirelessSystem.getNetwork(run.level, run.at(run.nodes.getFirst(), NodeBlockEntity.class)) == null,
                "network outlived its matrix");
        run.clear();
        h.succeed();
    }

    /** 不属于本模组的用电机器：没有实现 SleepAware。 */
    private static final class ForeignReceiver extends BlockEntity implements IWirelessReceiver {
        double wanted, received;

        ForeignReceiver(BlockPos pos) { super(BlockEntityType.CHEST, pos, Blocks.CHEST.defaultBlockState()); }

        @Override public double getRequiredEnergy() { return wanted; }
        @Override public double injectEnergy(double amount) {
            double taken = Math.min(wanted, amount);
            wanted -= taken;
            received += taken;
            return amount - taken;
        }
        @Override public double pullEnergy(double amount) { return 0; }
        @Override public double getBandwidth() { return 1000; }
    }

    /** 一个矩阵、三个节点；每个节点一台太阳能、两台成型机，另有开发机、干扰器和能源输出桥。 */
    private static final class Run {
        final ServerLevel level;
        final WiWorldData data;
        final Random random;
        final boolean forceAwake;
        final BlockPos matrix;
        final List<BlockPos> nodes = new ArrayList<>(), solars = new ArrayList<>(), formers = new ArrayList<>();
        final BlockPos developer, interferer, bridge;
        final List<BlockPos> everything = new ArrayList<>();
        final List<String> log = new ArrayList<>(), actions = new ArrayList<>();
        final Set<Integer> used = new TreeSet<>();
        final int nodeMax = MachineConfig.NODE_BASIC.maxEnergy.configured();
        final double formerMax = MachineConfig.FORMER_BUFFER.configured();
        String last = "start";
        boolean unloaded;
        int sleepingTicks;

        Run(GameTestHelper h, int seed, boolean forceAwake) throws Exception {
            level = h.getLevel();
            data = WiWorldData.get(level);
            random = new Random(seed);
            this.forceAwake = forceAwake;
            field(WiWorldData.class, "ticks").setLong(data, 0);
            BlockPos origin = h.absolutePos(new BlockPos(1, 2, 1));
            matrix = place(origin, AcademyBlocks.MATRIX.get());
            var core = at(matrix, MatrixBlockEntity.class);
            core.getItems().set(MatrixBlockEntity.CORE_SLOT, new ItemStack(AcademyItems.MAT_CORE_0.get()));
            for (int slot = MatrixBlockEntity.PLATE_SLOT_0; slot <= MatrixBlockEntity.PLATE_SLOT_2; slot++)
                core.getItems().set(slot, new ItemStack(AcademyItems.CONSTRAINT_PLATE.get()));
            core.setInitialized(true);
            core.setSSID("sleep");
            check(WirelessSystem.createNetwork(level, core, "sleep", ""), "no network");
            for (int n = 0; n < NODES; n++) {
                BlockPos node = place(origin.offset(2, 0, 2 * n), AcademyBlocks.NODE_BASIC.get());
                nodes.add(node);
                check(WirelessSystem.linkNode(level, core, at(node, NodeBlockEntity.class), ""), "node did not link");
                solars.add(place(origin.offset(3, 0, 2 * n), AcademyBlocks.SOLAR_GEN.get()));
                formers.add(place(origin.offset(4, 0, 2 * n), AcademyBlocks.METAL_FORMER.get()));
                formers.add(place(origin.offset(5, 0, 2 * n), AcademyBlocks.METAL_FORMER.get()));
                link(node, solars.getLast());
                link(node, formers.get(2 * n));
                link(node, formers.get(2 * n + 1));
            }
            developer = place(origin.offset(2, 2, 0), AcademyBlocks.DEV_NORMAL.get());
            interferer = place(origin.offset(2, 2, 2), AcademyBlocks.ABILITY_INTERFERER.get());
            bridge = place(origin.offset(2, 2, 4), AcademyBlocks.RF_OUTPUT.get());
            link(nodes.get(0), developer);
            link(nodes.get(1), interferer);
            link(nodes.get(2), bridge);
        }

        Run play() throws Exception {
            try {
                for (int tick = 0; tick < TICKS; tick++) {
                    // 每 300 tick 留一段安静的时间，让网络有机会睡着。
                    if (tick % 300 < 170 && random.nextInt(5) == 0) act();
                    if (forceAwake) method(WiWorldData.class, "wakeAll").invoke(data);
                    data.tick();
                    log.add(state());
                    actions.add(last);
                    if (asleep()) sleepingTicks++;
                }
            } finally {
                MachineConfig.NODE_BASIC.maxEnergy.set(nodeMax);
                MachineConfig.FORMER_BUFFER.set(formerMax);
                clear();
            }
            return this;
        }

        private void act() {
            int action = random.nextInt(ACTIONS), n = random.nextInt(NODES), f = random.nextInt(formers.size());
            int amount = 1 + random.nextInt(900);
            used.add(action);
            last = "action " + action + " node " + n + " former " + f + " amount " + amount;
            BlockPos node = nodes.get(n), former = formers.get(f), solar = solars.get(n);
            var nodeEntity = at(node, NodeBlockEntity.class);
            switch (action) {
                case 0 -> at(former, MetalFomerBlockEntity.class).pullEnergy(amount);
                case 1 -> at(solar, SolarGenBlockEntity.class).setEnergy(amount);
                case 2 -> nodeEntity.setEnergy(amount * 15.5);
                case 3 -> at(developer, DevMachineBlockEntity.class).extractEnergy(amount, false);
                case 4 -> at(interferer, AbilityInterfererBlockEntity.class).setEnergy(amount);
                case 5 -> at(bridge, EnergyBridgeOutputBlockEntity.class).pullEnergy(amount);
                case 6 -> {
                    // 拆掉重放，再连到同一个节点。
                    level.setBlock(former, Blocks.AIR.defaultBlockState(), 3);
                    level.setBlock(former, AcademyBlocks.METAL_FORMER.get().defaultBlockState(), 3);
                    link(node, former);
                }
                case 7 -> WirelessSystem.unlinkUser(level, at(solar, SolarGenBlockEntity.class));
                case 8 -> link(node, solar);
                case 9 -> WirelessSystem.unlinkNode(level, at(matrix, MatrixBlockEntity.class), nodeEntity);
                case 10 -> WirelessSystem.linkNode(level, at(matrix, MatrixBlockEntity.class), nodeEntity, "");
                case 11 -> MachineConfig.NODE_BASIC.maxEnergy.set(nodeMax - (amount % 3) * 4000);
                case 12 -> MachineConfig.FORMER_BUFFER.set(formerMax + (amount % 3) * 500);
                case 13 -> {
                    // 和 /data merge 一样直接改存档数据。
                    CompoundTag tag = nodeEntity.saveWithoutMetadata(level.registryAccess());
                    tag.putDouble("node_energy", amount * 3.25);
                    nodeEntity.loadWithComponents(tag, level.registryAccess());
                    nodeEntity.setChanged();
                }
                case 14 -> {
                    var chunk = level.getChunkAt(matrix);
                    if (unloaded) WirelessSystem.onChunkLoad(new ChunkEvent.Load(chunk, false));
                    else WirelessSystem.onChunkUnload(new ChunkEvent.Unload(chunk));
                    unloaded = !unloaded;
                }
                default -> throw new IllegalStateException();
            }
        }

        private String state() throws Exception {
            StringBuilder out = new StringBuilder();
            for (BlockPos pos : nodes) out.append(at(pos, NodeBlockEntity.class).getEnergy()).append(' ');
            for (BlockPos pos : solars) out.append(at(pos, SolarGenBlockEntity.class).getStoredEnergy()).append(' ');
            for (BlockPos pos : formers) out.append(at(pos, MetalFomerBlockEntity.class).getEnergy()).append(' ');
            out.append(at(developer, DevMachineBlockEntity.class).getEnergyStored()).append(' ')
                    .append(at(interferer, AbilityInterfererBlockEntity.class).getEnergyStored()).append(' ')
                    .append(at(bridge, EnergyBridgeOutputBlockEntity.class).getStoredFe()).append(" buffer ")
                    .append(field(WirelessNet.class, "buffer").getDouble(network()));
            return out.toString();
        }

        WirelessNet network() { return data.getNetwork(at(matrix, MatrixBlockEntity.class)); }

        boolean asleep() throws Exception {
            var networks = (Set<?>) field(WiWorldData.class, "awakeNetworks").get(data);
            var connections = (Set<?>) field(WiWorldData.class, "awakeNodes").get(data);
            if (networks.contains(network())) return false;
            for (BlockPos pos : nodes)
                if (connections.contains(data.getExistingNodeConnection(at(pos, NodeBlockEntity.class)))) return false;
            return !unloaded;
        }

        private BlockPos place(BlockPos pos, Block block) {
            level.setBlock(pos, block.defaultBlockState(), 3);
            everything.add(pos);
            return pos;
        }

        /** 像某些改地形的工具那样直接改区块数据，不触发方块的拆除回调。 */
        void vanish(BlockPos pos) {
            var chunk = level.getChunkAt(pos);
            chunk.getSection(chunk.getSectionIndex(pos.getY()))
                    .setBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, Blocks.AIR.defaultBlockState());
            level.removeBlockEntity(pos);
        }

        private void link(BlockPos node, BlockPos machine) {
            IWirelessNode hub = at(node, NodeBlockEntity.class);
            BlockEntity user = level.getBlockEntity(machine);
            if (user instanceof IWirelessGenerator generator) WirelessSystem.linkGenerator(level, hub, generator, false, "");
            else WirelessSystem.linkReceiver(level, hub, (IWirelessReceiver) user, false, "");
        }

        <T extends BlockEntity> T at(BlockPos pos, Class<T> type) { return type.cast(level.getBlockEntity(pos)); }

        void clear() {
            if (unloaded) WirelessSystem.onChunkLoad(new ChunkEvent.Load(level.getChunkAt(matrix), false));
            unloaded = false;
            for (BlockPos pos : everything) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            data.tick();
            data.tick();
        }
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static Method method(Class<?> owner, String name) throws ReflectiveOperationException {
        Method method = owner.getDeclaredMethod(name);
        method.setAccessible(true);
        return method;
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new GameTestAssertException(message);
    }
}
