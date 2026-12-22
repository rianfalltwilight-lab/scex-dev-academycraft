package com.mohistmc.academy.client.effect;

import com.mohistmc.academy.world.AcademyParticles;
import com.mohistmc.academy.world.effect.BeamStyle;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;

/** 一种光束的贴图、几层光带和收尾时间；数值来自 1.0.7 的各个 RendererRayComposite。 */
record BeamLook(RenderType texture, int fadeTicks, int shrinkTicks, Layer... layers) {
    /** 从外到内的一层光带。 */
    record Layer(float halfWidth, float alpha, int rgb) {}

    private static final int WHITE = 0xFFFFFF, GREEN = 0x6AF26A, PALE_GREEN = 0xD8F8D8;
    private static final RenderType SMALL_TEXTURE = EffectCanvas.glow("mdray_small/tile");
    /** 磁轨炮按进度淡入淡出，不用收尾时间。 */
    private static final BeamLook RAILGUN = new BeamLook(EffectCanvas.glow("railgun/tile"), 0, 0,
            new Layer(.3F, .8F, 0xF1F0DE), new Layer(.09F, .6F, 0xECAA5D));
    private static final BeamLook MELTDOWN = new BeamLook(EffectCanvas.glow("mdray/tile"), 14, 6,
            new Layer(1.5F, .8F, WHITE), new Layer(.22F, 50 / 255F, GREEN), new Layer(.17F, 230 / 255F, PALE_GREEN));
    private static final BeamLook LUCK = new BeamLook(EffectCanvas.glow("mdray_luck/tile"), 8, 6,
            new Layer(.45F, .6F, WHITE), new Layer(.05F, 50 / 255F, 0xCDA6E8), new Layer(.04F, 230 / 255F, 0xF1E5F7));
    private static final BeamLook EXPERT = new BeamLook(EffectCanvas.glow("mdray_expert/tile"), 8, 6,
            new Layer(.5F, .5F, WHITE), new Layer(.056F, 50 / 255F, GREEN), new Layer(.045F, 180 / 255F, PALE_GREEN));
    private static final BeamLook SMALL = new BeamLook(SMALL_TEXTURE, 8, 10,
            new Layer(.3F, .5F, WHITE), new Layer(.045F, 50 / 255F, GREEN), new Layer(.03F, 230 / 255F, PALE_GREEN));
    private static final BeamLook BARRAGE_PRE = new BeamLook(SMALL_TEXTURE, 8, 10,
            new Layer(.4F, .5F, WHITE), new Layer(.052F, 50 / 255F, GREEN), new Layer(.045F, 230 / 255F, PALE_GREEN));

    static BeamLook of(BeamStyle style) {
        return switch (style) {
            case RAILGUN -> RAILGUN;
            case MELTDOWN -> MELTDOWN;
            case LUCK -> LUCK;
            case EXPERT -> EXPERT;
            case SMALL -> SMALL;
            case BARRAGE_PRE -> BARRAGE_PRE;
        };
    }

    void draw(EffectCanvas canvas, Vec3 start, Vec3 direction, double length, float alpha, float widthScale) {
        if (length <= 0 || alpha <= 0 || widthScale <= 0) return;
        var out = canvas.layer(texture);
        Vec3 side = canvas.sideOf(start, direction);
        for (Layer layer : layers)
            canvas.ribbon(out, start, direction, length, side, layer.halfWidth * widthScale, 1,
                    EffectCanvas.argb(alpha * layer.alpha, layer.rgb));
    }

    /** 光束前 10 格内随机一点飘出一颗粒子。 */
    static void spark(ClientLevel level, BeamStyle style, Vec3 start, Vec3 direction, double length, float chance, double spread) {
        var random = level.random;
        if (random.nextFloat() >= chance) return;
        Vec3 at = start.add(direction.scale(random.nextDouble() * Math.min(10, length)));
        level.addParticle(style == BeamStyle.LUCK ? AcademyParticles.MELTDOWN_LUCK.get() : AcademyParticles.MELTDOWN.get(),
                at.x, at.y, at.z, (random.nextDouble() * 2 - 1) * spread, (random.nextDouble() * 2 - 1) * spread,
                (random.nextDouble() * 2 - 1) * spread);
    }
}
