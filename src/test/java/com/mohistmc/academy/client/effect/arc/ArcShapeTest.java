package com.mohistmc.academy.client.effect.arc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

class ArcShapeTest {
    @Test void anUnbranchedArcHasOneRibbonSegmentPerSubdivision() {
        var shape = ArcShape.generate(ArcShape.Settings.of(.1, 1.1, 5, 0), 20, new Random(1));
        assertEquals(32, shape.quads().size());
        assertEquals(20, shape.length());
    }

    @Test void branchingAddsStrandsThatStayNearTheBeam() {
        var shape = ArcShape.generate(ArcShape.Settings.of(.1, 1.1, 6, .3), 20, new Random(2));
        assertTrue(shape.quads().size() > 64, "no branch survived: " + shape.quads().size());
        for (var quad : shape.quads()) {
            assertTrue(quad.alpha() > 0 && quad.alpha() <= 1);
            for (var corner : new net.minecraft.world.phys.Vec3[]{quad.a(), quad.b(), quad.c(), quad.d()}) {
                assertTrue(Double.isFinite(corner.x + corner.y + corner.z));
                assertTrue(Math.abs(corner.y) < 12 && Math.abs(corner.z) < 12 && corner.x < 40);
            }
        }
    }
}
