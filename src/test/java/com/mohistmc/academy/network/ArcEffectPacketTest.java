package com.mohistmc.academy.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.mohistmc.academy.world.effect.ArcStyle;
import io.netty.buffer.Unpooled;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class ArcEffectPacketTest {
    @Test void roundTripsAndRejectsUnknownStyles() {
        var packet = new ArcEffectPacket(ArcStyle.CHARGING, new Vec3(1, 2, 3), new Vec3(-4, 5.5, 6), 42, true, 5);
        var buffer = Unpooled.buffer();
        ArcEffectPacket.STREAM_CODEC.encode(buffer, packet);
        assertEquals(packet, ArcEffectPacket.STREAM_CODEC.decode(buffer));

        var bad = Unpooled.buffer().writeByte(200);
        assertThrows(IllegalArgumentException.class, () -> ArcEffectPacket.STREAM_CODEC.decode(bad));
    }
}
