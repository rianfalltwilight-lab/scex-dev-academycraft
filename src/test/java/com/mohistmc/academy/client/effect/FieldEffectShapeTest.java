package com.mohistmc.academy.client.effect;

import static com.mohistmc.academy.entity.LegacyFieldEffectEntity.JET;
import static com.mohistmc.academy.entity.LegacyFieldEffectEntity.PSYCHO;
import static com.mohistmc.academy.entity.LegacyFieldEffectEntity.SHOCKWAVE;
import static com.mohistmc.academy.entity.LegacyFieldEffectEntity.TETHER;
import static com.mohistmc.academy.entity.LegacyFieldEffectEntity.WAVE;
import static com.mohistmc.academy.entity.LegacyFieldEffectEntity.WIND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

final class FieldEffectShapeTest {
    private static final Vec3 NORTH = new Vec3(0, 0, -1);

    @Test
    void everyKindReachesItsConfiguredSize() {
        // 最外圈半径 = 尺寸 ×（0.45 + 0.18 × 圈号）。
        assertEquals(2 * .81, radius(SHOCKWAVE, 2), .01);
        assertEquals(Math.hypot(2 * .99, 2 * .225), radius(WIND, 2), .01);
        assertEquals(2, radius(PSYCHO, 2), .01);
        assertEquals(Math.hypot(2 * .75, 2.55), radius(WAVE, 2), .01);
        assertEquals(6, radius(TETHER, 6), .05);
        assertEquals(4, radius(JET, 4), .01);
        assertEquals(0, radius(99, 4), 0);
    }

    @Test
    void segmentsBecomeRibbonsOfTheShapesWidthFacingTheCamera() {
        for (int kind : new int[] {SHOCKWAVE, WIND, PSYCHO, WAVE, TETHER, JET}) {
            FieldEffectShape shape = FieldEffectShape.of(kind, 2, NORTH, 5);
            Vec3 origin = new Vec3(3, 1, -9);
            List<Vec3> vertices = draw(shape, origin);
            assertTrue(vertices.size() > 0 && vertices.size() % 4 == 0);
            for (int i = 0; i < vertices.size(); i += 4) {
                Vec3 side = vertices.get(i).subtract(vertices.get(i + 1));
                Vec3 along = vertices.get(i + 3).subtract(vertices.get(i));
                Vec3 middle = vertices.get(i).add(vertices.get(i + 2)).scale(.5);
                assertEquals(shape.width(), side.length(), 1e-4);
                assertEquals(0, side.normalize().dot(along.normalize()), 1e-2);
                assertEquals(0, side.normalize().dot(middle.normalize()), 1e-3);
            }
        }
    }

    @Test
    void onlyTheTetherDependsOnTheSeed() {
        for (int kind : new int[] {SHOCKWAVE, WIND, PSYCHO, WAVE, JET})
            assertEquals(draw(FieldEffectShape.of(kind, 2, NORTH, 1), NORTH), draw(FieldEffectShape.of(kind, 2, NORTH, 2), NORTH));
        assertTrue(!draw(FieldEffectShape.of(TETHER, 2, NORTH, 1), NORTH)
                .equals(draw(FieldEffectShape.of(TETHER, 2, NORTH, 2), NORTH)));
    }

    private static double radius(int kind, float size) {
        return FieldEffectShape.of(kind, size, NORTH, 5).radius();
    }

    private static List<Vec3> draw(FieldEffectShape shape, Vec3 origin) {
        Recorder out = new Recorder();
        shape.draw(out, new Matrix4f(), origin.x, origin.y, origin.z, -1);
        return out.vertices;
    }

    private static final class Recorder implements VertexConsumer {
        final List<Vec3> vertices = new ArrayList<>();
        @Override public VertexConsumer addVertex(float x, float y, float z) { vertices.add(new Vec3(x, y, z)); return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }
}
