package com.mohistmc.academy.client.effect;

import java.util.stream.IntStream;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 半空中炸开的血花，每 tick 换一帧。 */
final class BloodSplashEffect extends WorldEffect.Fixed {
    private static final RenderType[] FRAMES = IntStream.range(0, 10)
            .mapToObj(frame -> EffectCanvas.glow("blood_splash/" + frame)).toArray(RenderType[]::new);
    private static final int COLOR = 0xC8D51D1D;

    private final Vec3 at;
    private final float size;

    BloodSplashEffect(Vec3 at, float size) {
        super(FRAMES.length, AABB.ofSize(at, size * 2, size * 2, size * 2));
        this.at = at;
        this.size = size;
    }

    @Override
    void draw(EffectCanvas canvas, float partial) { canvas.billboard(canvas.layer(FRAMES[age]), at, size, COLOR); }
}
