package com.mohistmc.academy.client.effect;

import com.mohistmc.academy.network.BarrageEffectPacket;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 弹幕：从一点散开的 25–29 道短光束。 */
final class BarrageEffect extends WorldEffect.Fixed {
    private static final int LIFE = 50, FADE = 6;
    private static final double LENGTH = 15;
    private static final int GREEN = 0x6BF26B, PALE_GREEN = 0xD8F7D8;
    private static final RenderType TEXTURE = EffectCanvas.glow("mdray_small/tile");

    private final Vec3 origin;
    private final Vec3[] directions;

    BarrageEffect(BarrageEffectPacket packet) {
        super(LIFE, AABB.ofSize(packet.origin(), 0, 0, 0).inflate(LENGTH + 1));
        origin = packet.origin();
        directions = directions(packet);
    }

    static Vec3[] directions(BarrageEffectPacket packet) {
        RandomSource random = RandomSource.create(packet.seed());
        float range = 50 + random.nextFloat() * 10;
        var directions = new Vec3[packet.rays()];
        for (int i = 0; i < directions.length; i++) {
            float yaw = packet.yaw() + (random.nextFloat() * 2 - 1) * range;
            float pitch = packet.pitch() + (random.nextFloat() * 2 - 1) * range * .5F;
            directions[i] = Vec3.directionFromRotation(pitch, yaw);
        }
        return directions;
    }

    @Override
    void draw(EffectCanvas canvas, float partial) {
        float now = age + partial, fade = Mth.clamp((LIFE - now) / FADE, 0, 1);
        double length = LENGTH * Math.min(now / 2, 1);
        if (length <= 0 || fade <= 0) return;
        var out = canvas.layer(TEXTURE);
        for (Vec3 direction : directions) {
            Vec3 side = canvas.sideOf(origin, direction);
            canvas.ribbon(out, origin, direction, length, side, .3 * fade, length / 2, EffectCanvas.argb(.5F * fade, GREEN));
            canvas.ribbon(out, origin, direction, length, side, .045 * fade, length / 2, EffectCanvas.argb(.2F * fade, GREEN));
            canvas.ribbon(out, origin, direction, length, side, .03 * fade, length / 2, EffectCanvas.argb(.9F * fade, PALE_GREEN));
        }
    }
}
