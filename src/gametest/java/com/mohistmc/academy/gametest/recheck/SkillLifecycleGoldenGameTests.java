package com.mohistmc.academy.gametest.recheck;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.network.BarrageEffectPacket;
import com.mohistmc.academy.network.BeamEffectPacket;
import com.mohistmc.academy.network.BloodEffectPacket;
import com.mohistmc.academy.network.ChargingAckPacket;
import com.mohistmc.academy.network.ChargingCancelPacket;
import com.mohistmc.academy.network.FlashingStatePacket;
import com.mohistmc.academy.network.MineDetectResultPacket;
import com.mohistmc.academy.network.SkillInputSessionManager;
import com.mohistmc.academy.network.SkillInputToken;
import com.mohistmc.academy.network.SkillEffectPacket;
import com.mohistmc.academy.network.SkillKeyDownPacket;
import com.mohistmc.academy.network.SkillKeyUpPacket;
import com.mohistmc.academy.network.SyncChargingStatePacket;
import com.mohistmc.academy.network.ToggleAbilityPacket;
import com.mohistmc.academy.network.UseSkillPacket;
import com.mohistmc.academy.network.WaveRingsPacket;
import com.mohistmc.academy.skill.AbilityInterferenceService;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.ConfirmedAbilityDeath;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.Skill;
import com.mohistmc.academy.skill.SkillRegistry;
import com.mohistmc.academy.skill.ability.aerohand.AeroPassiveRuntime;
import com.mohistmc.academy.skill.ability.telekinesis.PaperDrillEffect;
import com.mohistmc.academy.skill.ability.telekinesis.TelekinesisPassiveHandler;
import com.mohistmc.academy.skill.ability.teleporter.FlashingSessionManager;
import com.mohistmc.academy.skill.cast.SkillCasting;
import com.mohistmc.academy.skill.passive.VecDefense;
import com.mohistmc.academy.world.AcademyBlocks;
import com.mohistmc.academy.world.block.entity.AbilityInterfererBlockEntity;
import com.mohistmc.academy.world.effect.AttachedEffects;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 所有会持续一段时间的技能，在每一种结束方式之后留下什么：冷却、资源、熟练度、飞行和走路速度、属性修饰、药水、
 * 背包、技能实体、跟随特效，以及发给客户端的特效和结束通知。结果和 {@code golden/skill_lifecycle.txt} 逐行比较。
 *
 * <p>有意改变行为时，设环境变量 {@code ACADEMY_GOLDEN_OUT=文件} 跑一遍 GameTest，用输出替换那个文件，
 * 并在提交里说明每一处差别。
 */
@GameTestHolder(AcademyCraft.MODID)
@PrefixGameTestTemplate(false)
public final class SkillLifecycleGoldenGameTests {
    private static final String GOLDEN = "/golden/skill_lifecycle.txt";
    /** 按住类技能先蓄力这么多 tick 再触发结束。 */
    private static final int HELD_TICKS = 12;

    private enum End {
        LOGOUT, DIMENSION, DEATH, RESPAWN, END_RETURN, OVERLOAD, ACTIVATE_KEY, INTERFERED, DEACTIVATED,
        UNLEARNED, NO_CP, KEEP_TICKING,
        // 只对按住类技能有意义
        SLOT_CLEARED, CLIENT_CANCEL, KEY_UP, EARLY_KEY_UP,
        // 只对开关类技能有意义
        PRESS_AGAIN;

        boolean appliesTo(boolean held) {
            return switch (this) {
                case SLOT_CLEARED, CLIENT_CANCEL, KEY_UP, EARLY_KEY_UP -> held;
                case PRESS_AGAIN -> !held;
                default -> true;
            };
        }
    }

    /** 不是按住类，但施放后会留下状态的技能。 */
    private static final List<String> SUSTAINED = List.of("offense_armour", "flying", "aero_separator",
            "psycho_harden", "liquid_shadow", "psycho_transmission", "cruise_bomb", "psycho_slam",
            "mine_detect", "arc_gen", "electron_bomb", "flashing");

