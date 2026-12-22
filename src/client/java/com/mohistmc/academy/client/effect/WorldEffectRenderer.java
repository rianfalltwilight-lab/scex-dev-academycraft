package com.mohistmc.academy.client.effect;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.network.AttachedEffectEndPacket;
import com.mohistmc.academy.network.AttachedEffectPacket;
import com.mohistmc.academy.network.BarrageEffectPacket;
import com.mohistmc.academy.network.BeamEffectPacket;
import com.mohistmc.academy.network.BloodEffectPacket;
import com.mohistmc.academy.network.SkillEffectPacket;
import com.mohistmc.academy.network.WaveRingsPacket;
import com.mohistmc.academy.world.effect.AttachedEffect;
import com.mohistmc.academy.world.effect.SkillEffect;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** 播放服务端发来的光束、血迹、光环，以及跟着实体的护盾、旋风、采矿光束和电子球。 */
@EventBusSubscriber(modid = AcademyCraft.MODID, value = Dist.CLIENT)
public final class WorldEffectRenderer {
    private static final ActiveEffects<WorldEffect.Fixed> FIXED = new ActiveEffects<>(256);
    /** 由服务端叫停，丢掉就补不回来，所以不设上限；数量受同时施法的人数限制。 */
    private static final ActiveEffects<WorldEffect.Attached> ATTACHED = new ActiveEffects<>(Integer.MAX_VALUE);

    private WorldEffectRenderer() {}

    public static void accept(BeamEffectPacket packet) { FIXED.add(new BeamEffect(packet)); }

    public static void accept(BarrageEffectPacket packet) { FIXED.add(new BarrageEffect(packet)); }

    public static void accept(WaveRingsPacket packet) { FIXED.add(new WaveRingsEffect(packet)); }

    public static void accept(SkillEffectPacket packet) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        FIXED.add(switch (packet.effect()) {
            case SkillEffect.Cannon cannon -> new CannonEffect(cannon, level);
            case SkillEffect.Reflection reflection -> new ReflectionEffect(reflection, level);
            case SkillEffect.Blink blink -> new BlinkEffect(blink, level);
        });
    }

    public static void accept(BloodEffectPacket packet) {
        for (var splash : packet.splashes()) FIXED.add(new BloodSplashEffect(packet.origin().add(splash.offset()), splash.scale()));
        for (var stain : packet.stains())
            FIXED.add(new BloodStainEffect(packet.origin().add(stain.offset()), stain.face(), stain.variant()));
    }

    public static void accept(AttachedEffectPacket packet) {
        var level = Minecraft.getInstance().level;
        Entity owner = level == null ? null : level.getEntity(packet.ownerId());
        if (owner == null) return;
        int id = packet.effectId(), age = packet.age();
        ATTACHED.all().removeIf(effect -> effect.id == id);
        ATTACHED.add(switch (packet.effect()) {
            case AttachedEffect.Shield shield -> new ShieldVisual(id, owner, age);
            case AttachedEffect.MineRay ray -> new MineRayVisual(id, owner, age, ray.style());
            case AttachedEffect.StormWing wing -> new StormWingVisual(id, owner, age, wing.chargeTicks());
            case AttachedEffect.ElectronBall ball -> new ElectronBallVisual(id, owner, age, ball);
            case AttachedEffect.CannonCharge charge -> new CannonChargeVisual(id, owner, age, charge);
        });
    }

    public static void accept(AttachedEffectEndPacket packet) {
        ATTACHED.all().removeIf(effect -> effect.id == packet.effectId() && !effect.stop());
    }

    /** 声音跟着旋风走，见 {@code AbilityLoopSoundManager}。 */
    public static void forEachStormWing(Consumer<StormWingVisual> action) {
        for (WorldEffect.Attached effect : ATTACHED.all()) if (effect instanceof StormWingVisual wing) action.accept(wing);
    }

    /** 这个实体刚传送完，正由特效一片片拼起来。 */
    static boolean blinking(int entity, float partial) {
        for (WorldEffect.Fixed effect : FIXED.all())
            if (effect instanceof BlinkEffect blink && blink.joining(entity, partial)) return true;
        return false;
    }

    public static int activeCount() { return FIXED.all().size() + ATTACHED.all().size(); }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var level = Minecraft.getInstance().level;
        FIXED.tick(effect -> effect.tick(level));
        ATTACHED.tick(effect -> effect.tick(level));
        ScreenImpact.tick();
    }

    /** 和实体画在同一阶段，水和云仍会挡在它们前面。 */
    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || activeCount() == 0) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        var canvas = new EffectCanvas(event.getCamera(), event.getPoseStack().last().pose());
        draw(FIXED, canvas, event, partial);
        draw(ATTACHED, canvas, event, partial);
        canvas.finish();
    }

    private static void draw(ActiveEffects<? extends WorldEffect> effects, EffectCanvas canvas, RenderLevelStageEvent event, float partial) {
        for (WorldEffect effect : effects.all()) if (effect.visible(event.getFrustum(), partial)) effect.draw(canvas, partial);
    }
}
