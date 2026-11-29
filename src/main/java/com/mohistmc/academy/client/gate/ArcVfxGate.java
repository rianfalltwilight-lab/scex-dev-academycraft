package com.mohistmc.academy.client.gate;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.command.VfxPreview;
import com.mojang.logging.LogUtils;
import java.util.List;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Default-inert screenshot run over {@link VfxPreview}: with {@code -Dacademy.vfxGate=true} the
 * client plays every preview at night high above the ground, saves five frames of each (arcs
 * flicker, so one frame may be blank) and quits.  A saved file says nothing about fidelity.
 */
@EventBusSubscriber(modid = AcademyCraft.MODID, value = Dist.CLIENT)
public final class ArcVfxGate {
    private static final List<Integer> FRAMES = List.of(2, 4, 6, 8, 10);
    /** Longer than a preview lives, so one never shows in the next one's frames. */
    private static final int SPACING = VfxPreview.LIFE + 20;
    private static int warmup, index, age;

    private ArcVfxGate() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("academy.vfxGate")) return;
        Minecraft mc = Minecraft.getInstance();
        var server = mc.getSingleplayerServer();
        if (mc.player == null || mc.level == null || server == null || mc.getOverlay() != null) return;
        if (++warmup < 100) return;
        if (warmup == 100) {
            mc.options.pauseOnLostFocus = false;
            mc.mouseHandler.releaseMouse();
            mc.options.hideGui = true;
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
        List<String> names = VfxPreview.names().stream().filter(n -> n.startsWith(prefix)).toList();
        if (index >= names.size()) {
            if (++age == 40) mc.stop();
            return;
        }
        String name = names.get(index);
        if (age == 0) {
            var id = mc.player.getUUID();
            server.execute(() -> VfxPreview.play(server.getPlayerList().getPlayer(id), name));
        }
        int frame = FRAMES.indexOf(age);
        if (frame >= 0) Screenshot.grab(mc.gameDirectory, "vfx_" + name + "_" + frame + ".png",
                mc.getMainRenderTarget(), message -> LogUtils.getLogger().info("VFX_GATE {}", message.getString()));
        if (++age >= SPACING) {
            age = 0;
            index++;
        }
    }
}
