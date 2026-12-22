package com.mohistmc.academy.client;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.client.skill.ClientSkill;
import com.mohistmc.academy.client.skill.ClientSkills;
import com.mohistmc.academy.config.ACConfig;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.Skill;
import com.mohistmc.academy.skill.SkillRegistry;
import com.mohistmc.academy.client.render.RenderUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = AcademyCraft.MODID, value = Dist.CLIENT)
public class ChargingHudOverlay {

    private static final ChargePresentationState STATE = new ChargePresentationState();
    public static void setChargingState(int ticks, int max, String skillId) {
        STATE.accept(ticks, max, skillId);
    }

    public static void resetClientSession() {
        STATE.clear();
    }

    /** Read-only presentation state; skill authority remains on the server. */
    public static boolean isCharging(String skillId) {
        return STATE.active() && STATE.skill().equals(skillId);
    }

    /** 正在施放的技能 id；没有就是空字符串。 */
    public static String currentSkill() { return STATE.skill(); }

    public static float chargeProgress() {
        return STATE.progress(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true));
    }

    /** Interpolated presentation tick; never used to authorize a cast. */
    public static int currentTicks() { return STATE.ticks(); }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isAlive()) STATE.clear();
        else if (!mc.isPaused()) STATE.tick();
    }

    public static void render(GuiGraphics graphics, DeltaTracker partialTick) {
        if (!ACConfig.Client.showHud() || !ACConfig.Client.showChargingHud()) return;

        if (Minecraft.getInstance().screen != null) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;

        if (!STATE.active()) {
            PlayerAbilityData data = mc.player.getData(AcademyAttachments.PLAYER_ABILITY);
            for (ClientSkill skill : ClientSkills.all()) skill.renderIdleHud(graphics, mc, data);
            return;
        }

        int screenWidth = mc.getWindow().getGuiScaledWidth();
        int screenHeight = mc.getWindow().getGuiScaledHeight();

        int barWidth = 120;
        int barHeight = 10;
        int x = (screenWidth - barWidth) / 2;
        // Above the action bar (skill reject reasons) and the held-item name; 1.12.2 used -60.
        int y = screenHeight - 84;

        float progress = chargeProgress();
        String currentSkillId = STATE.skill();
        int progressWidth = (int) (barWidth * progress);
        int color = progress >= 1.0f ? 0xFF00FF00 : 0xFFFFFF00;
        PlayerAbilityData data = mc.player.getData(AcademyAttachments.PLAYER_ABILITY);
        Skill skill = data.hasAbility() && !currentSkillId.isEmpty()
                ? SkillRegistry.getSkill(data.getCurrentAbility(), currentSkillId)
                : null;
        Component hint = skill != null && skill.getEffect() instanceof ChargingSkillEffect<?> effect
                ? Component.translatable(effect.chargeHint(progress >= 1.0f)) : null;
        if (hint != null && ClientSkills.get(currentSkillId).renderDial(graphics, hint, screenWidth, screenHeight)) return;
        graphics.drawManaged(() -> {
            graphics.fill(x, y, x + barWidth, y + barHeight, 0xFF333333);
            graphics.fill(x, y, x + progressWidth, y + barHeight, color);
            graphics.renderOutline(x, y, barWidth, barHeight, 0xFFFFFFFF);
        });

        float scrolled = KeyInputHandler.scrollValue();
        boolean showsScroll = Float.isFinite(scrolled);
        if (showsScroll) {
            // The wheel sets the distance; 1.12.2 gave no on-screen hint that it does.
            Component wheel = Component.translatable("ac.hud.penetrate_scroll",
                    String.format(java.util.Locale.ROOT, "%.1f", scrolled));
            graphics.drawString(mc.font, wheel, (screenWidth - mc.font.width(wheel)) / 2, y + barHeight + 3, 0xFFCCDDFF);
        }

        if (skill != null) {
            Component name = Component.translatable(skill.getTranslationKey());
            int textWidth = mc.font.width(name);
            graphics.drawString(mc.font, name, (screenWidth - textWidth) / 2, y - 12, 0xFFFFFFFF);
            RenderUtils.render(16, 16, x - 18, y - 3,
                    graphics, skill.getIconLocation());
            ResourceLocation chargeIcon = ClientSkills.get(currentSkillId).chargeIcon();
            if (chargeIcon != null) RenderUtils.render(16, 16, x + barWidth + 3, y - 3, graphics, chargeIcon);
            if (hint == null) return;
            int hintWidth = mc.font.width(hint);
            int hintY = showsScroll ? y + barHeight + 14 : y + barHeight + 3;
            graphics.drawString(mc.font, hint, (screenWidth - hintWidth) / 2,
                    hintY, 0xFFB8D8FF);
        }
    }
}
