package com.mohistmc.academy.client.effect;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.config.ACConfig;
import com.mohistmc.academy.world.effect.SkillEffect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/**
 * 传送：起点的身体横着切成几片、错开、收成一条线，线划到落点，再一片片拼回来。
 *
 * <p>人在服务端已经到了落点，拼合期间把原来的模型藏起来，拼好的一刻再换回去。落点从第一帧起就看得到切片，
 * 不会有谁因此隐身。
 */
@EventBusSubscriber(modid = AcademyCraft.MODID, value = Dist.CLIENT)
final class BlinkEffect extends WorldEffect.Fixed {
    static final int VIOLET = 0x9B7BFF, PALE = 0xE8DEFF, DEEP = 0x4A2FB0;

    /** 切开、拼合、收尾各到第几 tick。 */
    private static final float CUT = 4, JOIN_FROM = 1, JOINED = 5.5F;
    private static final int LIFE = 26;

    /** 正在给切片录模型，这时不能藏。 */
    static boolean recording;

    private final int entityId;
    private final Vec3 from, to;
    private final int seed;
    private final boolean own;
    /** 看不见的人传送了：什么都不画，不然隐身等于没有。 */
    private final boolean unseen;
    private BodySlices body;

    BlinkEffect(SkillEffect.Blink blink, ClientLevel level) {
        super(LIFE, new AABB(blink.from(), blink.to()).inflate(2.5));
        entityId = blink.entity();
        from = blink.from();
        to = blink.to();
        seed = level.random.nextInt();
        Entity entity = level.getEntity(entityId);
        // 预览指令会拿玩家当演员而不真的传送他，所以还要看人是不是在落点。
        own = entity == Minecraft.getInstance().player && entity != null && entity.distanceToSqr(to) < 9;
        unseen = !own && entity != null && entity.isInvisibleTo(Minecraft.getInstance().player);
        // 别人的位置要好几 tick 才滑到落点，影子会在地上拖过去；直接放过去。
        if (!own && entity != null && entity != Minecraft.getInstance().player && entity.distanceToSqr(from) < 16) {
            entity.moveTo(to.x, to.y, to.z, entity.getYRot(), entity.getXRot());
            entity.lerpTo(to.x, to.y, to.z, entity.getYRot(), entity.getXRot(), 1);
        }
        if (unseen) return;
        ScreenImpact.shake(own ? .3F : .2F, to, 10);
        if (own) {
            ScreenImpact.kick(.1F);
            if (firstPerson()) ScreenImpact.cut();
        }
    }

    private boolean firstPerson() { return own && Minecraft.getInstance().options.getCameraType().isFirstPerson(); }

    @SubscribeEvent
    public static void hide(RenderLivingEvent.Pre<?, ?> event) {
        if (!recording && WorldEffectRenderer.blinking(event.getEntity().getId(), event.getPartialTick())) event.setCanceled(true);
    }

    /** 这个实体正在落点拼合。 */
    boolean joining(int id, float partial) {
        return id == entityId && clock(partial) < JOINED && (own || id != Minecraft.getInstance().player.getId());
    }

    @Override
    void draw(EffectCanvas canvas, float partial) {
        if (unseen) return;
        var shapes = new Shapes(canvas);
        float now = clock(partial);
        Entity entity = Minecraft.getInstance().level.getEntity(entityId);
        if (body == null) body = BodySlices.capture(entity, partial);
        boolean inside = firstPerson();
        Vec3 sideways = new Vec3(canvas.right.x, 0, canvas.right.z).normalize();
        if (now < CUT) slabs(canvas, shapes, from, sideways, now / CUT);
        // 落点跟着人走：拼合的时候他可能已经在跑了。
        Vec3 feet = entity != null && entity.getPosition(partial).distanceToSqr(to) < 4 ? entity.getPosition(partial) : to;
        if (now < JOINED && !inside) slabs(canvas, shapes, feet, sideways.reverse(), 1 - (now - JOIN_FROM) / (JOINED - JOIN_FROM));
        streak(shapes, now);
        leftover(shapes, now);
        if (now >= JOINED - 1) arrival(shapes, feet, now - JOINED + 1, inside);
    }

