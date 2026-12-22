package com.mohistmc.academy.client.effect;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 一个生物此刻的模型，横着切成几片。皮肤、盔甲、手里的东西都照常让原来的渲染器画，只是画到这里存下来，
 * 所以别的模组加的部件也在里面。坐标以脚为原点。
 */
final class BodySlices {
    static final int COUNT = 9;
    /** 每个顶点：位置、贴图坐标、法线、颜色（低 24 位，单精度正好存得下）、不透明度。 */
    static final int STRIDE = 10;

    /** 同一种渲染类型的四边形，每片一段。代替用的方块人没有渲染类型。 */
    private record Part(RenderType type, float[][] slabs) {}

    private final List<Part> parts;
    /** 每一片在朝向坐标系里的范围，用来画切面：左、右、后、前。 */
    private final float[][] bounds;
    private final Vec3 right, forward;
    final float height;

    private BodySlices(List<Part> parts, float yaw, float height) {
        this.parts = parts;
        this.height = height;
        right = Vec3.directionFromRotation(0, yaw + 90);
        forward = Vec3.directionFromRotation(0, yaw);
        bounds = new float[COUNT][];
        for (int i = 0; i < COUNT; i++) bounds[i] = measure(i);
    }

    private float[] measure(int slab) {
        float[] box = {Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE};
        for (Part part : parts) {
            float[] vertices = part.slabs[slab];
            for (int i = 0; i < vertices.length; i += STRIDE) {
                float x = vertices[i], z = vertices[i + 2];
                float side = (float) (x * right.x + z * right.z), front = (float) (x * forward.x + z * forward.z);
                box[0] = Math.min(box[0], side);
                box[1] = Math.max(box[1], side);
                box[2] = Math.min(box[2], front);
                box[3] = Math.max(box[3], front);
            }
        }
        return box[0] > box[1] ? null : box;
    }

    /** 画不出模型时（实体还没到客户端，或者别的模组的渲染器出错）用一个同样大小的方块人代替。 */
    static BodySlices capture(Entity entity, float partial) {
        float height = entity == null ? 1.8F : entity.getBbHeight(), width = entity == null ? .6F : entity.getBbWidth();
        float yaw = entity == null ? 0 : entity.getViewYRot(partial);
        var recorded = new LinkedHashMap<RenderType, Recorder>();
        if (entity != null) {
            try {
                record(entity, partial, recorded);
            } catch (RuntimeException broken) {
                LogUtils.getLogger().warn("Cannot slice {}; using a plain silhouette", entity.getType(), broken);
                recorded.clear();
            }
        }
        var parts = new ArrayList<Part>();
        recorded.forEach((type, recorder) -> {
            float[] quads = recorder.finish();
            if (quads.length > 0) parts.add(new Part(type, slabs(quads, height)));
        });
        if (parts.isEmpty()) parts.add(new Part(null, slabs(box(width / 2, height), height)));
        return new BodySlices(parts, yaw, height);
    }

    private static float[][] slabs(float[] quads, float height) {
        var slabs = new float[COUNT][];
        // 头发、角、帽子会超出碰撞箱，最上和最下两片不封口。
        for (int i = 0; i < COUNT; i++)
            slabs[i] = slice(quads, i == 0 ? -1e6F : height * i / COUNT, i == COUNT - 1 ? 1e6F : height * (i + 1) / COUNT);
        return slabs;
    }

    private static <E extends Entity> void record(E entity, float partial, Map<RenderType, Recorder> recorded) {
        EntityRenderer<? super E> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
        MultiBufferSource source = type -> type.format() == DefaultVertexFormat.NEW_ENTITY && type.mode() == VertexFormat.Mode.QUADS
                ? recorded.computeIfAbsent(type, ignored -> new Recorder()) : new Recorder();
        var pose = new PoseStack();
        Vec3 offset = renderer.getRenderOffset(entity, partial);
        pose.translate(offset.x, offset.y, offset.z);
        BlinkEffect.recording = true;
        try {
            renderer.render(entity, Mth.lerp(partial, entity.yRotO, entity.getYRot()), partial, pose, source, LightTexture.FULL_BRIGHT);
        } finally {
            BlinkEffect.recording = false;
        }
    }

    private static float[] box(float half, float height) {
        float[][] corners = {{-half, -half}, {half, -half}, {half, half}, {-half, half}};
        float[] out = new float[16 * STRIDE];
        int at = 0;
        for (int i = 0; i < 4; i++) {
            float[] a = corners[i], b = corners[(i + 1) % 4];
            for (float[] v : new float[][] {{a[0], 0, a[1]}, {b[0], 0, b[1]}, {b[0], height, b[1]}, {a[0], height, a[1]}}) {
                System.arraycopy(v, 0, out, at, 3);
                at += STRIDE;
            }
        }
        return out;
    }

    /** 留下高度在 {@code low} 和 {@code high} 之间的部分，切口处的贴图坐标按比例算。输入输出都是四边形。 */
    static float[] slice(float[] quads, float low, float high) {
        var out = new Growing();
        float[] polygon = new float[8 * STRIDE], cut = new float[8 * STRIDE];
        for (int i = 0; i + 4 * STRIDE <= quads.length; i += 4 * STRIDE) {
            System.arraycopy(quads, i, polygon, 0, 4 * STRIDE);
            int corners = clip(polygon, 4, cut, low, 1);
            corners = clip(cut, corners, polygon, high, -1);
            // 扇形拆回四边形，单出来的三角形重复最后一个点。
            for (int k = 1; k + 1 < corners; k += 2) {
                out.add(polygon, 0);
                out.add(polygon, k);
                out.add(polygon, k + 1);
                out.add(polygon, Math.min(k + 2, corners - 1));
            }
        }
        return out.finish();
    }

