package com.mohistmc.academy.client.effect;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 纯色硬边图形，坐标都是世界坐标。
 *
 * <p>{@code lift} 是层次：把图形按比例朝相机收近一点，屏幕上的位置和大小完全不变，只是深度靠前，
 * 同一个位置叠好几层也不会互相穿插。数字大的在上面。
 */
final class Shapes {
    private static final double LIFT = .0015;
    static final double TAU = Math.PI * 2;

    private final EffectCanvas canvas;
    private final Vec3 camera, right, up;
    private final Vector3f point = new Vector3f();

    Shapes(EffectCanvas canvas) {
        this.canvas = canvas;
        camera = canvas.camera;
        right = canvas.right;
        up = canvas.up;
    }

    /** 由种子决定的 0 到 1 之间的数；同样的参数每一帧都得到同样的结果，碎片就不用记住自己的状态。 */
    static float random(int seed, int index) {
        int h = seed * 0x9E3779B9 + index * 0x85EBCA6B;
        h = (h ^ h >>> 15) * 0xC2B2AE35;
        h = (h ^ h >>> 13) * 0x27D4EB2F;
        return ((h ^ h >>> 16) >>> 8) / (float) (1 << 24);
    }

    static float clamp(float t) { return Mth.clamp(t, 0, 1); }

    /** 先快后慢。 */
    static float ease(float t) {
        float left = 1 - clamp(t);
        return 1 - left * left * left;
    }

    static int solid(int rgb) { return 0xFF000000 | rgb; }

    void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int argb, int lift) {
        VertexConsumer out = canvas.flat(argb);
        double near = 1 - LIFT * lift;
        put(out, a.x, a.y, a.z, near, argb);
        put(out, b.x, b.y, b.z, near, argb);
        put(out, c.x, c.y, c.z, near, argb);
        put(out, d.x, d.y, d.z, near, argb);
    }

    void triangle(Vec3 a, Vec3 b, Vec3 c, int argb, int lift) { quad(a, b, c, c, argb, lift); }

    private void put(VertexConsumer out, double x, double y, double z, double near, int argb) {
        canvas.view.transformPosition((float) ((x - camera.x) * near), (float) ((y - camera.y) * near),
                (float) ((z - camera.z) * near), point);
        out.addVertex(point.x, point.y, point.z).setColor(argb);
    }

    /** 屏幕平面里从 {@code centre} 出发的一点。 */
    Vec3 onScreen(Vec3 centre, double x, double y) {
        return new Vec3(centre.x + right.x * x + up.x * y, centre.y + right.y * x + up.y * y, centre.z + right.z * x + up.z * y);
    }

    /** 正对屏幕的线，两头可以不一样粗。 */
    void line(Vec3 from, Vec3 to, double startHalf, double endHalf, int argb, int lift) {
        Vec3 along = to.subtract(from);
        if (along.lengthSqr() < 1e-10) return;
        Vec3 side = canvas.sideOf(from, along.normalize()), a = side.scale(startHalf), b = side.scale(endHalf);
        quad(from.add(a), from.subtract(a), to.subtract(b), to.add(b), argb, lift);
    }

    /** 正对屏幕的箭头，尾巴细、头部宽。 */
    void arrow(Vec3 from, Vec3 to, double half, int argb, int lift) {
        Vec3 along = to.subtract(from);
        double length = along.length();
        if (length < 1e-4) return;
        Vec3 direction = along.scale(1 / length), side = canvas.sideOf(from, direction);
        Vec3 neck = to.subtract(direction.scale(Math.min(length, half * 4)));
        Vec3 tail = side.scale(half * .35), body = side.scale(half * .8), barb = side.scale(half * 2.4);
        quad(from.add(tail), from.subtract(tail), neck.subtract(body), neck.add(body), argb, lift);
        triangle(neck.add(barb), neck.subtract(barb), to, argb, lift);
    }

    /** 正对屏幕的爆发尖刺，中间留空。 */
    void star(Vec3 centre, double radius, int spikes, int seed, int argb, int lift) {
        double inner = radius * .24, spread = TAU / spikes * .38, turn = random(seed, 99) * TAU;
        for (int i = 0; i < spikes; i++) {
            double angle = turn + i * TAU / spikes, reach = radius * (.55 + random(seed, i) * .6);
            triangle(onScreen(centre, Math.cos(angle) * reach, Math.sin(angle) * reach),
                    onScreen(centre, Math.cos(angle + spread) * inner, Math.sin(angle + spread) * inner),
                    onScreen(centre, Math.cos(angle - spread) * inner, Math.sin(angle - spread) * inner), argb, lift);
        }
    }

    /** 正对屏幕的圆环。 */
    void ring(Vec3 centre, double radius, double width, int argb, int lift) {
        arc(centre, right, up, radius, width, 0, TAU, argb, lift);
    }

    /** {@code a}、{@code b} 张成的平面里的一段圆弧，{@code a} 是零度方向。 */
    void arc(Vec3 centre, Vec3 a, Vec3 b, double radius, double width, double from, double to, int argb, int lift) {
        if (width <= 0 || to <= from) return;
        int pieces = Math.max(1, Mth.ceil((to - from) / TAU * 32));
        double inner = Math.max(0, radius - width / 2), outer = radius + width / 2;
        Vec3 innerLast = polar(centre, a, b, from, inner), outerLast = polar(centre, a, b, from, outer);
        for (int i = 1; i <= pieces; i++) {
            double angle = from + (to - from) * i / pieces;
            Vec3 innerNext = polar(centre, a, b, angle, inner), outerNext = polar(centre, a, b, angle, outer);
            quad(innerLast, outerLast, outerNext, innerNext, argb, lift);
            innerLast = innerNext;
            outerLast = outerNext;
        }
    }

    static Vec3 polar(Vec3 centre, Vec3 a, Vec3 b, double angle, double radius) {
        double x = Math.cos(angle) * radius, y = Math.sin(angle) * radius;
        return new Vec3(centre.x + a.x * x + b.x * y, centre.y + a.y * x + b.y * y, centre.z + a.z * x + b.z * y);
    }

    /** 正对屏幕的菱形碎片，{@code tilt} 让碎片不会都一个样。 */
    void shard(Vec3 at, double size, float tilt, int argb, int lift) {
        double wide = size * (.7 + tilt * .6), high = size * (1.1 - tilt * .5), lean = size * (tilt - .5) * .6;
        quad(onScreen(at, -wide, -lean), onScreen(at, lean, high), onScreen(at, wide, lean), onScreen(at, -lean, -high), argb, lift);
    }

    /** 长方体八个角上的直角标记。 */
    void brackets(Vec3 feet, double halfWidth, double height, double arm, double thickness, int argb, int lift) {
        for (int corner = 0; corner < 8; corner++) {
            int x = (corner & 1) * 2 - 1, y = corner >> 1 & 1, z = (corner >> 2) * 2 - 1;
            Vec3 at = feet.add(x * halfWidth, y * height, z * halfWidth);
            line(at, at.add(-x * arm, 0, 0), thickness, thickness, argb, lift);
            line(at, at.add(0, y == 0 ? arm : -arm, 0), thickness, thickness, argb, lift);
            line(at, at.add(0, 0, -z * arm), thickness, thickness, argb, lift);
        }
    }
}
