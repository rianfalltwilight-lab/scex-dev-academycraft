package com.mohistmc.academy.client.gate;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.client.ChargingHudOverlay;
import com.mohistmc.academy.client.effect.WorldEffectRenderer;
import com.mohistmc.academy.network.AttachedEffectEndPacket;
import com.mohistmc.academy.network.AttachedEffectPacket;
import com.mohistmc.academy.network.SkillEffectPacket;
import com.mohistmc.academy.skill.AbilityCategory;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.world.effect.AttachedEffect;
import com.mohistmc.academy.world.effect.SkillEffect;
import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/**
 * 新一批技能特效的截图：{@code ./gradlew runClientVfxGate -PvfxScenes=true}。平地上摆一面墙和几只不动的僵尸，
 * 白天和夜里各放一遍，把世界放慢到每秒 4 tick，按特效自己的时间抓帧。截图只供人看，不代表画面对不对。
 */
@EventBusSubscriber(modid = AcademyCraft.MODID, value = Dist.CLIENT)
public final class SkillVfxGate {
    private static final boolean ENABLED = Boolean.getBoolean("academy.vfxGate.scenes");
    private static final String ONLY = System.getProperty("academy.vfxGate.only", "");
    private static final int GROUND = -60, REST = 12;

    /** {@code times} 是抓帧的时刻；{@code tick} 每 tick 调用一次，从 0 开始。 */
    private record Scene(String name, CameraType camera, Vec3 stand, float yaw, float pitch, IntConsumer tick, float... times) {}

    private static final float[] SHOT = {.4F, 1.2F, 2, 3, 5, 8, 11, 12.5F, 14, 17, 22, 30, 45, 70, 100};
    private static final float[] SHORT = {.4F, 1.2F, 2, 2.8F, 3.6F, 4.6F, 5.4F, 6.2F, 7.5F, 9, 12, 16, 22};
    private static final Vec3 HOME = new Vec3(.5, GROUND, .5), SIDE = new Vec3(-17.5, GROUND, 15.5);

    private static final List<Scene> SCENES = List.of(
            new Scene("cannon_fp", CameraType.FIRST_PERSON, HOME, 0, 0, SkillVfxGate::castCannon, 4, 14, 26, 38, 46,
                    50.4F, 51.2F, 52, 53, 55, 58, 61, 62.5F, 64, 67, 72, 80, 95, 120),
            new Scene("cannon_tp", CameraType.THIRD_PERSON_BACK, HOME, 0, 5, SkillVfxGate::castCannon, 14, 38, 50.4F, 52, 55, 61, 64),
            new Scene("cannon_side", CameraType.FIRST_PERSON, SIDE, -90, 0, age -> { if (age == 0) cannonFromDummy(); }, SHOT),
            new Scene("cannon_front", CameraType.FIRST_PERSON, new Vec3(3.5, GROUND, 24.5), 172, 0,
                    age -> { if (age == 0) cannonFromDummy(); }, .4F, 2, 4, 8, 13),
            new Scene("reflect_fp", CameraType.FIRST_PERSON, HOME, 0, 0, age -> { if (age == 0) reflect(); }, SHORT),
            new Scene("reflect_side", CameraType.FIRST_PERSON, new Vec3(-4.5, GROUND, 2.5), -90, 5, age -> { if (age == 0) reflect(); }, SHORT),
            new Scene("blink_fp", CameraType.FIRST_PERSON, HOME, 0, 10, age -> { if (age == 0) blinkSelf(); }, SHORT),
            new Scene("blink_tp", CameraType.THIRD_PERSON_FRONT, HOME, 0, 8, age -> { if (age == 0) blinkSelf(); }, SHORT),
            new Scene("blink_side", CameraType.FIRST_PERSON, new Vec3(.5, GROUND, 1.5), 0, 0, age -> { if (age == 0) blinkDummy(); }, SHORT),
            new Scene("blink_aim", CameraType.FIRST_PERSON, HOME, 0, 4,
                    age -> ChargingHudOverlay.setChargingState(Math.min(age, 30), 60, "mark_teleport"), 3, 6, 10, 18, 26));

    private static int warmup, scene, age = -REST, shot;
    private static boolean night;
    private static int dummy;

    private SkillVfxGate() {}

    private static List<Scene> scenes() { return SCENES.stream().filter(s -> s.name.startsWith(ONLY)).toList(); }

    private static void castCannon(int age) {
        Minecraft mc = Minecraft.getInstance();
        if (age == 0) WorldEffectRenderer.accept(new AttachedEffectPacket(mc.player.getId(), 9001, 0, new AttachedEffect.CannonCharge(5, 20, 40)));
        if (age < 50) ChargingHudOverlay.setChargingState(age, 40, "meltdowner");
        if (age != 50) return;
        ChargingHudOverlay.resetClientSession();
        WorldEffectRenderer.accept(new AttachedEffectEndPacket(9001));
        Vec3 eye = mc.player.getEyePosition(), look = mc.player.getLookAngle();
        WorldEffectRenderer.accept(new SkillEffectPacket(new SkillEffect.Cannon(mc.player.getId(), eye.add(look.scale(.1)),
                eye.add(look.scale(50)), 2.5F, 1)));
    }

    private static void cannonFromDummy() {
        Vec3 eye = HOME.add(0, 1.62, 0);
        WorldEffectRenderer.accept(new SkillEffectPacket(new SkillEffect.Cannon(dummy, eye, eye.add(0, 0, 50), 2.5F, 1)));
    }

    private static void reflect() {
        Vec3 at = HOME.add(.35, 1.1, 1.25), foe = HOME.add(-2, 1, 9);
        WorldEffectRenderer.accept(new SkillEffectPacket(new SkillEffect.Reflection(at, at.subtract(foe), foe.subtract(at), true)));
    }