    /** 保留 {@code sign * (y - plane) >= 0} 的一侧，返回剩下几个角。 */
    private static int clip(float[] in, int corners, float[] out, float plane, int sign) {
        int kept = 0;
        for (int i = 0; i < corners; i++) {
            int a = i * STRIDE, b = (i + 1) % corners * STRIDE;
            float da = sign * (in[a + 1] - plane), db = sign * (in[b + 1] - plane);
            if (da >= 0) System.arraycopy(in, a, out, kept++ * STRIDE, STRIDE);
            if (da >= 0 != db >= 0) {
                float t = da / (da - db);
                for (int k = 0; k < STRIDE - 2; k++) out[kept * STRIDE + k] = in[a + k] + (in[b + k] - in[a + k]) * t;
                System.arraycopy(in, a + STRIDE - 2, out, kept++ * STRIDE + STRIDE - 2, 2);
            }
        }
        return kept;
    }

    /**
     * 这一片搬到哪里：脚在 {@code feet}，横移 {@code shift}，水平缩到 {@code width} 倍，
     * 高度往腰部收 {@code squash}（0 不动，1 全部收到一个平面）。
     */
    record Placement(Vec3 feet, Vec3 shift, float width, float squash) {}

    private double y(Placement p, double y) { return p.feet.y + p.shift.y + Mth.lerp(p.squash, y, height * .5); }

    /** 用原来的贴图画，每片一个位置。 */
    void skin(EffectCanvas canvas, Placement[] placements, int overlay) {
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var point = new Vector3f();
        for (Part part : parts) {
            if (part.type == null) continue;
            VertexConsumer out = buffers.getBuffer(part.type);
            for (int slab = 0; slab < COUNT; slab++) {
                Placement p = placements[slab];
                float[] v = part.slabs[slab];
                for (int i = 0; i < v.length; i += STRIDE) {
                    canvas.view.transformPosition((float) (p.feet.x + p.shift.x + v[i] * p.width - canvas.camera.x),
                            (float) (y(p, v[i + 1]) - canvas.camera.y),
                            (float) (p.feet.z + p.shift.z + v[i + 2] * p.width - canvas.camera.z), point);
                    out.addVertex(point.x, point.y, point.z, (int) v[i + 9] << 24 | (int) v[i + 8], v[i + 3], v[i + 4],
                            overlay, LightTexture.FULL_BRIGHT, v[i + 5], v[i + 6], v[i + 7]);
                }
            }
            buffers.endBatch(part.type);
        }
    }

    /** 涂成一个颜色，只剩轮廓。 */
    void flat(Shapes shapes, int slab, Placement p, int argb, int lift) {
        for (Part part : parts) {
            float[] v = part.slabs[slab];
            Vec3[] quad = new Vec3[4];
            for (int i = 0; i < v.length; i += 4 * STRIDE) {
                for (int k = 0; k < 4; k++) {
                    int at = i + k * STRIDE;
                    quad[k] = new Vec3(p.feet.x + p.shift.x + v[at] * p.width, y(p, v[at + 1]), p.feet.z + p.shift.z + v[at + 2] * p.width);
                }
                shapes.quad(quad[0], quad[1], quad[2], quad[3], argb, lift);
            }
        }
    }

    /** 这一片上下两个发光的切面，盖住空心的模型内部。 */
    void cuts(Shapes shapes, int slab, Placement p, int argb, int lift) {
        float[] box = bounds[slab];
        if (box == null) return;
        for (int edge = 0; edge < 2; edge++) {
            if (slab + edge == 0 || slab + edge == COUNT) continue;
            double y = y(p, height * (slab + edge) / COUNT);
            shapes.quad(corner(p, box[0], box[2], y), corner(p, box[1], box[2], y), corner(p, box[1], box[3], y),
                    corner(p, box[0], box[3], y), argb, lift);
        }
    }

    private Vec3 corner(Placement p, float side, float front, double y) {
        return new Vec3(p.feet.x + p.shift.x + (right.x * side + forward.x * front) * p.width, y,
                p.feet.z + p.shift.z + (right.z * side + forward.z * front) * p.width);
    }

    private static final class Growing {
        private float[] data = new float[64 * STRIDE];
        private int size;

        void add(float[] from, int corner) {
            if (size + STRIDE > data.length) data = java.util.Arrays.copyOf(data, data.length * 2);
            System.arraycopy(from, corner * STRIDE, data, size, STRIDE);
            size += STRIDE;
        }

        float[] finish() { return java.util.Arrays.copyOf(data, size); }
    }

    /** 假装是显存，把画给它的顶点记下来。 */
    private static final class Recorder implements VertexConsumer {
        private final Growing done = new Growing();
        private final float[] vertex = new float[STRIDE];
        private boolean open;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            flush();
            open = true;
            vertex[0] = x;
            vertex[1] = y;
            vertex[2] = z;
            vertex[8] = 0xFFFFFF;
            vertex[9] = 255;
            return this;
        }

        private void flush() {
            if (open) done.add(vertex, 0);
            open = false;
        }

        float[] finish() {
            flush();
            return done.finish();
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            vertex[8] = red << 16 | green << 8 | blue;
            vertex[9] = alpha;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            vertex[3] = u;
            vertex[4] = v;
            return this;
        }

        @Override public VertexConsumer setUv1(int u, int v) { return this; }

        @Override public VertexConsumer setUv2(int u, int v) { return this; }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            vertex[5] = x;
            vertex[6] = y;
            vertex[7] = z;
            return this;
        }
    }
}
