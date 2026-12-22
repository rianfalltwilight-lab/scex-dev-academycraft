package com.mohistmc.academy.client.gate;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.command.VfxPreview;
import com.mohistmc.academy.world.effect.AttachedEffect;
import com.mohistmc.academy.world.effect.AttachedEffects;
import com.mohistmc.academy.world.effect.BeamStyle;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Default-inert screenshot run over {@link VfxPreview}: with {@code -Dacademy.vfxGate=true} the
 * client plays every preview and every effect that follows a caster at night high above the ground, saves five frames of each (arcs
 * flicker, so one frame may be blank) and quits.  A saved file says nothing about fidelity.
 */
@EventBusSubscriber(modid = AcademyCraft.MODID, value = Dist.CLIENT)
public final class ArcVfxGate {
    private static final List<Integer> FRAMES = List.of(2, 6, 10, 25, 43);
    /** 跟着玩家的特效没有寿命，放到这一 tick 就叫停，最后一张截图里应该已经消失或正在淡出。 */
    private static final int HELD_TICKS = 40;
    private static final Map<String, List<AttachedEffect>> HELD = held();
    private static final List<AttachedEffects.Handle> PLAYING = new ArrayList<>();
    /** Longer than a preview lives, so one never shows in the next one's frames. */
    private static final int SPACING = VfxPreview.LIFE + 20;
    private static int warmup, index, age;

    private ArcVfxGate() {}

    private static Map<String, List<AttachedEffect>> held() {
        var held = new LinkedHashMap<String, List<AttachedEffect>>();
        for (BeamStyle style : List.of(BeamStyle.LUCK, BeamStyle.EXPERT, BeamStyle.SMALL))
            held.put("held_ray_" + style.name().toLowerCase(Locale.ROOT), List.of(new AttachedEffect.MineRay(style)));
        held.put("held_shield", List.of(new AttachedEffect.Shield()));
        held.put("held_storm_wing", List.of(new AttachedEffect.StormWing(20)));
        held.put("held_balls", IntStream.range(0, 5).<AttachedEffect>mapToObj(i ->
                new AttachedEffect.ElectronBall(new Vec3(.5 * i - 1, .5 + .25 * i, 1), 0)).toList());
        return held;
    }

    private static List<String> names() {
        return Stream.concat(VfxPreview.names().stream(), HELD.keySet().stream()).toList();
    }

    private static void play(ServerPlayer player, String name) {
        if (HELD.containsKey(name)) HELD.get(name).forEach(effect -> PLAYING.add(AttachedEffects.start(player, effect)));
        else VfxPreview.play(player, name);
    }

    private static void stop() {
        PLAYING.forEach(AttachedEffects.Handle::stop);
        PLAYING.clear();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("academy.vfxGate") || Boolean.getBoolean("academy.vfxGate.scenes")) return;
        Minecraft mc = Minecraft.getInstance();
        if (!GateWorld.ready(mc)) return;
        var server = mc.getSingleplayerServer();
        if (++warmup < 100) return;
        if (warmup == 100) {
            mc.options.pauseOnLostFocus = false;
            mc.mouseHandler.releaseMouse();
            mc.options.hideGui = true;
            mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.setScreen(null);
            var id = mc.player.getUUID();
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(id);
                var level = player.serverLevel();
                level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
                level.setWeatherParameters(1_000_000, 0, false, false);
                level.setDayTime(18_000);
                player.setGameMode(GameType.SPECTATOR);
                player.teleportTo(level, player.getX(), 200, player.getZ(), 0, 0);
            });
            return;
        }
        if (warmup < 200) return;
        // -Dacademy.vfxGate.only=<prefix> narrows the run.
        String prefix = System.getProperty("academy.vfxGate.only", "");
        List<String> names = names().stream().filter(n -> n.startsWith(prefix)).toList();
        if (index >= names.size()) {
            if (++age == 40) mc.stop();
            return;
        }
        String name = names.get(index);
        // 启动时鼠标可能已经把视角带歪。
        mc.player.setYRot(0);
        mc.player.setXRot(0);
        if (age == 0) {
            // 自己身上的特效要从背后看；采矿光束就是给第一人称看的。
            mc.options.setCameraType(HELD.containsKey(name) && !name.startsWith("held_ray")
                    ? CameraType.THIRD_PERSON_BACK : CameraType.FIRST_PERSON);
            var id = mc.player.getUUID();
            server.execute(() -> play(server.getPlayerList().getPlayer(id), name));
        }
        if (age == HELD_TICKS) server.execute(ArcVfxGate::stop);
        int frame = FRAMES.indexOf(age);
        if (frame >= 0) Screenshot.grab(mc.gameDirectory, "vfx_" + name + "_" + frame + ".png",
                mc.getMainRenderTarget(), message -> LogUtils.getLogger().info("VFX_GATE {}", message.getString()));
        if (++age >= SPACING) {
            age = 0;
            index++;
        }
    }
}
