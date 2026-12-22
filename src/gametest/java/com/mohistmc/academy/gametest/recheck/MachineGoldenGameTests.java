package com.mohistmc.academy.gametest.recheck;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.config.ACConfig;
import com.mohistmc.academy.config.BalanceProfile;
import com.mohistmc.academy.energy.api.block.IWirelessGenerator;
import com.mohistmc.academy.energy.api.block.IWirelessNode;
import com.mohistmc.academy.energy.api.block.IWirelessReceiver;
import com.mohistmc.academy.energy.api.block.IWirelessUser;
import com.mohistmc.academy.world.block.entity.AcademyContainerBlockEntity;
import com.mohistmc.academy.world.menu.AcademyMenu;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerSynchronizer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.payload.AdvancedOpenScreenPayload;

/**
 * 每种机器在两个平衡档下的全部对外行为：放置、旋转、右键、存档读写、发给客户端的数据、各面的能量/物品/流体接口、
 * 无线收发、菜单槽位和读数、连续运行、拆除掉落。结果和 {@code golden/machines.txt} 逐行比较。
 * 只用注册名和公开接口，不写死具体的类，这样重构类结构时测试本身不用改。
 *
 * <p>有意改变行为时，设环境变量 {@code ACADEMY_MACHINE_GOLDEN_OUT=文件} 跑一遍 GameTest，用输出替换那个文件，
 * 并在提交里说明每一处差别。
 */
