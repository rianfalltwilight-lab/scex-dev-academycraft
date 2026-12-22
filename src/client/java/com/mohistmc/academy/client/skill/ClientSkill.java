package com.mohistmc.academy.client.skill;

import com.mohistmc.academy.client.ChargingHudOverlay;
import com.mohistmc.academy.skill.PlayerAbilityData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

/**
 * 一个技能在客户端的专属表现：瞄准画面、手部动作、额外的 HUD、自己的按键模式。
 *
 * <p>只负责表现和输入，不决定施法结果。按住/开关、蓄力条提示、施法音效由技能类自己声明
 * （见 {@code SkillEffect#input} 和 {@code ChargingSkillEffect}），不写在这里。
 */
public abstract class ClientSkill {
    public final String id;

    protected ClientSkill(String id) { this.id = id; }

    /** 玩家自己正在施放这个技能（以服务端同步为准）。 */
    protected final boolean charging() { return ChargingHudOverlay.isCharging(id); }

    protected final float proficiency(PlayerAbilityData data) { return data.getProficiency(id); }

    /** {@code SkillInput.CLIENT} 的技能按下按键时调用。 */
    public void press(Minecraft mc) {}

    /** 每个客户端 tick，不管有没有在施法。 */
    public void tick(Minecraft mc, PlayerAbilityData data) {}

    /** 回到初始状态。换世界、断线时调用，此时连接可能已经关闭，不能发包。 */
    public void reset() {}

    /** 每帧在世界里画；开着界面时不调用。 */
    public void renderWorld(RenderLevelStageEvent event, Minecraft mc, PlayerAbilityData data) {}

    /** 画第一人称主手之前。 */
    public void renderHand(RenderHandEvent event, Minecraft mc) {}

    /** 画完一个玩家之后；{@code event} 里可能是别的玩家。 */
    public void renderPlayer(RenderPlayerEvent.Post event, Minecraft mc) {}

    /** 自己画蓄力进度和松键提示 {@code hint}，返回 true；返回 false 就照常画通用的蓄力条。 */
    public boolean renderDial(GuiGraphics graphics, Component hint, int screenWidth, int screenHeight) { return false; }

    /** 没有蓄力条的时候，在蓄力条的位置画。 */
    public void renderIdleHud(GuiGraphics graphics, Minecraft mc, PlayerAbilityData data) {}

    /** 蓄力条右侧的图标；没有就是 null。 */
    public ResourceLocation chargeIcon() { return null; }

    /** 技能栏里这个技能在准星附近的提示图；{@code held} 表示它的按键正按着。 */
    public void renderCue(GuiGraphics graphics, boolean held, int screenWidth, int screenHeight) {}

    /** 技能自己的操作模式是否开着，开着时技能栏图标加紫色边框。 */
    public boolean modeActive() { return false; }

    /** 操作模式等着按哪些键，写在技能栏图标旁边；不需要就是 null。 */
    public String modeKeys() { return null; }

    /** 施法期间的屏幕波纹；没有就是 null。 */
    public Waves waves() { return null; }

    /** 1.0.7 WaveEffectUI 的参数。 */
    public record Waves(float maxAlpha, float averageSize, float intensity) {}
}
