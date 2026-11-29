package com.mohistmc.academy.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.netty.buffer.Unpooled;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class FieldEffectPacketTest {
    @Test void roundTripsAndRejectsNonFinitePositions() {
        var packet = new FieldEffectPacket(4, new Vec3(1, 2, 3), new Vec3(0, 1, 0), 1.5F, 0xee66ff, 12);
        var buffer = Unpooled.buffer();
        FieldEffectPacket.STREAM_CODEC.encode(buffer, packet);
        assertEquals(packet, FieldEffectPacket.STREAM_CODEC.decode(buffer));

        var bad = Unpooled.buffer();
        FieldEffectPacket.STREAM_CODEC.encode(bad,
                new FieldEffectPacket(1, new Vec3(Double.NaN, 0, 0), Vec3.ZERO, 1, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> FieldEffectPacket.STREAM_CODEC.decode(bad));
    }
}