    private SkillLifecycleGoldenGameTests() {}

    // 单独一批：同一 tick 里要跑很多场景，不和依赖寻路、计时的测试挤在一起。
    @GameTest(template = "empty", batch = "skill_lifecycle_golden", timeoutTicks = 400)
    public static void everySkillEndsTheSameWayAsBefore(GameTestHelper helper) {
        var skills = new ArrayList<Skill>();
        SkillRegistry.getAllSkills().stream()
                .filter(skill -> skill.getEffect() instanceof ChargingSkillEffect || SUSTAINED.contains(skill.getId()))
                .sorted(java.util.Comparator.comparing(Skill::getId)).forEach(skills::add);
        var lines = new ArrayList<String>();
        // 每 tick 跑一个技能，不让整台测试服停顿太久。
        for (int i = 0; i < skills.size(); i++) {
            Skill skill = skills.get(i);
            helper.runAfterDelay(i + 1, () -> {
                boolean held = skill.getEffect() instanceof ChargingSkillEffect;
                for (End end : End.values()) if (end.appliesTo(held)) lines.add(run(helper, skill, held, false, end));
                // 喷气引擎松键之后才开始飞，飞行段有自己的状态。
                if (skill.getId().equals("jet_engine"))
                    for (End end : End.values()) if (end.appliesTo(false)) lines.add(run(helper, skill, true, true, end));
            });
        }
        helper.runAfterDelay(skills.size() + 2, () -> {
            compare(helper, lines);
            helper.succeed();
        });
    }

    private static String run(GameTestHelper helper, Skill skill, boolean held, boolean released, End end) {
        ServerLevel level = helper.getLevel();
        AABB area = helper.getBounds().inflate(32);
        // 上一个 tick 里世界自己放出来的东西（掉落物、弹射物）会被护盾、偏移之类的技能碰到。
        level.getEntities((Entity) null, area, entity -> !(entity instanceof ServerPlayer)).forEach(Entity::discard);
        level.random.setSeed(1);
        var session = RecheckPlayers.connect(helper);
        ServerPlayer player = session.player();
        // 刚传送过来，上一 tick 的位置还在世界出生点；超电磁炮从那里开火会打中别的测试留下的玩家。
        player.setOldPosAndRot();
        var data = player.getData(AcademyAttachments.PLAYER_ABILITY);
        BlockPos front = player.blockPosition().offset(0, 1, 6);
        BlockPos machine = player.blockPosition().offset(3, 0, 0);
        Entity victim = null;
        String started;
        try {
            session.listen(SyncChargingStatePacket.TYPE, FlashingStatePacket.TYPE, MineDetectResultPacket.TYPE,
                    new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "teleporter_critical")),
                    BeamEffectPacket.TYPE, BarrageEffectPacket.TYPE, BloodEffectPacket.TYPE,
                    WaveRingsPacket.TYPE, SkillEffectPacket.TYPE);
            prepare(player, data, skill);
            if (needsMetal(skill.getId())) level.setBlock(front, Blocks.IRON_BLOCK.defaultBlockState(), 3);
            if (needsVictim(skill.getId())) victim = victim(level, player);
            session.drainPackets();

