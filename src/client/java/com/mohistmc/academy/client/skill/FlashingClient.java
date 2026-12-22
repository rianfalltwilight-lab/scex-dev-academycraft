package com.mohistmc.academy.client.skill;

import com.mohistmc.academy.client.ClientPacketBridge;
import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.network.FlashingActionPacket;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.ability.teleporter.FlashingTargeting;
import com.mohistmc.academy.client.render.RenderUtils;
import com.mohistmc.academy.world.AcademyParticles;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Flashing 的操作模式：开启后按住方向键显示落点，松开时请求服务端传送过去。
 * 方向键跟随玩家的移动键位（1.12.2 就是这样），不写死 WASD。
 */
public final class FlashingClient extends ClientSkill {
    /** 0=左 1=右 2=前 3=后，和 {@link FlashingTargeting#direction} 一致。 */
    private static final ResourceLocation[] CUES = java.util.stream.Stream.of("a", "d", "w", "s")
            .map(key -> ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID,
                    "textures/abilities/teleporter/flashing/" + key + ".png"))
            .toArray(ResourceLocation[]::new);

    private boolean active;
    private int heldDirection = -1;

    FlashingClient(String id) { super(id); }

    public void setActive(boolean active) {
        this.active = active;
        if (!active) heldDirection = -1;
    }

    @Override public void reset() { setActive(false); }

    @Override public void press(Minecraft mc) {
        send(active ? FlashingActionPacket.END : FlashingActionPacket.START);
    }

    /** 处理移动键的按下和松开；模式开着时方向键归它，返回 true。 */
    public boolean handleKey(Minecraft mc, int action, java.util.function.Predicate<KeyMapping> matches) {
        if (!active || mc.screen != null) return false;
        KeyMapping[] keys = {mc.options.keyLeft, mc.options.keyRight, mc.options.keyUp, mc.options.keyDown};
        int direction = 0;
        while (direction < keys.length && !matches.test(keys[direction])) direction++;
        if (direction == keys.length) return false;
        if (action == GLFW.GLFW_PRESS && heldDirection == -1) {
            heldDirection = direction;
            send(FlashingActionPacket.HOLD_BASE + direction);
        } else if (action == GLFW.GLFW_RELEASE && heldDirection == direction) {
            send(FlashingActionPacket.RELEASE_BASE + direction);
            heldDirection = -1;
        }
        return true;
    }

    @Override public void tick(Minecraft mc, PlayerAbilityData data) {
        if (!active || heldDirection < 0) return;
        if (mc.screen != null || !mc.isWindowActive()) {
            send(FlashingActionPacket.CANCEL_BASE + heldDirection);
            heldDirection = -1;
            return;
        }
        // Heartbeats distinguish a legitimately long hold from a lost key-up packet.
        if (mc.player.tickCount % 10 == 0) send(FlashingActionPacket.HOLD_BASE + heldDirection);
        Vec3 marker = marker(mc, data);
        if (marker != null && mc.level.random.nextDouble() < .4) {
            mc.level.addParticle(AcademyParticles.TELEPORT.get(),
                    marker.x + mc.level.random.nextDouble() * 2 - 1,
                    marker.y + .2 + mc.level.random.nextDouble() * 1.4 - 1.6,
                    marker.z + mc.level.random.nextDouble() * 2 - 1,
                    (mc.level.random.nextDouble() * 2 - 1) * .03,
                    mc.level.random.nextDouble() * .05,
                    (mc.level.random.nextDouble() * 2 - 1) * .03);
        }
    }

    @Override public void renderWorld(RenderLevelStageEvent event, Minecraft mc, PlayerAbilityData data) {
        if (!active || heldDirection < 0) return;
        Vec3 marker = marker(mc, data);
        if (marker != null) SkillAimRenderer.playerMark(event, mc, marker, true);
    }

    /** 只是预览，服务端会自己重算落点。 */
    private Vec3 marker(Minecraft mc, PlayerAbilityData data) {
        return FlashingTargeting.destination(mc.player, FlashingTargeting.direction(mc.player, heldDirection),
                12 + 6 * proficiency(data));
    }

    @Override public boolean modeActive() { return active; }

    @Override public String modeKeys() { return active && heldDirection < 0 ? "WASD" : null; }

    @Override public void renderCue(GuiGraphics graphics, boolean held, int screenWidth, int screenHeight) {
        if (held || !active || heldDirection < 0) return;
        int size = 28;
        RenderUtils.render(size, size, screenWidth / 2 - size / 2, screenHeight / 2 + 18, graphics, CUES[heldDirection]);
    }

    private static void send(int action) { PacketDistributor.sendToServer(new FlashingActionPacket(action, ClientPacketBridge.flashingEpoch())); }
}