    private static void blinkSelf() {
        WorldEffectRenderer.accept(new SkillEffectPacket(new SkillEffect.Blink(Minecraft.getInstance().player.getId(),
                HOME.add(-6, 0, -4), HOME)));
    }

    /** 僵尸从左边传到右边。 */
    private static void blinkDummy() {
        Vec3 from = new Vec3(4.5, GROUND, 8.5), to = new Vec3(-3.5, GROUND, 8.5);
        onServer(player -> {
            Entity zombie = player.serverLevel().getEntity(dummy);
            zombie.teleportTo(to.x, to.y, to.z);
        });
        WorldEffectRenderer.accept(new SkillEffectPacket(new SkillEffect.Blink(dummy, from, to)));
    }

    private static void onServer(Consumer<ServerPlayer> action) {
        Minecraft mc = Minecraft.getInstance();
        var id = mc.player.getUUID();
        var server = mc.getSingleplayerServer();
        server.execute(() -> action.accept(server.getPlayerList().getPlayer(id)));
    }

    private static void prepare(Minecraft mc) {
        mc.options.pauseOnLostFocus = false;
        mc.mouseHandler.releaseMouse();
        mc.options.cloudStatus().set(CloudStatus.OFF);
        mc.setScreen(null);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        onServer(player -> {
            ServerLevel level = player.serverLevel();
            var server = level.getServer();
            for (var rule : List.of(GameRules.RULE_DAYLIGHT, GameRules.RULE_WEATHER_CYCLE, GameRules.RULE_DOMOBSPAWNING))
                level.getGameRules().getRule(rule).set(false, server);
            server.setDifficulty(Difficulty.NORMAL, true);
            player.setGameMode(GameType.CREATIVE);
            for (BlockPos pos : BlockPos.betweenClosed(-7, GROUND, 28, 7, GROUND + 7, 30))
                level.setBlock(pos, (pos.getX() + pos.getY() & 3) == 0 ? Blocks.MOSSY_STONE_BRICKS.defaultBlockState()
                        : Blocks.STONE_BRICKS.defaultBlockState(), 3);
            for (int i = 0; i < 4; i++) level.setBlock(new BlockPos(-6 + i * 4, GROUND, 12 + i * 3), Blocks.OAK_LOG.defaultBlockState(), 3);
            for (int i = 0; i < 3; i++) mob(level, new Vec3(-2.5 + i * 3, GROUND, 18.5 + i), 180);
            dummy = mob(level, HOME, 0).getId();
            PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
            server.tickRateManager().setTickRate(4);
        });
    }

    private static Mob mob(ServerLevel level, Vec3 at, float yaw) {
        Mob mob = EntityType.ZOMBIE.create(level);
        mob.moveTo(at.x, at.y, at.z, yaw, 0);
        mob.setYBodyRot(yaw);
        mob.setYHeadRot(yaw);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        mob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        level.addFreshEntity(mob);
        return mob;
    }

    private static void stage(Minecraft mc, Scene next) {
        mc.options.setCameraType(next.camera);
        boolean dark = night;
        onServer(player -> {
            ServerLevel level = player.serverLevel();
            level.setDayTime(dark ? 18_000 : 5_000);
            boolean blink = next.name.startsWith("blink");
            String skill = blink ? "mark_teleport" : "meltdowner";
            PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
            data.setCurrentAbility(blink ? AbilityCategory.TELEPORTER : AbilityCategory.MELTDOWNER);
            data.setPlayerLevel(5);
            data.learnSkill(skill);
            data.setSlot(data.getCurrentPresetIndex(), 0, skill);
            data.setAbilityActive(true);
            data.recoverAll();
            data.syncTo(player);
            player.getInventory().clearContent();
            player.teleportTo(level, next.stand.x, next.stand.y, next.stand.z, next.yaw, next.pitch);
            // 演员：自己放技能时站到一边去，其余时候站在原点或传送起点。
            Vec3 mark = next.name.equals("blink_side") ? new Vec3(4.5, GROUND, 8.5)
                    : next.stand == HOME ? new Vec3(30.5, GROUND, -20.5) : HOME;
            level.getEntity(dummy).teleportTo(mark.x, mark.y, mark.z);
        });
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        if (!GateWorld.ready(mc)) return;
        if (++warmup == 60) prepare(mc);
        if (warmup < 90) return;
        List<Scene> scenes = scenes();
        if (scene >= scenes.size()) {
            if (night) {
                if (++age > 20) mc.stop();
                return;
            }
            night = true;
            scene = 0;
            age = -REST;
        }
        Scene now = scenes.get(scene);
        // 上一幕的熔痕没散干净就先等着。
        if (age == -REST && WorldEffectRenderer.activeCount() > 0) return;
        if (age == -REST) stage(mc, now);
        mc.player.setYRot(now.yaw);
        mc.player.setXRot(now.pitch);
        if (age >= 0) now.tick.accept(age);
        age++;
        if (age > now.times[now.times.length - 1] + 2) {
            ChargingHudOverlay.resetClientSession();
            age = -REST;
            shot = 0;
            scene++;
        }
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (!ENABLED || warmup < 90 || scene >= scenes().size() || age < 1) return;
        Scene now = scenes().get(scene);
        // age 在放完特效之后才加一，所以特效自己的时间是 age - 1 加上这一帧的小数。
        float time = age - 1 + event.getPartialTick().getGameTimeDeltaPartialTick(true);
        if (shot >= now.times.length || time < now.times[shot]) return;
        String file = String.format("scene_%s_%s_%02d_%05.1f.png", night ? "night" : "day", now.name, shot, time);
        shot++;
        Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), message -> LogUtils.getLogger().info("VFX_SCENE {}", file));
    }
}
