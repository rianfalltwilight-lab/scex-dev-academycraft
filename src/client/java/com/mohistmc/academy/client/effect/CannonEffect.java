package com.mohistmc.academy.client.effect;

import com.mohistmc.academy.config.ACConfig;
import com.mohistmc.academy.world.effect.SkillEffect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * 粒机波形炮：定格一下，硬边光束轰出去，再碎成块，方块上留下熔痕。
 *
 * <p>光束从施法者眼前射出，自己第一人称看只会是贴着视线的一条边，所以第一人称把近处那一截压到脚边，
 * 让它从画面下方冲向准星，准星上方留空；别人看到的位置和粗细同判定一致。
 */
final class CannonEffect extends WorldEffect.Fixed {
    static final int DARK = 0x0F8A3C, MID = 0x3DF070, PALE = 0xF0FFEE;

    private static final float FREEZE = 1.7F, COLLAPSE = 2, SHATTER = 24;
    private static final int LIFE = 40;
    private static final int NODES = 34;
    /** 第一人称的光束从脚边升到视线上要这么多格；再往后和视线重合，只会看到一条边，不画。 */
    private static final double RISE = 14;

    private final Entity caster;
    private final Vec3 from, direction;
    private final double length, radius;
    /** 光束撞上的第一面墙；一路打空就是 null。 */
    private final Vec3 wall;
    private final float sustain;
    private final boolean freezes;
    private final int seed;
    /** 这一帧光束中线上的各点、展开方向和半径；第一人称近处密、远处疏。 */
    private final Vec3[] spine = new Vec3[NODES + 1], side = new Vec3[NODES + 1];
    private final double[] half = new double[NODES + 1];
    private double reach, crowding;
    private ScorchMarks marks;

