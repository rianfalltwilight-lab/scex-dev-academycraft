package com.mohistmc.academy.client.effect;

import com.mohistmc.academy.world.effect.AttachedEffect;
import java.util.stream.IntStream;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** 停在主人身边、轻轻晃动闪烁的电子球；有寿命的球在射击前变大变亮，再缩没。 */
final class ElectronBallVisual extends WorldEffect.Attached {
    private static final RenderType GLOW = EffectCanvas.glow("mdball/glow");
    private static final RenderType[] FRAMES = IntStream.range(0, 5)
            .mapToObj(frame -> EffectCanvas.glow("mdball/" + frame)).toArray(RenderType[]::new);

    private final Vec3 offset;
    private final float life;
    private int frame;
    private float flicker = .8F, flickerSpeed;

    ElectronBallVisual(int id, Entity owner, int age, AttachedEffect.ElectronBall ball) {
        super(id, owner, age, 4);
        offset = ball.offset();
        life = ball.life() == 0 ? Float.POSITIVE_INFINITY : ball.life();
    }

    @Override
    boolean tick(ClientLevel level) {
        var random = level.random;
        if (random.nextInt(8) < 3) flickerSpeed = random.nextFloat() * 8 - 4;
        flicker = Mth.clamp(flicker + flickerSpeed * .05F, 0, 1);
        if (random.nextInt(8) < 2) frame = random.nextInt(FRAMES.length);
        return super.tick(level) && age < life;
    }

    @Override
    void draw(EffectCanvas canvas, float partial) {
        float now = age + partial, phase = now / 6, alpha = alpha(now), size = size(now);
        Vec3 at = owner.getPosition(partial).add(offset).add(.03 * Mth.sin(phase),
                .04 * Mth.cos(phase * 1.4F + Mth.PI / 3.5F), .03 * Mth.cos(phase));
        canvas.billboard(canvas.layer(GLOW), at, .7F * size, EffectCanvas.argb(alpha * (.3F + flicker * .7F), 0xFFFFFF));
        canvas.billboard(canvas.layer(FRAMES[frame]), at, .5F * size, EffectCanvas.argb(alpha * (.8F + flicker * .2F), 0xFFFFFF));
    }

    private float alpha(float now) {
        float left = life - now;
        if (left < 3) return Mth.clamp(left / 3, 0, 1);
        if (left < 8) return .6F + (8 - left) / 5 * .4F;
        return .6F * Math.min(now / 6, 1);
    }

    private float size(float now) {
        float left = life - now;
        if (left < 2) return 1.5F * Mth.clamp(left / 2, 0, 1);
        return left < 6 ? 1 + (6 - left) / 4 * .5F : 1;
    }
}
