package com.mohistmc.academy.client.skill;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.client.ChargingHudOverlay;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.SkillPreset;
import com.mohistmc.academy.world.entity.CoinEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.joml.Matrix4f;

/** Railgun: braced hand, the arc burst around the arm, and the coin toss timing bar. */
final class RailgunClient extends ClientSkill {
    private static final ResourceLocation ICON = ResourceLocation.fromNamespaceAndPath(
            AcademyCraft.MODID, "textures/effects/railgun.png");
    /** 40 images at 40 ms each. */
    private static final int BURST_TICKS = 32;
    private static final ResourceLocation[] BURST_FRAMES = java.util.stream.IntStream.range(0, 40)
            .mapToObj(i -> ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "textures/effects/arc_burst/" + i + ".png"))
            .toArray(ResourceLocation[]::new);

    private long burstStartTick = Long.MIN_VALUE;
    private boolean wasCharging;

    RailgunClient(String id) { super(id); }

    /** The old railgun charge identity: coin/ray art. */
    @Override public ResourceLocation chargeIcon() { return ICON; }

    @Override public void reset() {
        burstStartTick = Long.MIN_VALUE;
        wasCharging = false;
    }

    @Override public void tick(Minecraft mc, PlayerAbilityData data) {
        boolean charging = charging();
        if (charging && !wasCharging) burstStartTick = mc.player.level().getGameTime();
        wasCharging = charging;
    }

    @Override public void renderHand(RenderHandEvent event, Minecraft mc) {
        PoseStack pose = event.getPoseStack();
        if (charging()) {
            float progress = ChargingHudOverlay.chargeProgress();
            float recoilTension = progress * progress;
            // Applied before vanilla renders the held item/arm. This preserves other
            // render layers and recreates the old lowered-then-braced firing posture.
            pose.translate(-0.08 * recoilTension, 0.055 * recoilTension, -0.12 * recoilTension);
            pose.mulPose(Axis.XP.rotationDegrees(-11f * recoilTension));
            pose.mulPose(Axis.ZP.rotationDegrees(-5f * recoilTension));
        }
        float age = burstAge(mc.player, event.getPartialTick(), true);
        if (age < 0 || age >= BURST_TICKS) return;
        pose.pushPose();
        pose.translate(.26, -.12, -.24);
        pose.scale(.4f, .4f, 1f);
        renderBurst(pose, event.getMultiBufferSource(), age);
        pose.popPose();
    }

    /** Third-person counterpart of the old PlayerRenderHook used for coin tosses. */
    @Override public void renderPlayer(RenderPlayerEvent.Post event, Minecraft mc) {
        Player player = event.getEntity();
        if (player == mc.player && mc.options.getCameraType().isFirstPerson()) return;
        float age = burstAge(player, event.getPartialTick(), player == mc.player);
        if (age < 0 || age >= BURST_TICKS) return;
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(0, .2, -1);
        pose.mulPose(Axis.XP.rotationDegrees(-player.getXRot()));
        pose.scale(.55f, .55f, 1f);
        renderBurst(pose, event.getMultiBufferSource(), age);
        pose.popPose();
    }

    private float burstAge(Player player, float partial, boolean includeLocalCharge) {
        float best = Float.POSITIVE_INFINITY;
        for (CoinEntity coin : player.level().getEntitiesOfClass(CoinEntity.class,
                player.getBoundingBox().inflate(2, 12, 2),
                candidate -> candidate.isAlive() && candidate.getThrower() == player)) {
            float age = coin.tickCount + partial;
            if (age >= 0 && age < best) best = age;
        }
        if (includeLocalCharge && burstStartTick != Long.MIN_VALUE) {
            // 游戏时间倒退（例如换了世界）时 age 为负，不会误放。
            float age = player.level().getGameTime() + partial - burstStartTick;
            if (age >= 0 && age < BURST_TICKS) best = Math.min(best, age);
        }
        return Float.isFinite(best) ? best : -1;
    }

    private static void renderBurst(PoseStack pose, MultiBufferSource buffers, float age) {
        ResourceLocation texture = BURST_FRAMES[Math.clamp((int) (age * 1.25f), 0, BURST_FRAMES.length - 1)];
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(texture));
        Matrix4f matrix = pose.last().pose();
        SkillAimRenderer.vertex(out, matrix, -1, -1, 0, 1, 1, 1, 1, 1);
        SkillAimRenderer.vertex(out, matrix, -1, 1, 0, 0, 1, 1, 1, 1);
        SkillAimRenderer.vertex(out, matrix, 1, 1, 1, 0, 1, 1, 1, 1);
        SkillAimRenderer.vertex(out, matrix, 1, -1, 1, 1, 1, 1, 1, 1);
    }

    /** While the own coin is airborne: toss progress, with the part Railgun accepts marked. */
    @Override public void renderIdleHud(GuiGraphics graphics, Minecraft mc, PlayerAbilityData data) {
        if (!data.hasAbility() || !data.isAbilityActive() || !inPreset(data)) return;
        var coins = mc.player.level().getEntitiesOfClass(CoinEntity.class,
                mc.player.getBoundingBox().inflate(2, 16, 2),
                coin -> coin.getThrower() == mc.player && !coin.isReturning());
        if (coins.isEmpty()) return;
        CoinEntity coin = coins.get(0);

        int barWidth = 120;
        int barHeight = 8;
        int x = (mc.getWindow().getGuiScaledWidth() - barWidth) / 2;
        int y = mc.getWindow().getGuiScaledHeight() - 84;
        float progress = Math.clamp(coin.syncedProgress(), 0, 1);
        int windowX = x + (int) (barWidth * coin.windowStart());
        boolean open = progress > coin.windowStart();
        graphics.fill(x, y, x + barWidth, y + barHeight, 0xFF333333);
        graphics.fill(windowX, y, x + barWidth, y + barHeight, 0xFF1E5F70);
        graphics.fill(x, y, x + (int) (barWidth * progress), y + barHeight, open ? 0xFF66EEFF : 0xFFFFFF00);
        graphics.fill(windowX, y - 2, windowX + 1, y + barHeight + 2, 0xFFFFFFFF);
        graphics.renderOutline(x, y, barWidth, barHeight, 0xFFFFFFFF);
        Component hint = Component.translatable(open ? "hud.academy.charge.release" : "hud.academy.charge.hold");
        graphics.drawString(mc.font, hint, (mc.getWindow().getGuiScaledWidth() - mc.font.width(hint)) / 2,
                y + barHeight + 3, 0xFFB8D8FF);
    }

    private boolean inPreset(PlayerAbilityData data) {
        for (int i = 0; i < SkillPreset.SLOT_COUNT; i++)
            if (id.equals(data.getCurrentPreset().getSlot(i))) return true;
        return false;
    }
}
