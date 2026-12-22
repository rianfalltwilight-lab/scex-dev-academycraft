package com.mohistmc.academy.client.gui;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.client.KeyInputHandler;
import com.mohistmc.academy.config.ACConfig;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.Skill;
import com.mohistmc.academy.skill.SkillPreset;
import com.mohistmc.academy.skill.SkillRegistry;
import com.mohistmc.academy.utils.RenderUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * 技能 HUD — 参照旧版 KeyHintUI，仅显示按键+图标+冷却遮罩。
 */
@OnlyIn(Dist.CLIENT)
public class AbilityHudOverlay {

    private static final ResourceLocation TEX_ICON_BACK =
            ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "textures/guis/key_hint/icon_back.png");
    private static final ResourceLocation[] TP_MARK_FRAMES = java.util.stream.IntStream.range(0, 8)
            .mapToObj(i -> ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "textures/effects/tp_mark/" + i + ".png"))
            .toArray(ResourceLocation[]::new);
    private static final ResourceLocation[] FLASHING_CUES = {
            ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "textures/abilities/teleporter/flashing/a.png"),
            ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "textures/abilities/teleporter/flashing/d.png"),
            ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "textures/abilities/teleporter/flashing/w.png"),
            ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "textures/abilities/teleporter/flashing/s.png")
    };

    private static final int ICON_SIZE = 18;
    private static final int SLOT_SPACING = 6;
    private static final int MARGIN = 12;
    private static final CooldownDial COOLDOWNS = new CooldownDial();

    public static void resetClientSession() {
        COOLDOWNS.clear();
    }

    public static void render(GuiGraphics graphics, DeltaTracker partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || mc.options.hideGui) return;
        if (!ACConfig.Client.showHud() || !ACConfig.Client.showKeyHints()) return;

        PlayerAbilityData data = mc.player.getData(AcademyAttachments.PLAYER_ABILITY);
        if (!data.hasAbility()) return;
        boolean inactive = !data.isAbilityActive();
        if (inactive && !ACConfig.Client.showHudWhenInactive()) return;

        GuiGraphics g = graphics;
        if (inactive) g.setColor(0.6f, 0.6f, 0.6f, 0.45f);
        try {
            renderHints(mc, g, data);
        } finally {
            if (inactive) g.setColor(1f, 1f, 1f, 1f);
        }
    }

    private static void renderHints(Minecraft mc, GuiGraphics g, PlayerAbilityData data) {
        // keyHintScale: draw the column in a scaled space so its right-centre anchor stays put.
        float scale = ACConfig.Client.keyHintScale();
        g.pose().pushPose();
        g.pose().scale(scale, scale, 1);
        try {
            renderHintsScaled(mc, g, data, scale);
        } finally {
            g.pose().popPose();
        }
    }

    private static void renderHintsScaled(Minecraft mc, GuiGraphics g, PlayerAbilityData data, float scale) {
        int screenW = Math.round(mc.getWindow().getGuiScaledWidth() / scale);
        int screenH = Math.round(mc.getWindow().getGuiScaledHeight() / scale);

        SkillPreset preset = data.getCurrentPreset();

        // 收集有技能的槽位
        List<Integer> activeSlots = new ArrayList<>();
        for (int i = 0; i < SkillPreset.SLOT_COUNT; i++) {
            if (preset.getSlot(i) != null) activeSlots.add(i);
        }
        if (activeSlots.isEmpty()) return;

        int rowHeight = ICON_SIZE + 6 + SLOT_SPACING;
        int totalH = (activeSlots.size() - 1) * rowHeight + ICON_SIZE;
        int x = Math.clamp(screenW - ICON_SIZE - MARGIN + ACConfig.Client.keyHintX(),
                0, Math.max(0, screenW - ICON_SIZE));
        int y = Math.clamp(screenH / 2 - totalH / 2 + ACConfig.Client.keyHintY(),
                0, Math.max(0, screenH - totalH));

        // 单独画的每个色块、图标和文字都是一次 draw call，所以同一类内容集中为所有行一起画。
        // 各行互不重叠；行内的先后顺序是边框、图标、冷却遮罩、文字。
        List<Hint> hints = new ArrayList<>(activeSlots.size());
        for (int row = 0; row < activeSlots.size(); row++) {
            int slot = activeSlots.get(row);
            Skill skill = SkillRegistry.getSkill(data.getCurrentAbility(), preset.getSlot(slot));
            hints.add(new Hint(slot, y + row * rowHeight, skill,
                    skill == null ? 0 : data.getCooldownTicks(skill.getId())));
        }
        g.drawManaged(() -> { for (Hint hint : hints) drawFrame(g, hint, x); });
        for (Hint hint : hints) drawIcon(g, hint, x, screenW, screenH);
        g.drawManaged(() -> {
            for (Hint hint : hints) drawCooldownMask(g, hint, x);
            for (Hint hint : hints) drawText(mc, g, hint, x, slotLabel(hint.slot));
        });
    }

    /** 一行提示；预设里是其他系的技能时 {@code skill} 为 null。 */
    private record Hint(int slot, int y, Skill skill, int cooldown) {
        boolean flashingActive() {
            return skill != null && "flashing".equals(skill.getId()) && !KeyInputHandler.isSkillHeld(slot)
                    && KeyInputHandler.isFlashingActive();
        }
    }

    private static String slotLabel(int slot) {
        KeyMapping[] keys = KeyInputHandler.getSkillKeys();
        return slot < keys.length ? keys[slot].getTranslatedKeyMessage().getString() : "?";
    }

    private static void drawFrame(GuiGraphics g, Hint hint, int x) {
        // Old 1.0.7 identity: blue key-hint frame plus the actual per-skill icon.
        g.fill(x, hint.y, x + ICON_SIZE, hint.y + ICON_SIZE, 0xCC10283A);
        g.renderOutline(x, hint.y, ICON_SIZE, ICON_SIZE, 0xFF4488CC);
        if (hint.skill == null) return;
        // Immediate held/toggled feedback. These highlights never predict a
        // successful activation; synchronized data/cooldown remains authoritative.
        if (KeyInputHandler.isSkillHeld(hint.slot)) {
            int pulse = ACConfig.Client.reduceFlashing()
                    || ((System.currentTimeMillis() / 140L) & 1L) == 0L ? 0xFFFFFFFF : 0xFF55CCFF;
            g.renderOutline(x - 1, hint.y - 1, ICON_SIZE + 2, ICON_SIZE + 2, pulse);
        } else if (hint.flashingActive()) {
            g.renderOutline(x - 1, hint.y - 1, ICON_SIZE + 2, ICON_SIZE + 2, 0xFFBB66FF);
        }
    }

    private static void drawIcon(GuiGraphics g, Hint hint, int x, int screenW, int screenH) {
        if (hint.skill == null) return;
        RenderUtils.render(ICON_SIZE - 2, ICON_SIZE - 2, x + 1, hint.y + 1, g, hint.skill.getIconLocation());
        if (KeyInputHandler.isSkillHeld(hint.slot) && "mark_teleport".equals(hint.skill.getId())) {
            int frame = (int) ((System.currentTimeMillis() / 70L) & 7L);
            int markSize = 32;
            RenderUtils.render(markSize, markSize,
                    screenW / 2 - markSize / 2, screenH / 2 - markSize / 2, g, TP_MARK_FRAMES[frame]);
        } else if (hint.flashingActive() && flashingCue() >= 0) {
            int size = 28;
            RenderUtils.render(size, size, screenW / 2 - size / 2, screenH / 2 + 18, g, FLASHING_CUES[flashingCue()]);
        }
    }

    /** 当前按住的方向，没有按住时为 -1。 */
    private static int flashingCue() {
        int direction = KeyInputHandler.getFlashingHeldDirection();
        return direction < FLASHING_CUES.length ? direction : -1;
    }

    /** 冷却遮罩 — 原版风格：从上往下覆盖，随冷却减少向上收缩 */
    private static void drawCooldownMask(GuiGraphics g, Hint hint, int x) {
        if (hint.skill == null) return;
        int height = (int) (ICON_SIZE * COOLDOWNS.fraction(hint.skill.getId(), hint.cooldown));
        if (height > 0) g.fill(x, hint.y, x + ICON_SIZE, hint.y + height, 0xAA000000);
    }

    private static void drawText(Minecraft mc, GuiGraphics g, Hint hint, int x, String keyLabel) {
        g.drawString(mc.font, keyLabel, x - mc.font.width(keyLabel) - 6,
                hint.y + (ICON_SIZE - mc.font.lineHeight) / 2, 0xFF4488CC, false);
        if (hint.flashingActive() && flashingCue() < 0)
            g.drawString(mc.font, "WASD", x - mc.font.width("WASD") - 6,
                    hint.y + ICON_SIZE - mc.font.lineHeight, 0xFFCC99FF, false);
        if (hint.cooldown > 0 && ACConfig.Client.showCooldownSeconds()) {
            String seconds = cooldownLabel(hint.cooldown);
            g.drawString(mc.font, seconds, x + (ICON_SIZE - mc.font.width(seconds)) / 2,
                    hint.y + (ICON_SIZE - mc.font.lineHeight) / 2 + 1, 0xFFFFFFFF, true);
        }
    }

    /** "2.4" below ten seconds, whole seconds above. */
    static String cooldownLabel(int ticks) {
        double seconds = Math.max(0, ticks) / 20.0;
        return seconds < 10 ? String.format(java.util.Locale.ROOT, "%.1f", seconds)
                : Integer.toString((int) Math.ceil(seconds));
    }
}
