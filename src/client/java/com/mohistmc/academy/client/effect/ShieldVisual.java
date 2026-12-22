package com.mohistmc.academy.client.effect;

import com.mohistmc.academy.world.AcademyParticles;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** 光盾：主人视线前方一面越转越快的圆盘。 */
final class ShieldVisual extends WorldEffect.Attached {
    private static final float SIZE = 1.8F;
    private static final RenderType TEXTURE = EffectCanvas.glow("mdshield");

    ShieldVisual(int id, Entity owner, int age) { super(id, owner, age, 4); }

    @Override
    boolean tick(ClientLevel level) {
        var random = level.random;
        if (random.nextFloat() < .3F) {
            Vec3 at = owner.getEyePosition().add(owner.getLookAngle())
                    .add(random.nextDouble() - .5, random.nextDouble() - .5, random.nextDouble() - .5);
            level.addParticle(AcademyParticles.MELTDOWN.get(), at.x, at.y, at.z, (random.nextDouble() * 2 - 1) * .02,
                    random.nextDouble() * .06 - .01, (random.nextDouble() * 2 - 1) * .02);
        }
        return super.tick(level);
    }

    @Override
    void draw(EffectCanvas canvas, float partial) {
        float now = age + partial;
        var local = canvas.at(owner.getEyePosition(partial).add(owner.getViewVector(partial)).add(0, -.5, 0))
                .rotateY(-owner.getViewYRot(partial) * Mth.DEG_TO_RAD)
                .rotateX(owner.getViewXRot(partial) * Mth.DEG_TO_RAD)
                .rotateZ(spin(now) * Mth.DEG_TO_RAD);
        canvas.quad(canvas.layer(TEXTURE), local, SIZE / 2 * (.2F + .8F * Math.min(now / 15, 1)), 0xFFFFFFFF, false);
    }

    /** 前 30 tick 加速，之后每 tick 转 100 度。 */
    private static float spin(float now) {
        return (now <= 30 ? 40 * now + now * now : 2100 + (now - 30) * 100) % 360;
    }
}
