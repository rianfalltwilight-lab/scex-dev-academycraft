package com.mohistmc.academy.client.effect;

import com.mohistmc.academy.AcademyCraft;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.LinkedHashMap;
import java.util.SequencedMap;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/** 画一帧世界特效。传进来的都是世界坐标；用同一张贴图的四边形不管属于谁，都合成一次绘制调用。 */
final class EffectCanvas {
    /** 每张贴图一块缓冲，先用到的先画。 */
    private static final SequencedMap<RenderType, ByteBufferBuilder> LAYERS = new LinkedHashMap<>();
    private static final MultiBufferSource.BufferSource BUFFERS =
            MultiBufferSource.immediateWithBuffers(LAYERS, new ByteBufferBuilder(256));
    /** 纯色硬边图形。不透明的写深度，后画的水和云才不会盖上来；半透明的不写，排在所有不透明图形后面。 */
    private static final RenderType SOLID = flat("academy_solid", RenderStateShard.COLOR_DEPTH_WRITE);
    private static final RenderType GLASS = flat("academy_glass", RenderStateShard.COLOR_WRITE);
    /** 雾按顶点计算，所以长光带仍要每隔几格切一段。 */
    private static final double RIBBON_PIECE = 4;

    static {
        for (RenderType type : new RenderType[] {SOLID, GLASS}) LAYERS.put(type, new ByteBufferBuilder(type.bufferSize()));
    }

    final Matrix4fc view;
    final Vec3 camera;
    /** 屏幕的右方和上方。 */
    final Vec3 right, up;
    private final Vector3f point = new Vector3f();

    EffectCanvas(Camera camera, Matrix4fc view) {
        this.view = view;
        this.camera = camera.getPosition();
        right = new Vec3(camera.getLeftVector()).reverse();
        up = new Vec3(camera.getUpVector());
    }

    private static RenderType flat(String name, RenderStateShard.WriteMaskStateShard writes) {
        return RenderType.create(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1 << 14, false, false,
                RenderType.CompositeState.builder()
                        .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                        .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setWriteMaskState(writes)
                        .createCompositeState(false));
    }

    /** 自发光、不写深度的贴图。 */
    static RenderType glow(String texture) { return RenderType.entityTranslucentEmissive(texture(texture)); }

