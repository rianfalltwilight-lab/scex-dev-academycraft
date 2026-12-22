package com.mohistmc.academy.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.mohistmc.academy.world.effect.AttachedEffect;
import com.mohistmc.academy.world.effect.BeamStyle;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

final class WorldEffectPacketsTest {
    private static final Vec3 AT = new Vec3(1_000_000.25, 64.5, -3.75), BROKEN = new Vec3(Double.NaN, 0, 0);

    private static <T> T throughTheWire(StreamCodec<ByteBuf, T> codec, T packet) {
        ByteBuf buffer = Unpooled.buffer();
        codec.encode(buffer, packet);
        T read = codec.decode(buffer);
        assertEquals(0, buffer.readableBytes(), "没读完");
        return read;
    }

    private static <T> void survives(StreamCodec<ByteBuf, T> codec, T packet) { assertEquals(packet, throughTheWire(codec, packet)); }

    @Test
    void everyPacketSurvivesTheWire() {
        for (BeamStyle style : BeamStyle.values())
            survives(BeamEffectPacket.STREAM_CODEC, new BeamEffectPacket(style, AT, AT.add(1, 2, 3), BeamStyle.LIFE));
        survives(BarrageEffectPacket.STREAM_CODEC, new BarrageEffectPacket(AT, 90, -10, -7, 27));
        survives(WaveRingsPacket.STREAM_CODEC, new WaveRingsPacket(AT, new Vec3(0, 1, 0), 1.5F, 3));
        survives(BloodEffectPacket.STREAM_CODEC, new BloodEffectPacket(AT,
                List.of(new BloodEffectPacket.Splash(new Vec3(.5, 0, .25), 1.5F)),
                List.of(new BloodEffectPacket.Stain(new Vec3(0, -1, 0), Direction.UP, 2))));
        survives(AttachedEffectEndPacket.STREAM_CODEC, new AttachedEffectEndPacket(300));
        for (AttachedEffect effect : List.of(new AttachedEffect.Shield(), new AttachedEffect.MineRay(BeamStyle.LUCK),
                new AttachedEffect.StormWing(20), new AttachedEffect.ElectronBall(new Vec3(.5, 1, -.5), 5)))
            survives(AttachedEffectPacket.STREAM_CODEC, new AttachedEffectPacket(7, 300, 1200, effect));
    }

    @Test
    void brokenNumbersAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> throughTheWire(BeamEffectPacket.STREAM_CODEC,
                new BeamEffectPacket(BeamStyle.SMALL, BROKEN, AT, 5)));
        assertThrows(IllegalArgumentException.class, () -> throughTheWire(BarrageEffectPacket.STREAM_CODEC,
                new BarrageEffectPacket(AT, Float.POSITIVE_INFINITY, 0, 0, 25)));
        assertThrows(IllegalArgumentException.class, () -> throughTheWire(AttachedEffectPacket.STREAM_CODEC,
                new AttachedEffectPacket(1, 1, 0, new AttachedEffect.ElectronBall(BROKEN, 0))));
        assertThrows(IllegalArgumentException.class,
                () -> BeamEffectPacket.STREAM_CODEC.decode(Unpooled.buffer().writeByte(BeamStyle.values().length)));
    }

    @Test
    void outOfRangeSizesAreClamped() {
        assertEquals(BeamEffectPacket.MAX_LIFE, throughTheWire(BeamEffectPacket.STREAM_CODEC,
                new BeamEffectPacket(BeamStyle.SMALL, AT, AT, 255)).life());
        assertEquals(WaveRingsPacket.MAX_SIZE, throughTheWire(WaveRingsPacket.STREAM_CODEC,
                new WaveRingsPacket(AT, new Vec3(0, 1, 0), 1e9F, 3)).size());
    }
}
