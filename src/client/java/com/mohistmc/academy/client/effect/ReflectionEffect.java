package com.mohistmc.academy.client.effect;

import com.mohistmc.academy.world.effect.SkillEffect;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 矢量反射：来袭物撞在一面看不见的六边形平面上，停一下，白色箭头沿反射方向射回去。平面的朝向就是镜面该有的朝向。 */
final class ReflectionEffect extends WorldEffect.Fixed {
    private static final int WHITE = 0xF4F8FF, ICE = 0xA9C4E8, RED = 0xFF4A5C, SHADOW = 0x0D1220;
    private static final float FREEZE = 1.4F;
    private static final int LIFE = 18;
    /** 箭头飞到终点要多少 tick。 */
    private static final float FLIGHT = 5;

    private final Vec3 at, incoming, outgoing, target;
    /** 反射平面里的两个方向。 */
    private final Vec3 across, along;
    private final boolean strikes;
    private final int seed;

    ReflectionEffect(SkillEffect.Reflection reflection, ClientLevel level) {
        super(LIFE, new AABB(reflection.at(), reflection.at().add(reflection.outgoing())).inflate(2));
        at = reflection.at();
        outgoing = unit(reflection.outgoing(), new Vec3(0, 0, 1));
        incoming = unit(reflection.incoming(), outgoing.reverse());
        target = at.add(reflection.outgoing());
        strikes = reflection.strikes();
        seed = level.random.nextInt();
        Vec3 normal = unit(outgoing.subtract(incoming), outgoing);
        across = unit(normal.cross(Math.abs(normal.y) < .95 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)), new Vec3(1, 0, 0));
        along = across.cross(normal);
        ScreenImpact.shake(.35F, at, 6);
    }

    private static Vec3 unit(Vec3 v, Vec3 fallback) { return v.lengthSqr() < 1e-8 ? fallback : v.normalize(); }

    @Override
    void draw(EffectCanvas canvas, float partial) {
        var shapes = new Shapes(canvas);
        float now = clock(partial), rebound = now - FREEZE;
        if (rebound < 0) {
            plate(shapes, .8, 1);
            shapes.arrow(at.subtract(incoming.scale(1.8)), at, .07, Shapes.solid(RED), 2);
            shapes.arrow(at.subtract(incoming.scale(1.4)), at, .045, Shapes.solid(SHADOW), 3);
            shapes.star(at, .75, 10, seed, Shapes.solid(WHITE), 4);
            shapes.star(at, .4, 8, seed + 1, Shapes.solid(RED), 5);
            return;
        }
        float fade = 1 - Shapes.clamp(rebound / (LIFE - FREEZE - 2)), burst = Shapes.ease(rebound / 4);
        // 平面就在自己眼前，要比别的先散掉。
        plate(shapes, .8 + .3 * burst, 1 - rebound / 8);
        if (rebound < 3) shapes.star(at, .75 * (1 - rebound / 3), 10, seed + 2 + (int) rebound, Shapes.solid(WHITE), 4);
        // 箭头：头先到，尾巴随后追上。
        float head = Shapes.ease(rebound / FLIGHT), tail = Shapes.ease((rebound - 2.5F) / FLIGHT);
        if (tail < 1) shapes.arrow(at.lerp(target, tail), at.lerp(target, head), .1 * (1 - .5 * tail), Shapes.solid(WHITE), 3);
        for (int i = 0; i < 4; i++) {
            Vec3 start = at.add(across.scale((i - 1.5) * .32)).add(along.scale((i % 2 - .5) * .4));
            float reach = Shapes.ease((rebound - i * .4F) / FLIGHT), gone = Shapes.ease((rebound - 3 - i * .4F) / FLIGHT);
            if (gone < 1) shapes.line(start.lerp(target, gone), start.lerp(target, reach), .012, .004, Shapes.solid(RED), 2);
        }
        protractor(shapes, fade);
        negated(shapes, fade);
        float landed = rebound - FLIGHT * .6F;
        if (strikes && landed > 0 && landed < 7) {
            shapes.star(target, .8 * (1 - landed / 7), 9, seed + 20 + (int) (landed * 1.2F), Shapes.solid(WHITE), 6);
            shapes.ring(target, .9 * Shapes.ease(landed / 5), .09 * (1 - landed / 7), Shapes.solid(RED), 5);
        }
    }

    /** 三圈六边形，每圈六块，明暗不一，像裂开的玻璃。 */
    private void plate(Shapes shapes, double scale, float strength) {
        if (strength <= 0) return;
        for (int ring = 0; ring < 3; ring++)
            for (int i = 0; i < 6; i++) {
                double from = i * Shapes.TAU / 6, to = from + Shapes.TAU / 6;
                double inner = (ring * .3 + .03) * scale, outer = (ring * .3 + .3) * scale;
                float light = strength * (Shapes.random(seed, ring * 6 + i + 40) > .35F ? 1 : .3F) * (.75F - .2F * ring);
                shapes.quad(Shapes.polar(at, across, along, from, inner), Shapes.polar(at, across, along, from, outer),
                        Shapes.polar(at, across, along, to, outer), Shapes.polar(at, across, along, to, inner),
                        EffectCanvas.argb(Math.min(light, .8F), ring == 0 ? WHITE : ICE), 0);
            }
        // 描出最里和最外两圈的轮廓。
        for (int i = 0; i < 12; i++) {
            double radius = (i < 6 ? .3 : .9) * scale, from = i * Shapes.TAU / 6, thin = (i < 6 ? .014 : .009) * strength;
            shapes.line(Shapes.polar(at, across, along, from, radius), Shapes.polar(at, across, along, from + Shapes.TAU / 6, radius),
                    thin, thin, Shapes.solid(WHITE), 1);
        }
    }

    /** 入射和反射之间的夹角，画在两条线张成的平面里。 */
    private void protractor(Shapes shapes, float strength) {
        Vec3 back = incoming.reverse(), upright = outgoing.subtract(back.scale(outgoing.dot(back)));
        double angle = Math.acos(Math.clamp(outgoing.dot(back), -1, 1));
        if (upright.lengthSqr() < .02 || strength <= .1F) return;
        upright = upright.normalize();
        int argb = Shapes.solid(ICE);
        double thin = .012 * strength;
        shapes.arc(at, back, upright, 1, thin * 1.6, 0, angle, argb, 2);
        int marks = Math.max(2, (int) (angle / .13));
        for (int i = 0; i <= marks; i++) {
            double turn = angle * i / marks;
            shapes.line(Shapes.polar(at, back, upright, turn, 1), Shapes.polar(at, back, upright, turn, i % 5 == 0 ? 1.14 : 1.07),
                    thin, thin, argb, 2);
        }
    }

    /** 平面右上方的小字“v → −v”。只有六笔，用线段画，和别的线条一个质感。 */
    private void negated(Shapes shapes, float strength) {
        if (strength <= .1F) return;
        Vec3 at = shapes.onScreen(this.at, .8, .55);
        double size = .062, thin = .01 * Math.min(1, strength * 2);
        double[][] strokes = {{-3.2, 1, -2.6, -1}, {-2.6, -1, -2, 1}, {-1.2, 0, .6, 0}, {.1, .6, .7, 0}, {.1, -.6, .7, 0},
                {1.4, 0, 2.2, 0}, {2.6, 1, 3.2, -1}, {3.2, -1, 3.8, 1}};
        for (double[] s : strokes)
            shapes.line(shapes.onScreen(at, s[0] * size, s[1] * size), shapes.onScreen(at, s[2] * size, s[3] * size),
                    thin, thin, Shapes.solid(WHITE), 7);
    }
}
