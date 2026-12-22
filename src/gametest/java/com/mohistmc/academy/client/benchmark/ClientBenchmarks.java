package com.mohistmc.academy.client.benchmark;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.benchmark.Bench;
import com.mohistmc.academy.client.ChargingHudOverlay;
import com.mohistmc.academy.client.effect.FieldEffectRenderer;
import com.mohistmc.academy.client.effect.arc.ArcEffectRenderer;
import com.mohistmc.academy.client.gate.GateWorld;
import com.mohistmc.academy.client.gui.AbilityHudOverlay;
import com.mohistmc.academy.client.gui.CPBarOverlay;
import com.mohistmc.academy.client.render.LegacyAbilityPresentationRenderer;
import com.mohistmc.academy.config.ACConfig;
import com.mohistmc.academy.entity.LegacyFieldEffectEntity;
import com.mohistmc.academy.entity.MeltdownBeamEntity;
import com.mohistmc.academy.network.ArcEffectPacket;
import com.mohistmc.academy.network.FieldEffectPacket;
import com.mohistmc.academy.skill.AbilityCategory;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.Skill;
import com.mohistmc.academy.skill.SkillPreset;
import com.mohistmc.academy.skill.SkillRegistry;
import com.mohistmc.academy.world.AcademyEntities;
import com.mohistmc.academy.world.effect.ArcStyle;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * 真实客户端里 HUD 和特效的开销，用 {@code ./gradlew runClientBenchmark} 运行。它会自己新建
 * 平坦世界，把所有场景各播放五秒，共两轮，只报告第二轮，然后退出。每个场景保存一张截图，并报告帧时间的中位数，
 * 以及对应渲染器单次绘制的 CPU 耗时。
 */
@EventBusSubscriber(modid = AcademyCraft.MODID, value = Dist.CLIENT)
public final class ClientBenchmarks {
    private static final boolean ENABLED = Boolean.getBoolean("academy.clientBenchmark");
    private static final int SETTLE = 20, DIRECT = 80, END = 100, DRAWS = 5;

    /** {@code world} 和 {@code hud} 把被测渲染器绘制一次；没有单一入口时为 null。 */
    private record Scene(String name, boolean showHud, IntConsumer tick,
                         Consumer<RenderLevelStageEvent> world, Consumer<RenderGuiEvent> hud) {
        Scene(String name, IntConsumer tick) { this(name, true, tick, null, null); }
        Scene world(Consumer<RenderLevelStageEvent> draw) { return new Scene(name, showHud, tick, draw, null); }
        Scene hud(Consumer<RenderGuiEvent> draw) { return new Scene(name, showHud, tick, null, draw); }
        Scene withoutHud() { return new Scene(name, false, tick, world, hud); }
    }

    private static final List<Scene> ALL_SCENES = List.of(
            new Scene("mod HUD hidden", age -> { }).withoutHud(),
            new Scene("HUD: key hints, 4 skills", age -> { })
                    .hud(e -> AbilityHudOverlay.render(e.getGuiGraphics(), e.getPartialTick())),
            new Scene("HUD: CP bar", age -> { })
                    .hud(e -> CPBarOverlay.render(e.getGuiGraphics(), e.getPartialTick())),
            new Scene("HUD: charge bar", age -> charge(age, "thunder_bolt"))
                    .hud(e -> ChargingHudOverlay.render(e.getGuiGraphics(), e.getPartialTick())),
            new Scene("thunder_clap aiming", ClientBenchmarks::thunderClap)
                    .world(LegacyAbilityPresentationRenderer::renderWorld),
            new Scene("flesh_ripping target frame", age -> charge(age, "flesh_ripping"))
                    .world(LegacyAbilityPresentationRenderer::renderWorld),
            new Scene("150 arcs", ClientBenchmarks::arcs).world(ArcEffectRenderer::render),
            new Scene("150 field effects", age -> fields(age, 8)).world(FieldEffectRenderer::render),
            new Scene("150 field effects behind the camera", age -> fields(age, -8)).world(FieldEffectRenderer::render),
            new Scene("100 meltdowner beam entities", ClientBenchmarks::beams),
            new Scene("mod HUD hidden, again", age -> { }).withoutHud());
    /** {@code -PbenchOnly=<文字>} 只运行名字里包含这段文字的场景。 */
    private static final List<Scene> SCENES = ALL_SCENES.stream()
            .filter(scene -> scene.name.contains(System.getProperty("academy.clientBenchmark.only", ""))).toList();

    private static int warmup, scene = -1, age;
    /** 第一轮只用来让 JIT 编译完，不计入结果。 */
    private static boolean rehearsal = true;
    private static long lastFrame;
    private static double[] frames = new double[1 << 14], draws = new double[1 << 14];
    private static int frameCount, drawCount;
    private static long drawBytes;

