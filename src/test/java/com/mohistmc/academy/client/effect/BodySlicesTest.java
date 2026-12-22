package com.mohistmc.academy.client.effect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** 把模型切成横片：每片只留自己那一段，拼起来面积不变，切口的贴图坐标按比例落在中间。 */
final class BodySlicesTest {
    private static final int STRIDE = BodySlices.STRIDE;

    /** 竖着的一面墙，x 从 0 到 2、y 从 0 到 3，贴图坐标跟着铺满。 */
    private static float[] wall() {
        float[][] corners = {{0, 0}, {2, 0}, {2, 3}, {0, 3}};
        float[] quad = new float[4 * STRIDE];
        for (int i = 0; i < 4; i++) {
            quad[i * STRIDE] = corners[i][0];
            quad[i * STRIDE + 1] = corners[i][1];
            quad[i * STRIDE + 3] = corners[i][0] / 2;
            quad[i * STRIDE + 4] = corners[i][1] / 3;
            quad[i * STRIDE + 8] = 0x123456;
            quad[i * STRIDE + 9] = 255;
        }
        return quad;
    }

    private static double area(float[] quads) {
        double area = 0;
        for (int q = 0; q < quads.length; q += 4 * STRIDE)
            for (int i = 0; i < 4; i++) {
                int a = q + i * STRIDE, b = q + (i + 1) % 4 * STRIDE;
                area += (quads[a] * quads[b + 1] - quads[b] * quads[a + 1]) / 2;
            }
        return area;
    }

    @Test
    void slicesCoverTheWholeModelOnce() {
        double total = 0;
        for (int i = 0; i < BodySlices.COUNT; i++) {
            float low = 3F * i / BodySlices.COUNT, high = 3F * (i + 1) / BodySlices.COUNT;
            float[] slab = BodySlices.slice(wall(), low, high);
            assertEquals(0, slab.length % (4 * STRIDE), "必须仍是四边形");
            for (int v = 0; v < slab.length; v += STRIDE) {
                assertTrue(slab[v + 1] >= low - 1e-5 && slab[v + 1] <= high + 1e-5, "第 " + i + " 片超出了自己的高度");
                assertEquals(slab[v + 1] / 3, slab[v + 4], 1e-5, "切口的贴图坐标");
                assertEquals(0x123456, (int) slab[v + 8]);
                assertEquals(255, (int) slab[v + 9]);
            }
            total += area(slab);
        }
        assertEquals(6, total, 1e-4);
    }

    @Test
    void trianglesAndPentagonsStayQuads() {
        // 斜放的正方形，中间一刀切下去两边都是五边形，只留一个角就是三角形。
        float[] diamond = wall();
        float[][] corners = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        for (int i = 0; i < 4; i++) {
            diamond[i * STRIDE] = corners[i][0];
            diamond[i * STRIDE + 1] = corners[i][1];
        }
        float[] tip = BodySlices.slice(diamond, .5F, 9), rest = BodySlices.slice(diamond, -9, .5F);
        assertEquals(4 * STRIDE, tip.length);
        assertEquals(8 * STRIDE, rest.length);
        assertEquals(.25, area(tip), 1e-5);
        assertEquals(2, area(tip) + area(rest), 1e-5);
        assertEquals(0, BodySlices.slice(diamond, 2, 3).length);
    }
}