    static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "textures/effects/" + name + ".png");
    }

    /** {@code alpha} 和颜色的取整方式同原版。 */
    static int argb(float alpha, int rgb) { return FastColor.ARGB32.color((int) (Mth.clamp(alpha, 0, 1) * 255), rgb); }

    VertexConsumer flat(int argb) { return layer(argb >>> 24 == 255 ? SOLID : GLASS); }

    VertexConsumer layer(RenderType type) {
        if (!LAYERS.containsKey(type)) LAYERS.put(type, new ByteBufferBuilder(type.bufferSize()));
        return BUFFERS.getBuffer(type);
    }

    void finish() { BUFFERS.endBatch(); }

    /** 以世界坐标 {@code at} 为原点的局部坐标系，可以接着旋转缩放。 */
    Matrix4f at(Vec3 at) {
        return new Matrix4f(view).translate((float) (at.x - camera.x), (float) (at.y - camera.y), (float) (at.z - camera.z));
    }

    /** 同时垂直于光带和视线的单位向量，光带沿它展开就总是正对相机。 */
    Vec3 sideOf(Vec3 start, Vec3 direction) {
        Vec3 side = direction.cross(camera.subtract(start).normalize()).normalize();
        if (side.lengthSqr() < .5) side = direction.cross(new Vec3(0, 1, 0)).normalize();
        if (side.lengthSqr() < .5) side = direction.cross(new Vec3(1, 0, 0)).normalize();
        return side;
    }

    /** 从 {@code start} 沿 {@code direction} 的一条光带，贴图沿长度铺 {@code repeat} 次。 */
    void ribbon(VertexConsumer out, Vec3 start, Vec3 direction, double length, Vec3 side, double halfWidth,
                double repeat, int argb) {
        double x = start.x - camera.x, y = start.y - camera.y, z = start.z - camera.z;
        double sx = side.x * halfWidth, sy = side.y * halfWidth, sz = side.z * halfWidth;
        int pieces = Math.max(1, Mth.ceil(length / RIBBON_PIECE));
        for (int i = 0; i < pieces; i++) {
            double t0 = (double) i / pieces, t1 = (double) (i + 1) / pieces, d0 = length * t0, d1 = length * t1;
            double ax = x + direction.x * d0, ay = y + direction.y * d0, az = z + direction.z * d0;
            double bx = x + direction.x * d1, by = y + direction.y * d1, bz = z + direction.z * d1;
            float u0 = (float) (repeat * t0), u1 = (float) (repeat * t1);
            vertex(out, view, ax + sx, ay + sy, az + sz, u0, 0, argb, true);
            vertex(out, view, ax - sx, ay - sy, az - sz, u0, 1, argb, true);
            vertex(out, view, bx - sx, by - sy, bz - sz, u1, 1, argb, true);
            vertex(out, view, bx + sx, by + sy, bz + sz, u1, 0, argb, true);
        }
    }

    /** 两点之间不切段的短光带；坐标相对 {@code origin}。 */
    void segment(VertexConsumer out, Vec3 origin, Vec3 from, Vec3 to, Vec3 halfSide, int argb) {
        double x = origin.x - camera.x, y = origin.y - camera.y, z = origin.z - camera.z;
        vertex(out, view, x + from.x + halfSide.x, y + from.y + halfSide.y, z + from.z + halfSide.z, 0, 0, argb, true);
        vertex(out, view, x + from.x - halfSide.x, y + from.y - halfSide.y, z + from.z - halfSide.z, 0, 1, argb, true);
        vertex(out, view, x + to.x - halfSide.x, y + to.y - halfSide.y, z + to.z - halfSide.z, 1, 1, argb, true);
        vertex(out, view, x + to.x + halfSide.x, y + to.y + halfSide.y, z + to.z + halfSide.z, 1, 0, argb, true);
    }

    /** 正对屏幕的方块贴图，{@code size} 是边长。 */
    void billboard(VertexConsumer out, Vec3 at, float size, int argb) {
        plate(out, at, right.scale(size / 2), up.scale(size / 2), argb, true);
    }

    /** 以 {@code centre} 为中心的平行四边形贴图，{@code right}、{@code up} 是到右边和上边的向量。 */
    void plate(VertexConsumer out, Vec3 centre, Vec3 right, Vec3 up, int argb, boolean bright) {
        double x = centre.x - camera.x, y = centre.y - camera.y, z = centre.z - camera.z;
        vertex(out, view, x - right.x - up.x, y - right.y - up.y, z - right.z - up.z, 0, 1, argb, bright);
        vertex(out, view, x + right.x - up.x, y + right.y - up.y, z + right.z - up.z, 1, 1, argb, bright);
        vertex(out, view, x + right.x + up.x, y + right.y + up.y, z + right.z + up.z, 1, 0, argb, bright);
        vertex(out, view, x - right.x + up.x, y - right.y + up.y, z - right.z + up.z, 0, 0, argb, bright);
    }

    /** 局部坐标系里垂直于 z 轴、以原点为中心的方块贴图。 */
    void quad(VertexConsumer out, Matrix4fc local, float half, int argb, boolean bright) {
        vertex(out, local, -half, -half, 0, 0, 1, argb, bright);
        vertex(out, local, half, -half, 0, 1, 1, argb, bright);
        vertex(out, local, half, half, 0, 1, 0, argb, bright);
        vertex(out, local, -half, half, 0, 0, 0, argb, bright);
    }

    /**
     * 实体着色器会按法线算明暗，特效不该一转就变暗，所以法线是固定的：
     * {@code bright} 朝上，保持贴图原色；否则朝侧面，约为原色的七成半。
     */
    void vertex(VertexConsumer out, Matrix4fc local, double x, double y, double z, float u, float v, int argb, boolean bright) {
        local.transformPosition((float) x, (float) y, (float) z, point);
        out.addVertex(point.x, point.y, point.z, argb, u, v, OverlayTexture.NO_OVERLAY, LightTexture.FULL_BRIGHT,
                0, bright ? 1 : 0, bright ? 0 : 1);
    }
}