    CannonEffect(SkillEffect.Cannon cannon, ClientLevel level) {
        super(LIFE, new AABB(cannon.from(), cannon.to()).inflate(cannon.radius() * 2 + 3));
        caster = level.getEntity(cannon.caster());
        from = cannon.from();
        Vec3 path = cannon.to().subtract(from);
        length = Math.max(path.length(), .01);
        direction = path.scale(1 / length);
        radius = cannon.radius();
        sustain = 6 + 4 * cannon.power();
        seed = level.random.nextInt();
        var hit = level.clip(new ClipContext(from, cannon.to(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                CollisionContext.empty()));
        wall = hit.getType() == HitResult.Type.MISS ? null : hit.getLocation();

        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vec3 nearest = from.add(direction.scale(Math.clamp(eye.subtract(from).dot(direction), 0, length)));
        boolean mine = caster != null && caster == Minecraft.getInstance().player;
        boolean main = cannon.caster() != SkillEffect.NOBODY;
        ScreenImpact.shake(main ? .7F + .3F * cannon.power() : .4F, nearest, 40);
        if (mine) ScreenImpact.kick(.12F);
        freezes = main && (mine || nearest.distanceTo(eye) < 8) && ScreenImpact.claimFrame();
    }

    @Override
    boolean tick(ClientLevel level) {
        super.tick(level);
        // 等服务端把打碎的方块发过来，熔痕才会落在剩下的方块上。
        if (age == 3) marks = new ScorchMarks(level, from, direction, length, radius, seed, ACConfig.Client.effectDensity());
        if (marks != null) marks.tick(level);
        return age < life || marks != null && !marks.cold();
    }

    @Override
    void draw(EffectCanvas canvas, float partial) {
        var shapes = new Shapes(canvas);
        float now = clock(partial), blast = now - FREEZE, broken = blast - sustain;
        if (marks != null) marks.draw(shapes, Math.max(0, now - 3));
        if (broken >= SHATTER) return;
        var mc = Minecraft.getInstance();
        boolean own = caster != null && caster == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
        lay(canvas, own);
        if (blast < 0) {
            int ink = Shapes.solid(freezes ? ScreenImpact.ink() : PALE);
            if (freezes) ScreenImpact.freeze(own ? null : from.add(direction.scale(length / 2)));
            layer(shapes, 1.1, 0, 0, ink);
            flares(shapes, own, 1, 0, ink, ink);
            return;
        }
        double swell = blast < sustain ? 1 + .55 * Math.pow(1 - Shapes.clamp(blast / 2.4F), 2) : 1 - broken / COLLAPSE;
        if (swell > 0) {
            // 轮廓每秒换 24 次，是动画的抖线，不是平滑的流动。
            int beat = (int) (blast * 1.2F);
            layer(shapes, swell, beat, 0, Shapes.solid(DARK));
            layer(shapes, swell * .7, beat, 1, Shapes.solid(MID));
            layer(shapes, swell * .36, beat, 2, Shapes.solid(PALE));
            flares(shapes, own, swell, beat, Shapes.solid(MID), Shapes.solid(PALE));
            rush(shapes, blast, swell);
            rings(shapes, own, blast, swell);
        }
        if (blast < 12) strike(shapes, own, blast, Math.max(0, swell));
        if (broken > 0) shatter(shapes, broken);
    }

    /** 算出这一帧光束的中线、展开方向和半径。 */
    private void lay(EffectCanvas canvas, boolean own) {
        Vec3 level = direction.cross(new Vec3(0, 1, 0));
        Vec3 right = level.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : level.normalize(), down = direction.cross(right);
        // 自己走动以后就能从侧面看到后半截，这时再补上。
        reach = own ? Math.min(length, RISE + 30 * Math.max(0, canvas.camera.distanceTo(from) - .3)) : length;
        crowding = own ? 1.9 : 1;
        for (int i = 0; i <= NODES; i++) {
            double along = reach * Math.pow((double) i / NODES, crowding), sink = own ? Math.max(0, 1 - along / RISE) : 0;
            // 别人看：头几格从手边张开到判定的粗细。自己看：近处收窄，不糊满屏幕。
            Vec3 at = from.add(direction.scale(Math.max(along, own ? .4 : 1)));
            if (sink > 0) at = at.add(down.scale(1.2 * sink)).add(right.scale(.25 * sink));
            double open = own ? Math.min(radius, 1 + .03 * along) : radius * (.3 + .7 * Shapes.ease((float) along / 5));
            if (wall == null) open *= Math.sqrt(Math.min(1, (length - along) / (length * .15)));
            spine[i] = at;
            half[i] = open;
            Vec3 across = direction.cross(at.subtract(canvas.camera));
            if (across.dot(right) < 0) across = across.reverse();
            // 视线和光束几乎重合时方向会乱跳，掺一点固定方向稳住。
            side[i] = across.add(right.scale(.05)).normalize();
        }
    }

    /** 离炮口 {@code along} 格的地方落在第几个点上，带小数。 */
    private double node(double along) { return NODES * Math.pow(Math.clamp(along / reach, 0, .9999), 1 / crowding); }

    private Vec3 middle(double node) { return spine[(int) node].lerp(spine[(int) node + 1], node - (int) node); }

    private void layer(Shapes shapes, double scale, int beat, int lift, int argb) {
        Vec3 leftLast = null, rightLast = null;
        for (int i = 0; i < spine.length; i++) {
            double rough = half[i] * scale;
            Vec3 left = spine[i].add(side[i].scale(rough * (.76 + .48 * Shapes.random(seed + beat * 7 + lift, i * 2))));
            Vec3 right = spine[i].subtract(side[i].scale(rough * (.76 + .48 * Shapes.random(seed + beat * 7 + lift, i * 2 + 1))));
            if (i > 0) shapes.quad(leftLast, rightLast, right, left, argb, lift);
            leftLast = left;
            rightLast = right;
        }
    }

    /** 光束边上往前甩的尖刺。 */
    private void flares(Shapes shapes, boolean own, double swell, int beat, int outer, int inner) {
        for (int i = own ? NODES / 3 : 1; i < NODES; i++) {
            float dice = Shapes.random(seed + beat, i + 300);
            if (dice < .6F) continue;
            double way = Shapes.random(seed + beat, i + 400) < .5 ? -1 : 1, open = half[i] * swell;
            Vec3 root = spine[i].add(side[i].scale(way * open * .7));
            Vec3 tip = root.add(side[i].scale(way * open * (.3 + .7 * dice))).add(direction.scale(open * (1 + 1.5 * dice)));
            shapes.triangle(root.subtract(direction.scale(open * .45)), root.add(direction.scale(open * .45)), tip,
                    dice > .8F ? inner : outer, dice > .8F ? 3 : 0);
        }
    }

    /** 光束表面往前窜的细长亮条，看得出它在往前冲。 */
    private void rush(Shapes shapes, float blast, double swell) {
        for (int i = 0; i < 18; i++) {
            double tail = (Shapes.random(seed, i + 500) + blast * (.1 + .06 * Shapes.random(seed, i + 520))) % 1 * reach;
            double head = tail + reach * (.05 + .1 * Shapes.random(seed, i + 540)), across = Shapes.random(seed, i + 560) * 1.6 - .8;
            if (head >= reach) continue;
            double a = node(tail), b = node(head);
            int first = (int) a, last = (int) b;
            Vec3 start = middle(a).add(side[first].scale(across * half[first] * swell));
            Vec3 end = middle(b).add(side[last].scale(across * half[last] * swell));
            // 亮芯上用绿条，绿边上用亮条。
            shapes.line(start, end, 0, .045 * half[last] * swell, Shapes.solid(Math.abs(across) < .32 ? MID : PALE), 3);
        }
    }

    /** 沿光束往前冲的细环。 */
    private void rings(Shapes shapes, boolean own, float blast, double swell) {
        Vec3 right = side[NODES], up = right.cross(direction).normalize(), across = direction.cross(up);
        for (int i = 0; i < 3; i++) {
            double part = (i / 3.0 + blast * .08) % 1, along = part * Math.min(reach, 36);
            if (along < 2.5) continue;
            double node = node(along);
            shapes.arc(middle(node), across, up, half[(int) node] * (own ? 1.2 : 1.35) * swell,
                    .045 * radius * swell * (1 - part), 0, Shapes.TAU, Shapes.solid(PALE), 4);
        }
    }

    /** 炮口和落点的爆发。 */
    private void strike(Shapes shapes, boolean own, float blast, double swell) {
        int beat = (int) (blast * 1.2F);
        if (!own) {
            Vec3 muzzle = from.add(direction.scale(1.2));
            shapes.star(muzzle, radius * .8 * swell, 12, seed + beat, Shapes.solid(MID), 5);
            shapes.star(muzzle, radius * .5 * swell, 9, seed + beat + 50, Shapes.solid(PALE), 6);
        }
        Vec3 end = wall == null ? from.add(direction.scale(length)) : wall.subtract(direction.scale(.8));
        // 远处的落点也要看得清，自己看时按距离放大。
        double size = Math.max(radius * 1.3, own ? Math.min(from.distanceTo(end) * .2, radius * 2.5) : 0);
        shapes.star(end, size * 1.25 * swell, 14, seed + beat + 9, Shapes.solid(PALE), 5);
        shapes.star(end, size * swell, 10, seed + beat + 70, Shapes.solid(MID), 6);
        float spread = Shapes.ease(blast / 11);
        shapes.ring(end, size * 2.6 * spread, size * .3 * (1 - blast / 12), Shapes.solid(PALE), 4);
    }

    /** 光束断掉以后碎成的菱形块，往上飘着缩小。 */
    private void shatter(Shapes shapes, float broken) {
        int count = Math.round(80 * ACConfig.Client.effectDensity());
        for (int i = 0; i < count; i++) {
            float life = 9 + 15 * Shapes.random(seed, i * 8), left = 1 - broken / life;
            if (left <= 0) continue;
            double along = node(Math.min(reach, 40) * (.03 + .97 * Math.pow(Shapes.random(seed, i * 8 + 1), 1.3)));
            int node = (int) along;
            double open = half[node], tilt = Shapes.random(seed, i * 8 + 2);
            Vec3 at = middle(along)
                    .add(side[node].scale((Shapes.random(seed, i * 8 + 3) * 2 - 1) * open * (1 + broken * .03)))
                    .add(direction.scale(broken * .08 * Shapes.random(seed, i * 8 + 4)))
                    .add(0, (Shapes.random(seed, i * 8 + 5) - .5) * open + broken * (.02 + .07 * Shapes.random(seed, i * 8 + 6)), 0);
            double size = radius * (.05 + .13 * Shapes.random(seed, i * 8 + 7)) * left;
            shapes.shard(at, size, (float) tilt, Shapes.solid(broken < 2 ? PALE : i % 3 == 0 ? DARK : MID), i % 4);
        }
    }
}