@GameTestHolder(AcademyCraft.MODID)
@PrefixGameTestTemplate(false)
public final class MachineGoldenGameTests {
    private static final String GOLDEN = "/golden/machines.txt";
    private static final List<String> MACHINES = List.of("node_basic", "node_standard", "node_advanced", "solar_gen",
            "phase_gen", "cat_engine", "ability_interferer", "metal_former", "imag_fusor", "dev_normal",
            "dev_advanced", "windgen_base", "windgen_main", "matrix", "rf_input", "rf_output");
    private static final List<String> PROBES = List.of("academy:energy_unit", "academy:energy_unit_group",
            "academy:matter_unit_none", "academy:matter_unit_phase_liquid", "academy:mat_core_0", "academy:mat_core_2",
            "academy:constraint_plate", "academy:constraint_ingot", "academy:crystal_low", "academy:windgen_fan",
            "academy:magnetic_coil", "academy:factor_electromaster", "minecraft:iron_ore", "minecraft:stone");
    private static final Direction[] SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH};
    private static final UUID OWNER = UUID.fromString("0f0e0d0c-0b0a-4908-8706-050403020100");
    private static final UUID STRANGER = UUID.fromString("1f1e1d1c-1b1a-4918-9716-151413121110");

    private final GameTestHelper helper;
    private final ServerLevel level;
    private final BlockPos pos;
    private final String id;
    private final Block block;
    private final String tag;
    private final List<String> lines;
    private final RecheckPlayers.Session owner;
    private final RecheckPlayers.Session stranger;

    private MachineGoldenGameTests(GameTestHelper helper, BlockPos pos, String id, String profile, List<String> lines,
                                   RecheckPlayers.Session owner, RecheckPlayers.Session stranger) {
        this.helper = helper;
        this.level = helper.getLevel();
        this.pos = pos;
        this.id = id;
        this.block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, id));
        this.tag = profile + " " + id + " ";
        this.lines = lines;
        this.owner = owner;
        this.stranger = stranger;
    }

    // 单独一批：每 tick 跑一台机器，还会临时改游戏时间、天气和平衡档。
    @GameTest(template = "empty", batch = "machine_golden", timeoutTicks = 400)
    public static void everyMachineBehavesAsBefore(GameTestHelper helper) {
        var lines = new ArrayList<String>();
        int delay = 1;
        for (BalanceProfile profile : new BalanceProfile[]{BalanceProfile.LEGACY, BalanceProfile.MODERN}) {
            for (String id : MACHINES) helper.runAfterDelay(delay++, () -> run(helper, id, profile, lines));
        }
        helper.runAfterDelay(delay + 1, () -> {
            compare(helper, lines);
            helper.succeed();
        });
    }

    private static void run(GameTestHelper helper, String id, BalanceProfile profile, List<String> lines) {
        ServerLevel level = helper.getLevel();
        var data = (ServerLevelData) level.getLevelData();
        long gameTime = data.getGameTime(), dayTime = data.getDayTime();
        var before = ACConfig.Server.BALANCE_PROFILE.get();
        var owner = RecheckPlayers.connect(helper, new GameProfile(OWNER, "GoldenOwner"));
        var stranger = RecheckPlayers.connect(helper, new GameProfile(STRANGER, "GoldenStranger"));
        try {
            ACConfig.Server.BALANCE_PROFILE.set(profile);
            data.setGameTime(1000);
            data.setDayTime(6000);
            level.setWeatherParameters(100000, 0, false, false);
            BlockPos pos = helper.absolutePos(new BlockPos(32, 2, 32));
            for (var session : List.of(owner, stranger)) session.listen(AdvancedOpenScreenPayload.TYPE);
            new MachineGoldenGameTests(helper, pos, id, profile.name(), lines, owner, stranger).runAll();
        } finally {
            ACConfig.Server.BALANCE_PROFILE.set(before);
            data.setGameTime(gameTime);
            data.setDayTime(dayTime);
            owner.close();
            stranger.close();
        }
    }

    private void runAll() {
        placement();
        interaction();
        persistence();
        energyFaces();
        itemFaces();
        fluidFaces();
        wireless();
        menus();
        running();
        removal();
        clear();
    }

    private void add(String what, Object value) { lines.add(tag + what + " " + clean(String.valueOf(value))); }

    // ==================== 放置、旋转、右键 ====================

    private void placement() {
        for (Direction facing : new Direction[]{Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST}) {
            clear();
            place(facing.toYRot());
            add("placed " + facing, structure());
        }
        BlockState state = block.defaultBlockState();
        add("default", state);
        var turned = new ArrayList<String>();
        for (Rotation rotation : Rotation.values()) turned.add(state.rotate(rotation).toString());
        for (Mirror mirror : Mirror.values()) turned.add(state.mirror(mirror).toString());
        add("turned", turned.stream().map(text -> text.substring(text.indexOf('}') + 1)).toList());
        add("shape", state.getRenderShape() + " " + state.getShape(level, pos).bounds()
                + " comparator=" + state.hasAnalogOutputSignal());
        clear();
    }

    private void place(float yaw) {
        ServerPlayer player = owner.player();
        BlockPos floor = pos.below();
        level.setBlock(floor, Blocks.STONE.defaultBlockState(), 3);
        player.setPos(pos.getX() + .5, pos.getY() + 3, pos.getZ() + 4.5);
        player.setYRot(yaw);
        player.setXRot(20);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(block));
        var hit = new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false);
        player.getMainHandItem().getItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setPos(pos.getX() + .5, pos.getY() + 1, pos.getZ() + 2.5);
        stranger.player().setPos(pos.getX() + .5, pos.getY() + 1, pos.getZ() + 2.5);
    }

    private String structure() {
        var parts = new ArrayList<String>();
        for (BlockPos at : BlockPos.betweenClosed(pos.offset(-3, 0, -3), pos.offset(3, 5, 3))) {
            BlockState state = level.getBlockState(at);
            if (!isOurs(state)) continue;
            BlockEntity entity = level.getBlockEntity(at);
            parts.add(at.subtract(pos).toShortString() + "=" + state + (entity == null ? "" : typeOf(entity) + saved(entity)));
        }
        return parts.toString();
    }

    private void interaction() {
        for (boolean asOwner : new boolean[]{true, false}) {
            clear();
            place(0);
            var session = asOwner ? owner : stranger;
            session.drainPackets();
            String result = rightClick(session);
            add("used by " + (asOwner ? "owner" : "stranger"), result);
        }
        clear();
        level.setBlock(pos, block.defaultBlockState(), 3);
        owner.drainPackets();
        add("used without owner", rightClick(owner) + " then " + saved(machine()));
        level.getServer().getPlayerList().op(owner.player().getGameProfile());
        try {
            owner.drainPackets();
            add("used by op", rightClick(owner) + " then " + saved(machine()));
        } finally {
            level.getServer().getPlayerList().deop(owner.player().getGameProfile());
        }
        clear();
    }

    private String rightClick(RecheckPlayers.Session session) {
        ServerPlayer player = session.player();
        BlockState state = level.getBlockState(pos);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
        String result = state.useWithoutItem(level, player, hit).toString();
        var menu = player.containerMenu;
        String opened = menu == player.inventoryMenu ? "none"
                : BuiltInRegistries.MENU.getKey(menu.getType()) + " slots=" + menu.slots.size();
        var chat = new ArrayList<String>();
        for (Object packet : session.drainPackets()) {
            if (packet instanceof ClientboundSystemChatPacket message) chat.add(message.content().toString());
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof AdvancedOpenScreenPayload screen) {
                opened += " opening bytes=" + screen.additionalData().length;
            }
        }
        var provider = state.getMenuProvider(level, pos);
        player.closeContainer();
        return result + " menu=" + opened + " title=" + (provider == null ? "none" : provider.getDisplayName()) + " chat=" + chat;
    }

    // ==================== 存档 ====================

    private static CompoundTag content(String kind) {
        var tag = new CompoundTag();
        switch (kind) {
            case "empty" -> {}
            case "middle" -> {
                tag.putFloat("storedEnergy", 123.75F);
                tag.putDouble("energy", 345.25);
                tag.putInt("interfererEnergy", 456);
                tag.putInt("interfererRange", 40);
                tag.putInt("bridgeStoredFe", 1234);
                tag.putDouble("node_energy", 1234.5);
                tag.putString("node_name", "Golden");
                tag.putString("node_pass", "secret");
                tag.putString("ownerUUID", OWNER.toString());
                tag.putUUID("owner", OWNER);
                tag.putUUID("interfererOwner", OWNER);
                tag.putString("interfererOwnerName", "GoldenOwner");
                tag.putString("structureId", STRANGER.toString());
                tag.putInt("mode", 2);
                tag.putInt("workCounter", 3);
                tag.putInt("processingTime", 7);
                tag.putInt("fluidAmount", 2500);
                tag.putBoolean("structureComplete", true);
                tag.putBoolean("middleComplete", true);
                tag.putBoolean("working", true);
                tag.putDouble("generationRate", 9.25);
                tag.putString("ssid", "Net");
                tag.putString("password", "pw");
                tag.putInt("capacity", 16);
                tag.putDouble("bandwidth", 100);
                tag.putDouble("range", 48);
                tag.putBoolean("initialized", true);
            }
            case "huge" -> {
                tag.putFloat("storedEnergy", 1e12F);
                tag.putDouble("energy", 1e12);
                tag.putInt("interfererEnergy", Integer.MAX_VALUE);
                tag.putInt("interfererRange", Integer.MAX_VALUE);
                tag.putInt("bridgeStoredFe", Integer.MAX_VALUE);
                tag.putDouble("node_energy", 1e12);
                tag.putString("node_name", "n".repeat(300));
                tag.putString("node_pass", "p".repeat(300));
                tag.putInt("mode", 99);
                tag.putInt("workCounter", 1_000_000);
                tag.putInt("processingTime", Integer.MAX_VALUE);
                tag.putInt("fluidAmount", Integer.MAX_VALUE);
                tag.putDouble("generationRate", 1e12);
                tag.putInt("capacity", Integer.MAX_VALUE);
                tag.putDouble("bandwidth", 1e12);
                tag.putDouble("range", 1e12);
            }
            case "broken" -> {
                tag.putFloat("storedEnergy", Float.NaN);
                tag.putDouble("energy", Double.NaN);
                tag.putInt("interfererEnergy", -5);
                tag.putInt("interfererRange", -5);
                tag.putInt("bridgeStoredFe", -5);
                tag.putDouble("node_energy", Double.NEGATIVE_INFINITY);
                tag.putString("node_name", "");
                tag.putString("ownerUUID", "not-a-uuid");
                tag.putString("structureId", "not-a-uuid");
                tag.putInt("mode", -3);
                tag.putInt("workCounter", -9);
                tag.putInt("processingTime", -9);
                tag.putInt("fluidAmount", -9);
                tag.putDouble("generationRate", Double.NaN);
                tag.putInt("capacity", -4);
                tag.putDouble("bandwidth", Double.NaN);
                tag.putDouble("range", -4);
            }
            case "old" -> {
                tag.putInt("if_energy", 321);
                tag.putDouble("energy", 77);
                tag.putString("nodeName", "OldName");
                tag.putString("password", "oldpw");
                tag.putInt("fluidAmount", 1500);
            }
            default -> throw new IllegalArgumentException(kind);
        }
        return tag;
    }

    private void persistence() {
        for (String kind : List.of("empty", "middle", "huge", "broken", "old")) {
            BlockEntity machine = fresh(kind);
            add("load " + kind, saved(machine));
            BlockState placed = level.getBlockState(pos);
            // 没有比较器输出的方块，原版不会去读它的信号。
            int signal = placed.hasAnalogOutputSignal() ? placed.getAnalogOutputSignal(level, pos) : 0;
            add("client " + kind, machine.getUpdateTag(level.registryAccess()) + " packet=" + (machine.getUpdatePacket() != null)
                    + " signal=" + signal);
            // 存档再读一遍必须不变。
            var again = ((EntityBlock) block).newBlockEntity(pos, level.getBlockState(pos));
            again.setLevel(level);
            again.loadWithComponents(machine.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
            if (!saved(again).equals(saved(machine))) add("reload " + kind, saved(again));
        }
        BlockEntity machine = fresh("middle");
        fill(machine);
        add("load items", saved(machine));
        add("client items", machine.getUpdateTag(level.registryAccess()));
    }

    // ==================== 各面接口 ====================

    /** 结果相同的几个面写成一行。 */
    private void addFaces(String what, Map<Direction, String> results) {
        var sides = new LinkedHashMap<String, List<String>>();
        results.forEach((side, result) -> sides.computeIfAbsent(result, key -> new ArrayList<>()).add(String.valueOf(side)));
        sides.forEach((result, names) -> add(what + " " + String.join(",", names), result));
    }

    private void energyFaces() {
        var results = new LinkedHashMap<Direction, String>();
        for (Direction side : SIDES) {
            fresh("middle");
            var energy = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, side);
            if (energy == null) { results.put(side, "none"); continue; }
            var out = new ArrayList<Object>(List.of(energy.canReceive(), energy.canExtract(), energy.getEnergyStored(), energy.getMaxEnergyStored()));
            for (int amount : new int[]{-1, 0, 3, 50, Integer.MAX_VALUE}) {
                out.add(amount + ":" + energy.receiveEnergy(amount, true) + "/" + energy.extractEnergy(amount, true));
            }
            // 同一 tick 里反复收发，能看出每 tick 的带宽限制。
            for (int i = 0; i < 3; i++) out.add("in" + energy.receiveEnergy(170, false));
            for (int i = 0; i < 3; i++) out.add("out" + energy.extractEnergy(130, false));
            out.add("in" + energy.receiveEnergy(Integer.MAX_VALUE, false));
            out.add("out" + energy.extractEnergy(Integer.MAX_VALUE, false));
            out.add(energy.getEnergyStored());
            level.removeBlockEntity(pos);
            out.add("gone " + energy.getEnergyStored() + "/" + energy.receiveEnergy(10, true) + "/" + energy.extractEnergy(10, true));
            results.put(side, out.toString());
        }
        addFaces("fe", results);
    }

    private void itemFaces() {
        var results = new LinkedHashMap<Direction, String>();
        for (Direction side : SIDES) {
            fresh("middle");
            var items = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, side);
            if (items == null) { results.put(side, "none"); continue; }
            var out = new ArrayList<String>();
            for (int slot = -1; slot <= items.getSlots(); slot++) {
                boolean real = slot >= 0 && slot < items.getSlots();
                var accepted = new TreeMap<String, String>();
                for (String probe : PROBES) {
                    ItemStack stack = stack(probe, 64);
                    int count = stack.getCount();
                    boolean valid = items.isItemValid(slot, stack);
                    int left = items.insertItem(slot, stack, true).getCount();
                    if (valid || left != count) accepted.put(probe, valid + ":" + (count - left) + "/" + count);
                }
                out.add(slot + (real ? " limit " + items.getSlotLimit(slot) : "") + " " + accepted);
            }
            // 真的放进去、叠加、再取出来。
            for (String probe : PROBES) {
                for (int slot = 0; slot < items.getSlots(); slot++) {
                    ItemStack few = stack(probe, 5), many = stack(probe, 64);
                    int first = few.getCount() - items.insertItem(slot, few, false).getCount();
                    int second = many.getCount() - items.insertItem(slot, many, false).getCount();
                    ItemStack took = items.extractItem(slot, 3, false);
                    if (first != 0 || second != 0 || !took.isEmpty()) {
                        out.add(slot + "<-" + probe + " " + first + "+" + second + " took " + took + " left " + items.getStackInSlot(slot));
                    }
                }
            }
            if (machine() instanceof AcademyContainerBlockEntity container) {
                fill(container);
                var taken = new ArrayList<String>();
                for (int slot = 0; slot < items.getSlots(); slot++) {
                    taken.add(items.getStackInSlot(slot) + "->" + items.extractItem(slot, 64, true) + "->" + items.extractItem(slot, 1, false)
                            + "->" + items.getStackInSlot(slot));
                }
                out.add("full " + taken);
            }
            level.removeBlockEntity(pos);
            out.add("gone " + (items.getSlots() == 0 ? "" : items.getStackInSlot(0) + "/" + items.extractItem(0, 1, true)));
            results.put(side, out.toString());
        }
        addFaces("items", results);
    }

    private void fluidFaces() {
        var results = new LinkedHashMap<Direction, String>();
        for (Direction side : SIDES) {
            fresh("empty");
            var fluids = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, side);
            if (fluids == null) { results.put(side, "none"); continue; }
            Fluid phase = BuiltInRegistries.FLUID.get(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "phase_liquid"));
            var run = IFluidHandler.FluidAction.EXECUTE;
            results.put(side, fluids.getTanks() + "x" + fluids.getTankCapacity(0)
                    + " water=" + fluids.fill(new FluidStack(Fluids.WATER, 1000), run)
                    + " phase=" + fluids.fill(new FluidStack(phase, 3000), run) + "+" + fluids.fill(new FluidStack(phase, 9000), run)
                    + " drain=" + fluids.drain(500, run).getAmount() + "/" + fluids.drain(new FluidStack(Fluids.WATER, 5), run).getAmount()
                    + " left=" + fluids.getFluidInTank(0).getAmount());
        }
        addFaces("fluid", results);
    }

    private void wireless() {
        BlockEntity machine = fresh("middle");
        if (machine instanceof IWirelessNode node) {
            var out = new ArrayList<Object>(List.of(node.getMaxEnergy(), node.getBandwidth(), node.getCapacity(), node.getRange(),
                    node.getNodeName(), node.getPassword()));
            for (double value : new double[]{10.25, -3, Double.NaN, Double.POSITIVE_INFINITY, 1e12, 0}) {
                node.setEnergy(value);
                out.add(value + "=>" + node.getEnergy() + " " + level.getBlockState(pos));
            }
            add("node", out);
        }
        if (!(machine instanceof IWirelessUser user)) return;
        var out = new ArrayList<Object>();
        if (user instanceof IWirelessGenerator generator) out.add(generator.getBandwidth());
        if (user instanceof IWirelessReceiver receiver) out.add(receiver.getBandwidth());
        double[] amounts = {0, -4, Double.NaN, Double.POSITIVE_INFINITY, 10.5, 33.3, 1e9};
        for (double amount : amounts) {
            if (machine instanceof IWirelessGenerator generator) {
                out.add("give " + amount + "=>" + generator.getProvidedEnergy(amount) + " " + key(machine));
            }
            if (machine instanceof IWirelessReceiver receiver) {
                double need = receiver.getRequiredEnergy();
                out.add("pull " + amount + "=>" + receiver.pullEnergy(amount) + " " + key(machine));
                out.add("take " + amount + "=>" + receiver.injectEnergy(amount) + " need " + need + " " + key(machine));
            }
        }
        add("wireless", out);
    }

    /** 存档里表示能量的那几项。 */
    private String key(BlockEntity machine) {
        CompoundTag saved = machine.saveWithoutMetadata(level.registryAccess());
        for (String key : List.of("storedEnergy", "interfererEnergy", "bridgeStoredFe", "node_energy", "energy")) {
            if (saved.contains(key)) return key + "=" + saved.get(key);
        }
        return "";
    }

    // ==================== 菜单 ====================

    private void menus() {
        for (String kind : List.of("empty", "middle", "huge")) {
            BlockEntity machine = fresh(kind);
            if (!kind.equals("empty")) fill(machine);
            String last = "", lastClient = "", lastSlots = "";
            for (var session : List.of(owner, stranger)) {
                var menu = open(session.player());
                if (menu == null) { add("menu", "none"); return; }
                String who = session == owner ? "owner " : "stranger ";
                String server = readings(menu), client = readings(clientCopy(menu, session.player())), slots = slots(menu, session.player());
                add("menu " + kind + " " + who + "server", server.equals(last) ? "same" : server);
                add("menu " + kind + " " + who + "client", client.equals(server) ? "as server" : client.equals(lastClient) ? "same" : client);
                if (kind.equals("empty")) add("slots " + who, slots.equals(lastSlots) ? "same" : slots);
                last = server;
                lastClient = client;
                lastSlots = slots;
                session.player().closeContainer();
            }
        }
        for (var session : List.of(owner, stranger)) {
            var moved = new ArrayList<String>();
            fresh("middle");
            ServerPlayer player = session.player();
            var menu = open(player);
            for (String probe : PROBES) {
                player.getInventory().clearContent();
                if (machine() instanceof AcademyContainerBlockEntity container) clearItems(container);
                player.getInventory().setItem(0, stack(probe, 5));
                int from = -1;
                for (Slot slot : menu.slots) if (slot.container instanceof Inventory && slot.getContainerSlot() == 0) from = slot.index;
                if (from < 0) { moved.add("no inventory"); break; }
                String first = menu.quickMoveStack(player, from).toString();
                String inside = machineSlots(menu);
                var back = new ArrayList<String>();
                for (Slot slot : menu.slots) {
                    if (!(slot.container instanceof Inventory) && slot.hasItem()) back.add(menu.quickMoveStack(player, slot.index).toString());
                }
                if (!inside.equals("{}")) moved.add(probe + " " + first + " " + inside + " back " + back + " " + machineSlots(menu));
            }
            player.getInventory().clearContent();
            player.closeContainer();
            add("quick move " + (session == owner ? "owner" : "stranger"), moved);
        }
    }

    private AbstractContainerMenu open(ServerPlayer player) {
        player.setPos(pos.getX() + .5, pos.getY() + 1, pos.getZ() + 2.5);
        var provider = level.getBlockState(pos).getMenuProvider(level, pos);
        if (provider == null) return null;
        player.containerMenu = provider.createMenu(77, player.getInventory(), player);
        return player.containerMenu;
    }

    /** 照客户端的路子再造一个菜单，把服务端的数据格和物品按协议传过去。 */
    private AbstractContainerMenu clientCopy(AbstractContainerMenu server, ServerPlayer player) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        try {
            buffer.writeBlockPos(BlockPos.ZERO.atY(-60));
            var client = server.getType().create(77, player.getInventory(), buffer);
            server.setSynchronizer(new ContainerSynchronizer() {
                @Override public void sendInitialData(AbstractContainerMenu menu, NonNullList<ItemStack> items, ItemStack carried, int[] data) {
                    for (int i = 0; i < data.length; i++) client.setData(i, data[i]);
                }
                @Override public void sendSlotChange(AbstractContainerMenu menu, int slot, ItemStack stack) {}
                @Override public void sendCarriedChange(AbstractContainerMenu menu, ItemStack stack) {}
                @Override public void sendDataChange(AbstractContainerMenu menu, int id, int value) {}
            });
            return client;
        } finally {
            buffer.release();
        }
    }

    private static String readings(AbstractContainerMenu menu) {
        var out = new TreeMap<String, Object>();
        for (var method : menu.getClass().getMethods()) {
            Class<?> type = method.getReturnType(), from = method.getDeclaringClass();
            if (method.getParameterCount() != 0 || Modifier.isStatic(method.getModifiers()) || method.isSynthetic()
                    || !AcademyMenu.class.isAssignableFrom(from) || from == AcademyMenu.class
                    || !(type.isPrimitive() || type == String.class || type.isEnum()) || type == void.class) continue;
            try {
                method.setAccessible(true);
                out.put(method.getName(), method.invoke(menu));
            } catch (ReflectiveOperationException e) {
                out.put(method.getName(), e.getCause() == null ? e : e.getCause());
            }
        }
        return out.toString();
    }

    private static String slots(AbstractContainerMenu menu, ServerPlayer player) {
        var out = new ArrayList<String>();
        int inventory = 0;
        for (Slot slot : menu.slots) {
            if (slot.container instanceof Inventory) { inventory++; continue; }
            out.add(slot.index + ":" + slot.getContainerSlot() + "@" + slot.x + "," + slot.y + " max " + slot.getMaxStackSize()
                    + "/" + slot.getMaxStackSize(new ItemStack(net.minecraft.world.item.Items.STONE))
                    + " pickup " + slot.mayPickup(player) + " empty " + slot.mayPlace(ItemStack.EMPTY)
                    + " takes " + PROBES.stream().filter(probe -> slot.mayPlace(stack(probe, 1))).toList());
        }
        return inventory + " inventory, " + out;
    }

    private static String machineSlots(AbstractContainerMenu menu) {
        var out = new TreeMap<Integer, String>();
        for (Slot slot : menu.slots) if (!(slot.container instanceof Inventory) && slot.hasItem()) out.put(slot.getContainerSlot(), slot.getItem().toString());
        return out.toString();
    }

    // ==================== 运行 ====================

    private void running() {
        run("idle", machine -> {}, 6000, false);
        run("full", this::fill, 6000, false);
        if (id.equals("solar_gen")) {
            run("full night", this::fill, 18000, false);
            run("full rain", this::fill, 6000, true);
        }
        if (id.equals("ability_interferer")) run("enabled", machine -> {
            fill(machine);
            CompoundTag tag = machine.saveWithoutMetadata(level.registryAccess());
            tag.putBoolean("interfererEnabled", true);
            machine.loadWithComponents(tag, level.registryAccess());
        }, 6000, false);
        if (id.equals("windgen_base")) for (int pillars : new int[]{7, 8, 9}) turbine(pillars);
    }

    private void run(String name, Consumer<BlockEntity> prepare, long dayTime, boolean rain) {
        var data = (ServerLevelData) level.getLevelData();
        data.setGameTime(1000);
        data.setDayTime(dayTime);
        level.setWeatherParameters(rain ? 0 : 100000, rain ? 100000 : 0, rain, false);
        level.setRainLevel(rain ? 1 : 0);
        BlockEntity machine = fresh("middle");
        prepare.accept(machine);
        tickAndRecord(name);
        level.setWeatherParameters(100000, 0, false, false);
        level.setRainLevel(0);
    }

    private void tickAndRecord(String name) {
        int done = 0;
        String last = "";
        for (int until : new int[]{1, 2, 5, 20, 61, 121, 200}) {
            for (; done < until; done++) tickOnce();
            BlockEntity machine = machine();
            String now = level.getBlockState(pos) + (machine == null ? "gone" : saved(machine) + " client " + machine.getUpdateTag(level.registryAccess()));
            add("run " + name + " @" + until, now.equals(last) ? "same" : now);
            last = now;
        }
    }

    @SuppressWarnings("unchecked")
    private void tickOnce() {
        var data = (ServerLevelData) level.getLevelData();
        data.setGameTime(data.getGameTime() + 1);
        BlockState state = level.getBlockState(pos);
        BlockEntity machine = machine();
        if (machine == null) return;
        var ticker = (BlockEntityTicker<BlockEntity>) state.getTicker(level, (BlockEntityType<BlockEntity>) machine.getType());
        if (ticker != null) ticker.tick(level, pos, state, machine);
    }

    private void turbine(int pillars) {
        clear();
        place(0);
        for (int i = 0; i < pillars; i++) level.setBlock(pos.above(2 + i), byId("windgen_pillar").defaultBlockState(), 3);
        BlockPos head = pos.above(2 + pillars);
        ServerPlayer player = owner.player();
        player.setPos(head.getX() + .5, head.getY() + 1, head.getZ() + 3);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(byId("windgen_main")));
        var hit = new BlockHitResult(Vec3.atCenterOf(head.below()), Direction.UP, head.below(), false);
        add("turbine " + pillars + " head", player.getMainHandItem().getItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)));
        if (level.getBlockEntity(head) instanceof AcademyContainerBlockEntity wind) wind.getItems().set(0, stack("academy:windgen_fan", 1));
        for (int z = -1; z <= 1; z += 2) for (int x = -7; x <= 7; x++) for (int y = -7; y <= 7; y++) {
            BlockPos blade = head.offset(x, y, z);
            if (!(x == 0 && y == 0) && !isOurs(level.getBlockState(blade))) level.setBlock(blade, Blocks.AIR.defaultBlockState(), 2);
        }
        fill(machine());
        ((ServerLevelData) level.getLevelData()).setGameTime(1000);
        tickAndRecord("turbine " + pillars);
        BlockEntity wind = level.getBlockEntity(head);
        add("turbine " + pillars + " head state", wind == null ? "gone" : saved(wind) + " client " + wind.getUpdateTag(level.registryAccess()));
        var menu = open(player);
        add("turbine " + pillars + " menu", readings(clientCopy(menu, player)));
        player.closeContainer();
        level.destroyBlock(head, false);
        for (int i = 0; i < 25; i++) tickOnce();
        add("turbine " + pillars + " headless", saved(machine()));
    }

    // ==================== 拆除 ====================

    private void removal() {
        clear();
        place(0);
        fill(machine());
        drops();
        level.destroyBlock(pos, true, owner.player());
        add("destroyed", structure() + " drops " + drops());
        clear();
        place(0);
        fill(machine());
        drops();
        level.setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
        add("replaced", structure() + " drops " + drops());
        clear();
        place(0);
        fill(machine());
        drops();
        BlockState turned = level.getBlockState(pos).rotate(Rotation.CLOCKWISE_90);
        level.setBlock(pos, turned, 3);
        add("turned in place", structure() + " drops " + drops());
        clear();
    }

    private String drops() {
        var out = new TreeMap<String, Integer>();
        for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, around())) {
            if (!entity.getItem().isEmpty()) out.merge(BuiltInRegistries.ITEM.getKey(entity.getItem().getItem()).toString(), entity.getItem().getCount(), Integer::sum);
            entity.discard();
        }
        return out.toString();
    }

    // ==================== 工具 ====================

    private AABB around() { return new AABB(pos).inflate(20); }

    private BlockEntity machine() { return level.getBlockEntity(pos); }

    /** 直接放一台没有主人的机器（不走多方块放置），读入给定的存档内容。 */
    private BlockEntity fresh(String kind) {
        clear();
        level.setBlock(pos, block.defaultBlockState(), 2);
        BlockEntity machine = machine();
        machine.loadWithComponents(content(kind), level.registryAccess());
        return machine;
    }

    /** 每个槽位放上这台机器用得到的东西。 */
    private void fill(BlockEntity machine) {
        if (!(machine instanceof AcademyContainerBlockEntity container)) return;
        List<String> wanted = switch (id) {
            case "node_basic", "node_standard", "node_advanced" -> List.of("academy:energy_unit#full", "academy:energy_unit");
            case "solar_gen", "windgen_base" -> List.of("academy:energy_unit");
            case "phase_gen" -> List.of("academy:matter_unit_phase_liquid*4", "", "academy:energy_unit");
            case "ability_interferer" -> List.of("academy:energy_unit#full");
            case "metal_former" -> List.of("academy:constraint_ingot*5", "academy:constraint_plate*2", "academy:energy_unit#full");
            case "imag_fusor" -> List.of("academy:crystal_low*3", "", "academy:matter_unit_phase_liquid*4", "academy:energy_unit#full", "");
            case "windgen_main" -> List.of("academy:windgen_fan");
            case "matrix" -> List.of("academy:constraint_plate", "academy:constraint_plate", "academy:constraint_plate", "academy:mat_core_1");
            case "dev_advanced" -> List.of("academy:magnetic_coil", "academy:factor_electromaster");
            default -> List.of();
        };
        for (int i = 0; i < wanted.size() && i < container.getItems().size(); i++) {
            String[] parts = wanted.get(i).split("[#*]");
            ItemStack stack = parts[0].isEmpty() ? ItemStack.EMPTY : stack(parts[0], parts.length > 1 && !parts[1].equals("full") ? Integer.parseInt(parts[1]) : 1);
            if (parts.length > 1 && parts[1].equals("full")) {
                com.mohistmc.academy.capability.EnergyItemHelper.setEnergy(stack, 4000);
            }
            container.getItems().set(i, stack);
        }
        // 金属成型机默认的模式下没有合适的配方，换成压板。
        if (id.equals("metal_former")) {
            CompoundTag tag = machine.saveWithoutMetadata(level.registryAccess());
            tag.putInt("mode", 0);
            machine.loadWithComponents(tag, level.registryAccess());
        }
    }

    private static void clearItems(AcademyContainerBlockEntity container) {
        for (int i = 0; i < container.getItems().size(); i++) container.getItems().set(i, ItemStack.EMPTY);
    }

    private static ItemStack stack(String item, int count) {
        Item type = BuiltInRegistries.ITEM.get(ResourceLocation.parse(item));
        if (type == net.minecraft.world.item.Items.AIR) throw new IllegalStateException("unknown item " + item);
        var stack = new ItemStack(type);
        stack.setCount(Math.min(count, stack.getMaxStackSize()));
        return stack;
    }

    private static Block byId(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, id));
    }

    private static boolean isOurs(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals(AcademyCraft.MODID);
    }

    private void clear() {
        for (var session : List.of(owner, stranger)) if (session.player().containerMenu != session.player().inventoryMenu) session.player().closeContainer();
        for (BlockPos at : BlockPos.betweenClosed(pos.offset(-3, -1, -3), pos.offset(3, 13, 3))) {
            if (!level.getBlockState(at).isAir()) {
                level.removeBlockEntity(at);
                level.setBlock(at, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
        }
        level.getEntities((Entity) null, around(), entity -> !(entity instanceof ServerPlayer)).forEach(Entity::discard);
    }

    private static String typeOf(BlockEntity entity) {
        return "<" + BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType()).getPath() + ">";
    }

    private String saved(BlockEntity entity) { return entity.saveWithoutMetadata(level.registryAccess()).toString(); }

    /** 去掉每次都不同的随机编号和绝对坐标。 */
    private String clean(String text) {
        String ints = ints(OWNER);
        text = text.replace(OWNER.toString(), "OWNER").replace(ints, "OWNER").replace(STRANGER.toString(), "STRANGER")
                .replace("OWNER", "@owner@").replace("STRANGER", "@stranger@");
        text = text.replaceAll("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", "@uuid@")
                .replaceAll("\\[I;-?\\d+,-?\\d+,-?\\d+,-?\\d+]", "@uuid@");
        for (BlockPos at : BlockPos.betweenClosed(pos.offset(-3, -1, -3), pos.offset(3, 5, 3))) {
            text = text.replace(at.asLong() + "L", "@" + at.subtract(pos).toShortString() + "@");
        }
        return text.replace("n".repeat(20), "n20").replace("p".repeat(20), "p20");
    }

    private static String ints(UUID id) {
        int[] words = net.minecraft.core.UUIDUtil.uuidToIntArray(id);
        return "[I;" + words[0] + "," + words[1] + "," + words[2] + "," + words[3] + "]";
    }

    private static void compare(GameTestHelper helper, List<String> actual) {
        try {
            String out = System.getenv("ACADEMY_MACHINE_GOLDEN_OUT");
            if (out != null) {
                Files.write(Path.of(out), actual, StandardCharsets.UTF_8);
                return;
            }
            Map<String, String> expected;
            try (var in = MachineGoldenGameTests.class.getResourceAsStream(GOLDEN)) {
                if (in == null) { helper.fail("missing " + GOLDEN); return; }
                expected = index(new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList());
            }
            var found = index(actual);
            var wrong = new ArrayList<String>();
            expected.forEach((key, was) -> { if (!was.equals(found.get(key))) wrong.add("- " + was + "\n+ " + found.get(key)); });
            found.forEach((key, now) -> { if (!expected.containsKey(key)) wrong.add("- <none>\n+ " + now); });
            if (wrong.isEmpty()) return;
            Files.write(Path.of("machines-diff.txt"), wrong, StandardCharsets.UTF_8);
            helper.fail(wrong.size() + " machine behaviours changed, see machines-diff.txt; first:\n"
                    + wrong.getFirst().substring(0, Math.min(600, wrong.getFirst().length())));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** 同样开头的行会有好几条，用“第几条”区分。 */
    private static Map<String, String> index(List<String> lines) {
        var out = new TreeMap<String, String>();
        for (String line : lines) {
            String[] words = line.split(" ");
            String key = String.join(" ", Arrays.copyOf(words, Math.min(4, words.length)));
            int n = 0;
            while (out.containsKey(key + "#" + n)) n++;
            out.put(key + "#" + n, line);
        }
        return out;
    }
}