    /** {@code apart} 从 0（完整）到 1（一条线）。 */
    private void slabs(EffectCanvas canvas, Shapes shapes, Vec3 feet, Vec3 sideways, float apart) {
        float open = Math.min(apart, 1);
        var placements = new BodySlices.Placement[BodySlices.COUNT];
        for (int i = 0; i < placements.length; i++) {
            float mine = Shapes.clamp(open * 1.35F - i * .04F), narrow = Shapes.ease(mine * 1.2F - .2F);
            double slide = (i % 2 == 0 ? 1 : -1) * (.12 + .4 * Shapes.random(seed, i)) * Math.sin(Math.min(1, mine * 1.2) * Math.PI * .6);
            placements[i] = new BodySlices.Placement(feet, sideways.scale(slide), 1 - .94F * narrow, .55F * narrow);
        }
        // 开头还认得出是谁，随后只剩色块。
        if (open < .3F) body.skin(canvas, placements, OverlayTexture.pack(Math.min(open * 3.5F, 1), false));
        for (int i = 0; i < placements.length; i++) {
            if (open >= .3F) body.flat(shapes, i, placements[i], Shapes.solid(i % 3 == 0 ? PALE : VIOLET), 0);
            body.cuts(shapes, i, placements[i], Shapes.solid(open >= .3F ? DEEP : PALE), 1);
        }
    }

    /** 起点到落点的一道线，头快尾慢，沿途是一格一道的刻度。 */
    private void streak(Shapes shapes, float now) {
        double waist = body.height * .5;
        Vec3 a = from.add(0, waist, 0), b = to.add(0, waist, 0);
        float head = Shapes.ease((now - .5F) / 3), tail = Shapes.ease((now - 3) / 4);
        if (head <= 0 || tail >= 1) return;
        Vec3 start = a.lerp(b, tail), end = a.lerp(b, head), middle = start.lerp(end, .5);
        double thick = .075 * (1 - tail);
        shapes.line(start, middle, 0, thick, Shapes.solid(PALE), 3);
        shapes.line(middle, end, thick, head < 1 ? thick * .5 : 0, Shapes.solid(PALE), 3);
        double length = a.distanceTo(b);
        double every = Math.max(1, length / 40);
        for (double along = every; along < length; along += every) {
            float part = (float) (along / length);
            if (part > head || part < tail) continue;
            Vec3 at = a.lerp(b, part);
            boolean major = Math.round(along / every) % 5 == 0;
            shapes.line(at.subtract(0, major ? .2 : .1, 0), at.add(0, major ? .2 : .1, 0), .012, .012, Shapes.solid(VIOLET), 2);
        }
    }

    /** 起点留下的空框和碎片。 */
    private void leftover(Shapes shapes, float now) {
        float left = 1 - Shapes.clamp((now - 3) / (LIFE - 5));
        if (now < 2 || left <= 0) return;
        double half = body.height * .23;
        shapes.brackets(from, half, body.height, .16 * left, .012 * left, Shapes.solid(VIOLET), 1);
        int count = Math.round(20 * ACConfig.Client.effectDensity());
        for (int i = 0; i < count; i++) {
            Vec3 at = from.add((Shapes.random(seed, i * 5) - .5) * half * 3,
                    Shapes.random(seed, i * 5 + 1) * body.height - now * .02 * Shapes.random(seed, i * 5 + 2),
                    (Shapes.random(seed, i * 5 + 3) - .5) * half * 3);
            double size = (.03 + .07 * Shapes.random(seed, i * 5 + 4)) * left;
            // 横着的薄片，和切开身体的方向一致。
            shapes.line(shapes.onScreen(at, -size, 0), shapes.onScreen(at, size, 0), size * .22, size * .1,
                    Shapes.solid(i % 3 == 0 ? DEEP : VIOLET), 1);
        }
    }

    /** 落点拼好的一刻：横向尖刺、地面横线、往外弹开的框。 */
    private void arrival(Shapes shapes, Vec3 feet, float now, boolean inside) {
        float spread = Shapes.ease(now / 7), left = 1 - Shapes.clamp(now / 14);
        if (left <= 0) return;
        double half = body.height * .23;
        for (int i = 0; i < 2; i++) {
            Vec3 way = i == 0 ? new Vec3(1.7 * spread, 0, 0) : new Vec3(0, 0, 1.7 * spread);
            Vec3 floor = to.add(0, .02, 0);
            shapes.line(floor, floor.add(way), .035 * left, 0, Shapes.solid(VIOLET), 1);
            shapes.line(floor, floor.subtract(way), .035 * left, 0, Shapes.solid(VIOLET), 1);
        }
        // 自己站在里面，框和尖刺会挡在眼前。
        if (inside) return;
        shapes.brackets(to, half * (1 + .7 * spread), body.height, .2, .016 * left, Shapes.solid(PALE), 1);
        for (int i = 0; i < 6; i++) {
            Vec3 root = feet.add(0, body.height * (.12 + .15 * i), 0);
            double way = i % 2 == 0 ? 1 : -1, reach = .35 + (.7 + .5 * Shapes.random(seed, i + 60)) * spread;
            shapes.line(shapes.onScreen(root, way * .32, 0), shapes.onScreen(root, way * reach, 0), .05 * left, 0, Shapes.solid(PALE), 3);
        }
    }
}
