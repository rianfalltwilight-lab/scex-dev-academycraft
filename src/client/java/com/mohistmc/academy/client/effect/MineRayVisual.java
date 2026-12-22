package com.mohistmc.academy.client.effect;

import com.mohistmc.academy.world.effect.ArcEffects;
import com.mohistmc.academy.world.effect.BeamStyle;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** 按住时一直从手边射出的采矿光束。 */
final class MineRayVisual extends WorldEffect.Attached {
    private static final double LENGTH = 15;

    private final BeamStyle style;

    MineRayVisual(int id, Entity owner, int age, BeamStyle style) {
        super(id, owner, age, LENGTH + 2);
        this.style = style;
    }

    @Override
    boolean tick(ClientLevel level) {
        BeamLook.spark(level, style, owner.getEyePosition(), owner.getLookAngle(), LENGTH,
                style == BeamStyle.SMALL ? .5F : .6F, .03);
        return super.tick(level);
    }

    @Override
    void draw(EffectCanvas canvas, float partial) {
        // 从眼睛射出的话，第一人称正对着光束端面，什么也看不见。
        Vec3 eye = owner.getEyePosition(partial), look = owner.getViewVector(partial);
        Vec3 start = ArcEffects.handOrigin(eye, look, owner.getViewYRot(partial));
        Vec3 direction = eye.add(look.scale(LENGTH)).subtract(start).normalize();
        BeamLook.of(style).draw(canvas, start, direction, LENGTH * Math.min((age + partial) / 4, 1), 1, 1);
    }
}
