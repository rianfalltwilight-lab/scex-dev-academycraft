package com.mohistmc.academy.client.effect;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;

/** 风暴之翼：背后四道扭动的旋风。 */
public final class StormWingVisual extends WorldEffect.Attached {
    private static final RenderType TEXTURE = EffectCanvas.glow("tornado_ring");
    private static final float ALPHA = .7F;
    private static final int FADE = 15, RINGS = 40, SEGMENTS = 20;
    /** 每道旋风的位置和两个倾角。 */
    private static final float[][] PLACES = {
            {-.1F, -.3F, .1F, 45, 45}, {.1F, -.3F, .1F, -45, -45},
            {-.1F, -.5F, -.1F, -45, 45}, {.1F, -.5F, -.1F, 45, -45}
    };
    private static final float[] SIN = new float[SEGMENTS + 1], COS = new float[SEGMENTS + 1];

    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            SIN[i] = (float) Math.sin(Math.PI * 2 * i / SEGMENTS);
            COS[i] = (float) Math.cos(Math.PI * 2 * i / SEGMENTS);
        }
    }

    private final int chargeTicks;
    /** 结束后又过了多少 tick；还没结束时是 -1。 */
    private int ending = -1;

    StormWingVisual(int id, Entity owner, int age, int chargeTicks) {
        super(id, owner, age, 5);
        this.chargeTicks = chargeTicks;
    }

    public int id() { return id; }

    public Entity owner() { return owner; }

    /** 还没结束，也就是该有风声。 */
    public boolean blowing() { return ending < 0 && owner.isAlive(); }

    @Override
    boolean stop() {
        if (ending < 0) ending = 0;
        return true;
    }

    @Override
    boolean tick(ClientLevel level) {
        if (ending >= 0 && ++ending > FADE) return false;
        return super.tick(level);
    }

    @Override
    void draw(EffectCanvas canvas, float partial) {
        float now = age + partial;
        float alpha = ALPHA * (ending >= 0 ? Math.max(0, 1 - (ending + partial) / FADE) : Math.min(1, now / chargeTicks));
        if (alpha <= .001F) return;
        Matrix4f back = canvas.at(owner.getPosition(partial).add(0, 1.6, 0))
                .rotateY(-Mth.rotLerp(partial, owner.yRotO, owner.getYRot()) * Mth.DEG_TO_RAD)
                .rotateX((Mth.lerp(partial, owner.xRotO, owner.getXRot()) * .2F - 70) * Mth.DEG_TO_RAD)
                .translate(0, .2F, -.5F);
        int argb = EffectCanvas.argb(alpha, 0xFFFFFF);
        for (int i = 0; i < PLACES.length; i++) {
            float[] place = PLACES[i];
            tornado(canvas, new Matrix4f(back).translate(place[0], place[1], place[2])
                    .rotateY(place[3] * Mth.DEG_TO_RAD).rotateZ(place[4] * Mth.DEG_TO_RAD), now, i, argb);
        }
    }

    private static void tornado(EffectCanvas canvas, Matrix4f local, float now, int seed, int argb) {
        var out = canvas.layer(TEXTURE);
        for (int ring = 1; ring <= RINGS; ring++) {
            float height = ring / (float) RINGS, y = height * 2, half = .045F;
            float sway = .03F + height * height * .35F;
            float cx = Mth.sin(now * .08F + ring * .43F + seed * 1.7F) * sway;
            float cz = Mth.cos(now * .07F + ring * .37F + seed * 2.1F) * sway;
            float radius = (.08F + .28F * height * height) * (.9F + .16F * Mth.sin(now * .04F + ring * .31F + seed));
            float turn = now * .004F * (1 + .5F * height) + seed * .7F;
            // 每圈的起始角度不同，用和角公式转动同一张正余弦表。
            float sin = Mth.sin(turn) * radius, cos = Mth.cos(turn) * radius;
            float x0 = cx + sin, z0 = cz + cos;
            for (int i = 1; i <= SEGMENTS; i++) {
                float x1 = cx + SIN[i] * cos + COS[i] * sin, z1 = cz + COS[i] * cos - SIN[i] * sin;
                float u0 = (i - 1) / (float) SEGMENTS, u1 = i / (float) SEGMENTS;
                canvas.vertex(out, local, x0, y + half, z0, u0, 0, argb, true);
                canvas.vertex(out, local, x0, y - half, z0, u0, 1, argb, true);
                canvas.vertex(out, local, x1, y - half, z1, u1, 1, argb, true);
                canvas.vertex(out, local, x1, y + half, z1, u1, 0, argb, true);
                x0 = x1;
                z0 = z1;
            }
        }
    }
}
