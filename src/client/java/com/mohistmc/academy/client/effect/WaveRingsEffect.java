package com.mohistmc.academy.client.effect;

import com.mohistmc.academy.network.WaveRingsPacket;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 沿一个方向依次荡开的几圈光环。 */
final class WaveRingsEffect extends WorldEffect.Fixed {
    private static final int LIFE = 15;
    private static final RenderType TEXTURE = EffectCanvas.glow("glow_circle");

    private record Ring(double along, float delay, float life, float size) {}

    private final Vec3 origin, forward, side, up;
    private final Ring[] rings;

    WaveRingsEffect(WaveRingsPacket packet) {
        super(LIFE, AABB.ofSize(packet.position(), 0, 0, 0).inflate(packet.size() + packet.rings() * 1.5));
        origin = packet.position();
        forward = packet.direction().normalize();
        side = forward.cross(Math.abs(forward.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        up = side.cross(forward).normalize();
        var random = ThreadLocalRandom.current();
        rings = new Ring[packet.rings()];
        for (int i = 0; i < rings.length; i++)
            rings[i] = new Ring(i * 1.5 + random.nextDouble(-.3, .3), i * 2 - 1 + random.nextInt(2),
                    8 + random.nextInt(4), packet.size() * random.nextFloat(.8F, 1.2F));
    }

    @Override
    void draw(EffectCanvas canvas, float partial) {
        float now = age + partial, all = alpha(now / LIFE), spread = scale(Math.min(1.62F, now / 20));
        var out = canvas.layer(TEXTURE);
        for (Ring ring : rings) {
            float alpha = Math.min(all, alpha((now - ring.delay) / ring.life));
            if (alpha <= .001F) continue;
            double half = ring.size * spread / 2;
            canvas.plate(out, origin.add(forward.scale(ring.along + now / 40)), side.scale(half), up.scale(half),
                    EffectCanvas.argb(alpha * .7F, 0xFFFFFF), false);
        }
    }

    private static float alpha(float t) { return Mth.clamp(Math.min(t, 1 - t) / .2F, 0, 1); }

    private static float scale(float t) { return t <= .2F ? .4F + t * 2 : .8F + (t - .2F) * .7F / 2.3F; }
}
