package com.mohistmc.academy.client.effect;

import static com.mohistmc.academy.entity.LegacyFieldEffectEntity.JET;
import static com.mohistmc.academy.entity.LegacyFieldEffectEntity.PSYCHO;
import static com.mohistmc.academy.entity.LegacyFieldEffectEntity.SHOCKWAVE;
import static com.mohistmc.academy.entity.LegacyFieldEffectEntity.TETHER;
import static com.mohistmc.academy.entity.LegacyFieldEffectEntity.WAVE;
import static com.mohistmc.academy.entity.LegacyFieldEffectEntity.WIND;

import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 一个场效果的全部线段，坐标相对于效果原点。形状在淡出期间不会变化，所以只在效果到达时
 * 计算一次；绘制时只需把每条线段展开成朝向相机的光带。
 */
final class FieldEffectShape {
    /** 每条线段的起点和终点：x, y, z, x, y, z。 */
    private final float[] segments;
    private final float width, radius;

    private FieldEffectShape(float[] segments, float width) {
        this.segments = segments;
        this.width = width;
        float farthest = 0;
        for (int i = 0; i < segments.length; i += 3)
            farthest = Math.max(farthest, segments[i] * segments[i] + segments[i + 1] * segments[i + 1]
                    + segments[i + 2] * segments[i + 2]);
        radius = (float) Math.sqrt(farthest);
    }

    /** 未知种类没有线段。 */
    static FieldEffectShape of(int kind, float size, Vec3 direction, int seed) {
        Path path = new Path();
        switch (kind) {
            case SHOCKWAVE -> rings(path, size, 3, false);
            case WAVE -> wave(path, size, direction);
            case WIND -> rings(path, size, 4, true);
            case PSYCHO -> {
                rings(path, size, 3, false);
                uprightCircles(path, size);
            }
            case TETHER -> tether(path, size, direction, seed);
            case JET -> jet(path, size, direction);
            default -> { }
        }
        return new FieldEffectShape(path.segments.toFloatArray(), switch (kind) {
            // glow_line 贴图中间的亮芯不到光带宽度的五分之一。
            case SHOCKWAVE -> .34F;
            case TETHER -> .18F;
            default -> .24F;
        });
    }

    float width() { return width; }

    /** 原点到最远点的距离。 */
    float radius() { return radius; }

    /** {@code x, y, z} 是效果原点相对相机的位置。 */
    void draw(VertexConsumer out, Matrix4f matrix, double x, double y, double z, int argb) {
        for (int i = 0; i < segments.length; i += 6) {
            double ax = x + segments[i], ay = y + segments[i + 1], az = z + segments[i + 2];
            double bx = x + segments[i + 3], by = y + segments[i + 4], bz = z + segments[i + 5];
            // 同时垂直于线段和看向线段中点的视线。
            double dx = bx - ax, dy = by - ay, dz = bz - az;
            double mx = ax + bx, my = ay + by, mz = az + bz;
            double sx = dy * mz - dz * my, sy = dz * mx - dx * mz, sz = dx * my - dy * mx;
            double length = Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (length < 2.0e-5) continue;
            double scale = width / 2 / length;
            sx *= scale;
            sy *= scale;
            sz *= scale;
            vertex(out, matrix, ax + sx, ay + sy, az + sz, 0, 0, argb);
            vertex(out, matrix, ax - sx, ay - sy, az - sz, 0, 1, argb);
            vertex(out, matrix, bx - sx, by - sy, bz - sz, 1, 1, argb);
            vertex(out, matrix, bx + sx, by + sy, bz + sz, 1, 0, argb);
        }
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, double x, double y, double z,
                               float u, float v, int argb) {
        out.addVertex(matrix, (float) x, (float) y, (float) z).setColor(argb).setUv(u, v)
                .setLight(LightTexture.FULL_BRIGHT);
    }

    /** 把相连的点收集成独立的线段。 */
    private static final class Path {
        final FloatArrayList segments = new FloatArrayList();
        private Vec3 last;

        void moveTo(Vec3 point) { last = point; }

        void lineTo(Vec3 point) {
            if (last != null) {
                add(last);
                add(point);
            }
            last = point;
        }

        private void add(Vec3 point) {
            segments.add((float) point.x);
            segments.add((float) point.y);
            segments.add((float) point.z);
        }
    }

    private static final int CIRCLE = 32;

    /** 逐圈变大的水平圆环；{@code spiral} 时每圈是一段上升的螺旋。 */
    private static void rings(Path path, float size, int count, boolean spiral) {
        for (int ring = 0; ring < count; ring++) {
            double radius = size * (.45 + .18 * ring);
            path.moveTo(null);
            for (int i = 0; i <= CIRCLE; i++) {
                double angle = i * Math.PI * 2 / CIRCLE;
                path.lineTo(new Vec3(Math.cos(angle) * radius,
                        spiral ? ((double) i / CIRCLE - .5) * size * .45 : ring * .035, Math.sin(angle) * radius));
            }
        }
    }

    private static void uprightCircles(Path path, float size) {
        for (int axis = 0; axis < 2; axis++) {
            path.moveTo(null);
            for (int i = 0; i <= CIRCLE; i++) {
                double angle = i * Math.PI * 2 / CIRCLE, across = Math.cos(angle) * size, up = Math.sin(angle) * size;
                path.lineTo(axis == 0 ? new Vec3(across, up, 0) : new Vec3(0, up, across));
            }
        }
    }

    /** 沿 {@code direction} 水平方向推进、逐条变宽的三道弧形波。 */
    private static void wave(Path path, float size, Vec3 direction) {
        Vec3 flat = new Vec3(direction.x, 0, direction.z);
        flat = flat.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : flat.normalize();
        Vec3 side = new Vec3(-flat.z, 0, flat.x);
        for (int band = 1; band <= 3; band++) {
            path.moveTo(null);
            for (int i = -8; i <= 8; i++)
                path.lineTo(flat.scale(band * size / 3.0 * (1 - Math.abs(i) / 32.0)).add(side.scale(i / 8.0 * band * .85)));
        }
    }

    /** 沿 {@code direction} 延伸 {@code size} 格的两股抖动光束。 */
    private static void tether(Path path, float size, Vec3 direction, int seed) {
        Vec3 forward = direction.normalize(), side = sideOf(forward), up = side.cross(forward).normalize();
        for (int strand = 0; strand < 2; strand++) {
            path.moveTo(Vec3.ZERO);
            for (int i = 1; i <= 18; i++) {
                double t = i / 18.0;
                double jitter = Math.sin((seed + strand * 31 + i * 17) * 12.9898) * .035 * (1 - Math.abs(t - .5));
                path.lineTo(forward.scale(size * t).add(side.scale(jitter))
                        .add(up.scale(Math.sin(t * Math.PI * 8 + strand) * .025)));
            }
        }
    }

    /** 从小圆环汇聚到后方 {@code size} 格处一点的六条射线。 */
    private static void jet(Path path, float size, Vec3 direction) {
        Vec3 forward = direction.normalize(), side = sideOf(forward), up = side.cross(forward).normalize();
        Vec3 previous = null;
        for (int rail = 0; rail < 6; rail++) {
            double angle = rail * Math.PI / 3;
            Vec3 rim = side.scale(Math.cos(angle) * .25).add(up.scale(Math.sin(angle) * .25));
            path.moveTo(rim);
            path.lineTo(forward.scale(-size));
            path.moveTo(previous);
            path.lineTo(rim);
            previous = rim;
        }
    }

    private static Vec3 sideOf(Vec3 forward) {
        return forward.cross(Math.abs(forward.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
    }
}