            long epoch = 0;
            if (skill.getId().equals("flashing")) {
                started = String.valueOf(FlashingSessionManager.start(player, data));
            } else if (held) {
                SkillKeyDownPacket.handle(new SkillKeyDownPacket(0, token(player, 1)), context(player));
                var state = SkillCasting.current(player.getUUID());
                started = String.valueOf(state != null);
                if (state != null) {
                    epoch = state.epoch();
                    ChargingAckPacket.handle(new ChargingAckPacket(state.epoch(), state.generation()), context(player));
                }
            } else {
                float before = data.getCurrentCp() - data.getCurrentOverload();
                UseSkillPacket.handle(new UseSkillPacket(0, token(player, 1)), context(player));
                started = String.valueOf(data.getCurrentCp() - data.getCurrentOverload() != before);
            }
            tick(player, end == End.EARLY_KEY_UP ? 1 : HELD_TICKS);
            started += "@" + heldTicks(player);
            if (released) {
                SkillKeyUpPacket.handle(new SkillKeyUpPacket(0, skill.getId(), epoch), context(player));
                tick(player, 2);
                started += "+released";
            }
            String endedAt = "";
            switch (end) {
                case LOGOUT -> session.close();
                case DIMENSION -> player.teleportTo(level.getServer().getLevel(Level.NETHER),
                        player.getX(), 200, player.getZ(), 0, 0);
                case DEATH -> ConfirmedAbilityDeath.accept(player);
                case RESPAWN -> NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(player, false));
                case END_RETURN -> NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(player, true));
                case OVERLOAD -> { data.consumeDynamicForced(0, data.getMaxOverload() * 2); tick(player, 1); }
                case ACTIVATE_KEY -> ToggleAbilityPacket.handle(new ToggleAbilityPacket(), context(player));
                case INTERFERED -> { interfere(level, machine); tick(player, 1); }
                case DEACTIVATED -> { data.setAbilityActive(false); tick(player, 1); }
                case UNLEARNED -> { data.unlearnSkill(skill.getId()); tick(player, 1); }
                case NO_CP -> { data.setCurrentCp(0); tick(player, 1); }
                case KEEP_TICKING -> endedAt = keepTicking(player);
                case SLOT_CLEARED -> { data.clearSlot(0, 0); tick(player, 1); }
                case CLIENT_CANCEL -> ChargingCancelPacket.handle(
                        new ChargingCancelPacket(0, skill.getId(), epoch), context(player));
                case KEY_UP, EARLY_KEY_UP -> SkillKeyUpPacket.handle(
                        new SkillKeyUpPacket(0, skill.getId(), epoch), context(player));
                case PRESS_AGAIN -> UseSkillPacket.handle(new UseSkillPacket(0, token(player, 2)), context(player));
            }
            return skill.getId() + " " + end + " started=" + started + endedAt
                    + snapshot(player, data, skill, level, area, end == End.LOGOUT ? List.of() : session.drainPackets());
        } finally {
            if (level.getBlockEntity(machine) instanceof AbilityInterfererBlockEntity source) AbilityInterferenceService.remove(source);
            session.close();
            if (victim != null) victim.discard();
            level.setBlock(front, Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(machine, Blocks.AIR.defaultBlockState(), 3);
            leftovers(level, area).forEach(Entity::discard);
        }
    }

    private static void prepare(ServerPlayer player, PlayerAbilityData data, Skill skill) {
        data.reset();
        data.clearCooldowns();
        data.setDevMode(false);
        data.setCurrentAbility(skill.getCategory());
        data.setPlayerLevel(5);
        for (Skill known : SkillRegistry.getSkillsByCategory(skill.getCategory())) {
            data.learnSkill(known.getId());
            data.setProficiency(known.getId(), .5F);
        }
        data.setCurrentPreset(0);
        data.setSlot(0, 0, skill.getId());
        data.setAbilityActive(true);
        data.setUsageResourceGrowth(8000, 1000);
        data.recalculateMaxResources(true);
        data.setCurrentOverload(0);
        player.getRandom().setSeed(1);
        var inventory = player.getInventory();
        inventory.clearContent();
        inventory.selected = 0;
        Item hand = switch (skill.getId()) {
            case "railgun" -> Items.IRON_INGOT;
            case "mag_manip" -> Items.IRON_BLOCK;
            case "shift_tp", "threatening_teleport" -> Items.STONE;
            default -> Items.AIR;
        };
        if (hand != Items.AIR) inventory.setItem(0, new ItemStack(hand, 8));
        if (skill.getId().equals("paper_drill")) inventory.setItem(9, new ItemStack(Items.PAPER, 64));
        if (skill.getId().equals("cruise_bomb") || skill.getId().equals("liquid_shadow"))
            inventory.setItem(9, new ItemStack(Items.WATER_BUCKET));
    }

    private static boolean needsMetal(String id) {
        return id.equals("mag_movement") || id.equals("charging") || id.startsWith("mine_ray");
    }

    private static boolean needsVictim(String id) {
        return id.equals("psycho_slam") || id.equals("flesh_ripping");
    }

    private static Entity victim(ServerLevel level, ServerPlayer player) {
        var pig = EntityType.PIG.create(level);
        pig.setNoAi(true);
        pig.setNoGravity(true);
        pig.moveTo(player.getX(), player.getY() + 1.1, player.getZ() + 3, 0, 0);
        level.addFreshEntity(pig);
        return pig;
    }

    private static void interfere(ServerLevel level, BlockPos pos) {
        level.setBlock(pos, AcademyBlocks.ABILITY_INTERFERER.get().defaultBlockState(), 3);
        var source = (AbilityInterfererBlockEntity) level.getBlockEntity(pos);
        source.setEnergy(1_000);
        source.setEnabled(true);
        source.serverTick();
    }

    /** 只走正式的玩家 tick 事件，不推进世界时间。 */
    private static void tick(ServerPlayer player, int count) {
        for (int i = 0; i < count; i++) NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
    }

    private static String keepTicking(ServerPlayer player) {
        for (int i = 1; i <= 260; i++) {
            tick(player, 1);
            if (heldTicks(player) < 0) return " endedAfter=" + i;
        }
        return " endedAfter=never";
    }

    private static int heldTicks(ServerPlayer player) {
        var state = SkillCasting.current(player.getUUID());
        return state == null ? -1 : state.ticks();
    }

    private static String snapshot(ServerPlayer player, PlayerAbilityData data, Skill skill, ServerLevel level,
                                   AABB area, List<Object> packets) {
        var live = new ArrayList<String>();
        if (heldTicks(player) >= 0) live.add("held@" + heldTicks(player));
        if (AeroPassiveRuntime.isOffenseArmourEngaged(player)) live.add("armour");
        if (AeroPassiveRuntime.isFlyingActive(player)) live.add("flying");
        if (TelekinesisPassiveHandler.isHardened(player)) live.add("hardened");
        if (TelekinesisPassiveHandler.hasLiquidShadow(player)) live.add("shadow");
        if (PaperDrillEffect.isDrilling(player)) live.add("drilling");
        for (var mode : VecDefense.Mode.values())
            if (VecDefense.active(player, mode)) live.add(mode.name().toLowerCase(Locale.ROOT));

        var cooldowns = new TreeMap<String, Integer>();
        for (Skill known : SkillRegistry.getSkillsByCategory(skill.getCategory()))
            if (data.getCooldownTicks(known.getId()) > 0) cooldowns.put(known.getId(), data.getCooldownTicks(known.getId()));

        var modifiers = new ArrayList<String>();
        BuiltInRegistries.ATTRIBUTE.holders().forEach(attribute -> {
            var instance = player.getAttribute(attribute);
            if (instance == null) return;
            instance.getModifiers().stream().filter(modifier -> modifier.id().getNamespace().equals(AcademyCraft.MODID))
                    .forEach(modifier -> modifiers.add(modifier.id().getPath() + "=" + round(modifier.amount())));
        });
        modifiers.sort(null);

        var effects = new ArrayList<String>();
        player.getActiveEffects().forEach(effect -> effects.add(effect.getEffect().getRegisteredName()
                .replace("minecraft:", "") + ":" + effect.getAmplifier()));
        effects.sort(null);

        var items = new TreeMap<String, Integer>();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.isEmpty()) items.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath(), stack.getCount(), Integer::sum);
        }

        Map<String, Integer> entities = new TreeMap<>();
        for (Entity entity : leftovers(level, area)) {
            entities.merge(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath(), 1, Integer::sum);
        }

        var sent = new ArrayList<String>();
        int progress = 0;
        for (Object message : packets) {
            if (!(message instanceof ClientboundCustomPayloadPacket custom)) continue;
            switch (custom.payload()) {
                // 每 5 tick 一次的进度同步只记次数。
                case SyncChargingStatePacket p when p.ticks() > 0 -> progress++;
                case SyncChargingStatePacket p -> sent.add("charging(" + p.ticks() + "/" + p.maxTicks() + "," + p.slotIndex()
                        + "," + p.skillId() + "," + p.accepted() + ")");
                case FlashingStatePacket p -> sent.add("flashing(" + p.active() + ")");
                case BeamEffectPacket p -> sent.add("beam(" + p.style() + "," + p.life() + ")");
                case BarrageEffectPacket p -> sent.add("barrage");
                case SkillEffectPacket p -> sent.add(p.effect().getClass().getSimpleName().toLowerCase(java.util.Locale.ROOT));
                case BloodEffectPacket p -> sent.add("blood");
                case WaveRingsPacket p -> sent.add("rings(" + p.rings() + ")");
                case MineDetectResultPacket p -> sent.add("mineDetect(" + p.entries().size() + "," + p.range() + ")");
                default -> {}
            }
        }
        var abilities = player.getAbilities();
        return " live=" + live + " cooldown=" + cooldowns
                + " cp=" + round(data.getCurrentCp()) + " overload=" + round(data.getCurrentOverload())
                + " exp=" + String.format(Locale.ROOT, "%.5f", data.getProficiency(skill.getId()))
                + " active=" + data.isAbilityActive()
                + " mayfly=" + player.mayFly() + " flying=" + abilities.flying + " walk=" + round(abilities.getWalkingSpeed())
                + " gravity=" + round(player.getAttributeValue(Attributes.GRAVITY))
                + " health=" + round(player.getHealth())
                + " modifiers=" + modifiers + " effects=" + effects + " items=" + items + " entities=" + entities
                + " visuals=" + AttachedEffects.of(player).stream().map(effect -> effect.getClass().getSimpleName()).toList()
                + " sent=" + sent + (progress == 0 ? "" : "+" + progress);
    }

    /** 这一格测试场地里属于本模组的实体（技能产物）。 */
    private static List<Entity> leftovers(ServerLevel level, AABB area) {
        return level.getEntities((Entity) null, area, entity -> entity.isAlive()
                && BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getNamespace().equals(AcademyCraft.MODID));
    }

    private static String round(double value) {
        return String.format(Locale.ROOT, "%.3f", value);
    }

    private static void compare(GameTestHelper helper, List<String> actual) {
        try {
            String out = System.getenv("ACADEMY_GOLDEN_OUT");
            if (out != null) {
                Files.write(Path.of(out), actual, StandardCharsets.UTF_8);
                return;
            }
            List<String> expected;
            try (var in = SkillLifecycleGoldenGameTests.class.getResourceAsStream(GOLDEN)) {
                if (in == null) { helper.fail("missing " + GOLDEN); return; }
                expected = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            }
            var wrong = new ArrayList<String>();
            for (int i = 0; i < Math.max(expected.size(), actual.size()); i++) {
                String was = i < expected.size() ? expected.get(i) : "<none>", now = i < actual.size() ? actual.get(i) : "<none>";
                if (!was.equals(now)) wrong.add("- " + was + "\n+ " + now);
            }
            if (wrong.isEmpty()) return;
            Files.write(Path.of("skill-lifecycle-diff.txt"), wrong, StandardCharsets.UTF_8);
            helper.fail(wrong.size() + " skill endings changed, see skill-lifecycle-diff.txt; first:\n" + wrong.getFirst());
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static SkillInputToken token(ServerPlayer player, long sequence) {
        return new SkillInputToken(SkillInputSessionManager.sessionId(player), sequence);
    }

    private static IPayloadContext context(ServerPlayer player) {
        return (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                new Class<?>[]{IPayloadContext.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "player" -> player;
                    case "enqueueWork" -> {
                        ((Runnable) args[0]).run();
                        yield CompletableFuture.completedFuture(null);
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
}
