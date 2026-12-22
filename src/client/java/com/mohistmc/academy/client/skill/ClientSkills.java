package com.mohistmc.academy.client.skill;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.client.gui.LocationTeleportGui;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.client.render.RenderUtils;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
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

            @Override public void renderCue(GuiGraphics graphics, boolean held, int screenWidth, int screenHeight) {
                if (!held) return;
                int size = 32;
                RenderUtils.render(size, size, screenWidth / 2 - size / 2, screenHeight / 2 - size / 2, graphics,
                        SkillAimRenderer.TP_MARK_FRAMES[(int) (System.currentTimeMillis() / 70L & 7L)]);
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
