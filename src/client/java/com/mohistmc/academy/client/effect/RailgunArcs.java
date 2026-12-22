package com.mohistmc.academy.client.effect;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** 磁轨炮光束周围一起炸开、一秒多后散尽的小电弧。 */
final class RailgunArcs {
    private static final int RGB = 0xF2EFDD;
    private static final double HALF_WIDTH = .02;

    /** 坐标相对光束起点。 */
    private record Segment(Vec3 from, Vec3 to, int life) {}

    private final List<Segment> segments = new ArrayList<>();

    RailgunArcs(Vec3 direction, double length) {
        var random = ThreadLocalRandom.current();
        Vec3 right = direction.cross(new Vec3(0, 1, 0)).normalize();
        if (right.lengthSqr() < .5) right = new Vec3(1, 0, 0);
        Vec3 up = right.cross(direction).normalize();
        for (double along = 1; along <= length; along += 1 + random.nextDouble() * 2) {
            double angle = random.nextDouble() * Mth.TWO_PI, radius = .1 + random.nextDouble() * .15;
            Vec3 from = direction.scale(along).add(right.scale(radius * Math.cos(angle))).add(up.scale(radius * Math.sin(angle)));
            int bends = 2 + random.nextInt(2);
            for (int i = 1; i <= bends; i++) {
                double shrink = 1 - .9 * i / bends;
                Vec3 to = from.add((.3 + random.nextDouble() * .5) * shrink, (random.nextDouble() - .5) * .8 * shrink,
                        (random.nextDouble() - .5) * .8 * shrink);
                segments.add(new Segment(from, to, 15 + random.nextInt(15)));
                from = to;
            }
        }
    }

    void draw(EffectCanvas canvas, BeamLook look, Vec3 start, Vec3 direction, float now, float beamAlpha) {
        if (now >= 30) return;
        var out = canvas.layer(look.texture());
        Vec3 side = canvas.sideOf(start, direction).scale(HALF_WIDTH);
        for (Segment segment : segments) {
            float alpha = beamAlpha * Mth.clamp((1 - now / segment.life) / .8F, 0, 1);
            if (alpha > .01F) canvas.segment(out, start, segment.from, segment.to, side, EffectCanvas.argb(alpha, RGB));
        }
    }
}
