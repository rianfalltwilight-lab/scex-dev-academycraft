package com.mohistmc.academy.client.effect;

import com.mohistmc.academy.network.BloodEffectPacket;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** 溅在墙上或地上的一片血迹，两秒后消失。 */
final class BloodStainEffect extends WorldEffect.Fixed {
    private static final int LIFE = 40, FADE = 10;
    private static final float HALF = .56F;
    private static final RenderType[] GROUND = textures("grnd"), WALL = textures("wall");

    private final Vec3 at;
    private final Direction face;
    private final RenderType texture;

    BloodStainEffect(Vec3 at, Direction face, int variant) {
        super(LIFE, AABB.ofSize(at, 1.2, 1.2, 1.2));
        // 稍微离开表面，免得和方块闪烁。
        this.at = at.add(Vec3.atLowerCornerOf(face.getNormal()).scale(.012));
        this.face = face;
        texture = (face.getAxis().isVertical() ? GROUND : WALL)[variant];
    }

    private static RenderType[] textures(String surface) {
        var textures = new RenderType[BloodEffectPacket.STAIN_VARIANTS];
        for (int i = 0; i < textures.length; i++)
            textures[i] = RenderType.entityTranslucent(EffectCanvas.texture("blood_spray/" + surface + "/" + i));
        return textures;
    }

    @Override
    void draw(EffectCanvas canvas, float partial) {
        float alpha = Mth.clamp((LIFE - age - partial) / FADE, 0, 1);
        Matrix4f local = canvas.at(at);
        switch (face) {
            case UP -> local.rotateX(Mth.HALF_PI);
            case DOWN -> local.rotateX(-Mth.HALF_PI);
            default -> local.rotateY(-face.toYRot() * Mth.DEG_TO_RAD);
        }
        canvas.quad(canvas.layer(texture), local, HALF, EffectCanvas.argb(alpha, 0xFFFFFF), false);
    }
}
