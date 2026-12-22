package com.mohistmc.academy.client.skill;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.client.ChargingHudOverlay;
import com.mohistmc.academy.client.gui.LocationTeleportGui;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.PlayerAbilityData;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

/** 有专属客户端表现的技能都登记在这里；其余技能只用通用的按键、蓄力条和音效。 */
@EventBusSubscriber(modid = AcademyCraft.MODID, value = Dist.CLIENT)
public final class ClientSkills {
    private static final Map<String, ClientSkill> BY_ID = new LinkedHashMap<>();
    private static final ClientSkill NONE = new ClientSkill("") {};

    public static final FlashingClient FLASHING = register(new FlashingClient("flashing"));

    static {
        register(new RailgunClient("railgun"));
        register(new ThunderClapClient("thunder_clap"));
        register(new StormWingClient("storm_wing"));
        register(new GroundShockClient("ground_shock"));
        register(new VectorPunchClient("dir_shock", 50, 50, true));
        register(new VectorPunchClient("dir_blast", 160, 40, false));
        register(new ClientSkill("location_teleport") {
            @Override public void press(Minecraft mc) { mc.setScreen(new LocationTeleportGui()); }
        });

        register(new ClientSkill("mark_teleport") {
            @Override public void renderWorld(RenderLevelStageEvent event, Minecraft mc, PlayerAbilityData data) {
                if (charging()) SkillAimRenderer.teleportMark(event, mc, data, proficiency(data));
            }

            /** 进度就是地上的刻度线，准星下方写着能传多远。 */
            @Override public boolean renderDial(GuiGraphics graphics, Component hint, int screenWidth, int screenHeight) {
                Minecraft mc = Minecraft.getInstance();
                PlayerAbilityData data = mc.player.getData(AcademyAttachments.PLAYER_ABILITY);
                graphics.drawCenteredString(mc.font, Component.translatable("ac.hud.blink_distance",
                        Math.round(SkillAimRenderer.markDistance(data, proficiency(data)))), screenWidth / 2, screenHeight / 2 + 12, 0xE8DEFF);
                graphics.drawCenteredString(mc.font, hint, screenWidth / 2, screenHeight / 2 + 23, 0x9B7BFF);
                return true;
            }
        });
        register(new ClientSkill("meltdowner") {
            /** 进度是绕着准星的刻度环，读数和提示写在环的右上方；第三人称看不到环。 */
            @Override public boolean renderDial(GuiGraphics graphics, Component hint, int screenWidth, int screenHeight) {
                Minecraft mc = Minecraft.getInstance();
                if (!mc.options.getCameraType().isFirstPerson()) return false;
                int full = 40, reached = Math.min(ChargingHudOverlay.currentTicks(), full), color = reached >= full ? 0xF0FFEE : 0x3DF070;
                int x = screenWidth / 2 + screenHeight * 3 / 10, y = screenHeight / 2 - screenHeight / 5;
                graphics.drawString(mc.font, reached + " / " + full, x, y, color);
                graphics.drawString(mc.font, hint, x, y + 11, color);
                return true;
            }
        });
        aim("penetrate_teleport", SkillAimRenderer::penetrateMark);
        aim("flesh_ripping", SkillAimRenderer::fleshRipping);
        aim("threatening_teleport", SkillAimRenderer::threateningTeleport);
        aim("shift_tp", SkillAimRenderer::shiftTeleport);
        aim("jet_engine", (event, mc, data, proficiency) -> SkillAimRenderer.jetEngine(event, mc));
        aim("vec_accel", (event, mc, data, proficiency) -> SkillAimRenderer.vecAccel(event, mc, proficiency));

        waves("vec_deviation", new ClientSkill.Waves(.2f, 100f, 1.4f));
        waves("vec_reflection", new ClientSkill.Waves(.4f, 110f, 1.6f));
    }

    private ClientSkills() {}

    private static <T extends ClientSkill> T register(T skill) {
        if (BY_ID.put(skill.id, skill) != null) throw new IllegalStateException("Duplicate client skill " + skill.id);
        return skill;
    }

    @FunctionalInterface
    private interface Aim {
        void render(RenderLevelStageEvent event, Minecraft mc, PlayerAbilityData data, float proficiency);
    }

    /** 只有瞄准画面的技能。 */
    private static void aim(String id, Aim aim) {
        register(new ClientSkill(id) {
            @Override public void renderWorld(RenderLevelStageEvent event, Minecraft mc, PlayerAbilityData data) {
                if (charging()) aim.render(event, mc, data, proficiency(data));
            }
        });
    }

    private static void waves(String id, ClientSkill.Waves waves) {
        register(new ClientSkill(id) {
            @Override public Waves waves() { return waves; }
        });
    }

    /** 没有专属表现的技能返回一个什么都不做的对象，不会是 null。 */
    public static ClientSkill get(String id) { return BY_ID.getOrDefault(id, NONE); }

    public static Iterable<ClientSkill> all() { return BY_ID.values(); }

    /** 只清本地状态，不发包。 */
    public static void reset() { BY_ID.values().forEach(ClientSkill::reset); }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) { reset(); return; }
        PlayerAbilityData data = mc.player.getData(AcademyAttachments.PLAYER_ABILITY);
        for (ClientSkill skill : BY_ID.values()) skill.tick(mc, data);
    }

    @SubscribeEvent
    public static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;
        PlayerAbilityData data = mc.player.getData(AcademyAttachments.PLAYER_ABILITY);
        for (ClientSkill skill : BY_ID.values()) skill.renderWorld(event, mc, data);
    }

    @SubscribeEvent
    public static void renderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getHand() != InteractionHand.MAIN_HAND || mc.player == null || mc.level == null) return;
        for (ClientSkill skill : BY_ID.values()) skill.renderHand(event, mc);
    }

    @SubscribeEvent
    public static void renderPlayer(RenderPlayerEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        for (ClientSkill skill : BY_ID.values()) skill.renderPlayer(event, mc);
    }
}
