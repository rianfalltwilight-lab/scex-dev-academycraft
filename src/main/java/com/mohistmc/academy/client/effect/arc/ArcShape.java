package com.mohistmc.academy.client.effect.arc;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.world.phys.Vec3;

/**
 * Jagged branching ribbon along +X, ported from AcademyCraft 1.0.7 {@code ArcFactory} (GPLv3):
 * midpoint displacement over several passes with random side branches, then one textured quad per
 * segment.  Pure geometry, generated once per template.
 */
public final class ArcShape {
    /** Generation settings; the defaults are the factory's. */
    public record Settings(double width, double maxOffset, int passes, double branchFactor,
                           double lengthShrink, double alphaShrink, double widthShrink) {
        public static Settings of(double width, double maxOffset, int passes, double branchFactor) {
            return new Settings(width, maxOffset, passes, branchFactor, 0.7, 0.9, 0.7);
        }
        public Settings withWidthShrink(double shrink) {
            return new Settings(width, maxOffset, passes, branchFactor, lengthShrink, alphaShrink, shrink);
        }
    }

    /** Corners in texture order (0,0) (0,1) (1,1) (1,0). */
    public record Quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, float alpha, double startX) {}

    private static final Vec3 NORMAL = new Vec3(0, 0, 1);

    private record Point(Vec3 at, double width) {}
    private static final class Segment {
        Point start, end;
        final double alpha;
        Segment(Point start, Point end, double alpha) { this.start = start; this.end = end; this.alpha = alpha; }
    }

    private final List<Quad> quads;
    private final double length;

    private ArcShape(List<Quad> quads, double length) {
        this.quads = quads;
        this.length = length;
    }

    public List<Quad> quads() { return quads; }
    public double length() { return length; }

    public static ArcShape generate(Settings settings, double length, Random random) {
        List<List<Segment>> all = new ArrayList<>(), buffers = new ArrayList<>();
        all.add(new ArrayList<>(List.of(new Segment(new Point(Vec3.ZERO, settings.width()),
                new Point(new Vec3(length, 0, 0), settings.width()), 1))));
        buffers.add(new ArrayList<>());
        boolean flip = false;
        double offset = settings.maxOffset();
        for (int pass = 0; pass < settings.passes(); pass++) {
            // The original alternates the two list sets and appends branches while iterating; which
            // branches survive depends on that, so the order is kept.
            for (int i = 0; i < all.size(); i++) {
                if (flip) subdivide(settings, buffers.get(i), all.get(i), offset, all, buffers, random);
                else subdivide(settings, all.get(i), buffers.get(i), offset, all, buffers, random);
            }
            flip = !flip;
            offset /= 2;
        }
        List<Quad> quads = new ArrayList<>();
        for (List<Segment> strand : flip ? buffers : all) ribbon(strand, quads, random);
        return new ArcShape(List.copyOf(quads), length);
    }

    private static void subdivide(Settings settings, List<Segment> from, List<Segment> into, double offset,
                                  List<List<Segment>> all, List<List<Segment>> buffers, Random random) {
        into.clear();
        for (Segment segment : from) {
            Point middle = new Point(segment.start.at().lerp(segment.end.at(), 0.5),
                    (segment.start.width() + segment.end.width()) / 2);
            double theta = random.nextDouble() * Math.PI * 2;
            double off = random.nextDouble() * offset;
            middle = new Point(middle.at().add(0, off * Math.sin(theta), off * Math.cos(theta)), middle.width());
            Segment second = new Segment(middle, segment.end, segment.alpha);
            segment.end = middle;
            into.add(segment);
            into.add(second);
            if (random.nextDouble() < settings.branchFactor()) {
                Vec3 direction = jitter(middle.at().subtract(segment.start.at()).scale(settings.lengthShrink()),
                        10, random);
                double width = middle.width() * settings.widthShrink();
                buffers.add(new ArrayList<>(List.of(new Segment(new Point(middle.at(), width),
                        new Point(middle.at().add(direction), width), segment.alpha * settings.alphaShrink()))));
                all.add(new ArrayList<>());
            }
        }
    }

    /** The original passes {@code range} degrees converted to radians as the bound of each rotation. */
    private static Vec3 jitter(Vec3 v, double range, Random random) {
        float bound = (float) Math.toRadians((random.nextDouble() * 2 - 1) * range);
        float limit = Math.abs(bound);
        return v.xRot((random.nextFloat() * 2 - 1) * limit)
                .yRot((random.nextFloat() * 2 - 1) * limit)
                .zRot((random.nextFloat() * 2 - 1) * limit);
    }

    private static void ribbon(List<Segment> strand, List<Quad> out, Random random) {
        Vec3 last = null;
        for (Segment s : strand) {
            Vec3 side = jitter(s.end.at().subtract(s.start.at()).cross(NORMAL), 15, random).normalize();
            if (last == null) last = side;
            out.add(new Quad(s.start.at().add(last.scale(s.start.width())),
                    s.start.at().subtract(last.scale(s.start.width())),
                    s.end.at().subtract(side.scale(s.end.width())),
                    s.end.at().add(side.scale(s.end.width())),
                    (float) s.alpha, s.start.at().x));
            last = side;
        }
    }
}