    private ClientBenchmarks() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        if (!GateWorld.ready(mc)) return;
        if (++warmup == 40) prepare(mc, mc.getSingleplayerServer());
        if (warmup < 200) return;
        if (scene < 0 || ++age == END) {
            if (scene >= 0 && !rehearsal) report();
            ArcEffectRenderer.clear();
            ChargingHudOverlay.resetClientSession();
            age = frameCount = drawCount = 0;
            if (++scene == SCENES.size() && rehearsal) {
                rehearsal = false;
                scene = 0;
            }
            if (scene == SCENES.size()) {
                scene = -1;
                warmup = Integer.MIN_VALUE;
                mc.stop();
                return;
            }
            ACConfig.Client.SHOW_HUD.set(SCENES.get(scene).showHud);
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
        SCENES.get(scene).tick.accept(age);
        // 在计时之前截图：计时阶段会把同一效果重复画好几遍。
        if (age == SETTLE - 2) Screenshot.grab(mc.gameDirectory, "scene_" + scene + ".png",
                mc.getMainRenderTarget(), message -> { });
    }

    @SubscribeEvent
    public static void level(RenderLevelStageEvent event) {
        if (scene < 0 || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        long now = System.nanoTime();
        if (age > SETTLE && age < DIRECT && frameCount < frames.length)
            frames[frameCount++] = (now - lastFrame) / 1000.0;
        lastFrame = now;
        Consumer<RenderLevelStageEvent> draw = SCENES.get(scene).world;
        if (age >= DIRECT && draw != null) direct(() -> draw.accept(event));
    }

    @SubscribeEvent
    public static void gui(RenderGuiEvent.Post event) {
        if (scene < 0 || age < DIRECT || SCENES.get(scene).hud == null) return;
        direct(() -> SCENES.get(scene).hud.accept(event));
        event.getGuiGraphics().flush();
    }

    private static void direct(Runnable draw) {
        if (drawCount == draws.length) return;
        Bench.Sample sample = Bench.time(DRAWS, draw);
        draws[drawCount++] = sample.micros();
        drawBytes = sample.bytes();
    }

    private static void report() {
        Bench.line(String.format(Locale.ROOT, "%-36s frame %8.0f us (%d frames)", SCENES.get(scene).name,
                Bench.median(frames, frameCount), frameCount));
        if (drawCount > 0) Bench.report("  one draw", new Bench.Sample(Bench.median(draws, drawCount), drawBytes));
    }

    private static void prepare(Minecraft mc, IntegratedServer server) {
        mc.options.pauseOnLostFocus = false;
        mc.options.hideGui = false;
        mc.options.enableVsync().set(false);
        mc.options.renderDistance().set(4);
        mc.getWindow().setFramerateLimit(260);
        mc.setScreen(null);
        mc.mouseHandler.releaseMouse();
        var id = mc.player.getUUID();
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            player.teleportTo(player.serverLevel(), player.getX(), 150, player.getZ(), 0, 0);
            // 夜晚背景下截图才看得清发光特效。
            player.serverLevel().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
            player.serverLevel().setDayTime(18_000);
            PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
            data.setCurrentAbility(AbilityCategory.ELECTROMASTER);
            data.setPlayerLevel(5);
            List<Skill> skills = SkillRegistry.getSkillsByCategory(AbilityCategory.ELECTROMASTER);
            for (Skill skill : skills) data.learnSkill(skill.getId());
            for (int slot = 0; slot < SkillPreset.SLOT_COUNT; slot++)
                data.getCurrentPreset().setSlot(slot, skills.get(slot).getId());
            data.setAbilityActive(true);
            data.recoverAll();
            data.syncTo(player);
        });
    }

    private static void charge(int age, String skill) {
        ChargingHudOverlay.setChargingState(20 + age % 20, 60, skill);
    }

    /** 蓄力光环围绕玩家身体，只有第三人称能看到。 */
    private static void thunderClap(int age) {
        Minecraft.getInstance().options.setCameraType(CameraType.THIRD_PERSON_BACK);
        charge(age, "thunder_clap");
    }

    private static Vec3 grid(int index, double distance) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player.getEyePosition().add(index % 15 - 7, index / 15 - 5, distance);
    }

    private static void arcs(int age) {
        if (age != 1) return;
        for (int i = 0; i < 150; i++) {
            Vec3 from = grid(i, 8);
            ArcEffectRenderer.accept(new ArcEffectPacket(ArcStyle.STRONG, from, from.add(2, 1, 8),
                    ArcEffectPacket.NO_OWNER, false, ArcEffectPacket.MAX_LIFE));
        }
    }

    private static void fields(int age, double distance) {
        if (age != 1) return;
        int[] kinds = {LegacyFieldEffectEntity.SHOCKWAVE, LegacyFieldEffectEntity.WIND, LegacyFieldEffectEntity.PSYCHO};
        for (int i = 0; i < 150; i++)
            FieldEffectRenderer.accept(new FieldEffectPacket(kinds[i % 3], grid(i, distance), new Vec3(0, 1, 0), 1.5F,
                    0xFFFFFF, FieldEffectPacket.MAX_LIFE));
    }

    private static void beams(int age) {
        if (age % 15 != 1) return;
        Minecraft mc = Minecraft.getInstance();
        for (int i = 0; i < 100; i++) {
            MeltdownBeamEntity beam = new MeltdownBeamEntity(AcademyEntities.MELTDOWN_BEAM.get(), mc.level);
            Vec3 start = grid(i, 6);
            beam.setPos(start.x, start.y, start.z);
            beam.setBeam(start, new Vec3(.2, 0, 1), 30, 18);
            mc.level.addEntity(beam);
        }
    }
}
