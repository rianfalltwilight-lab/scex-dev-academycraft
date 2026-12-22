package com.mohistmc.academy.client.effect;

import com.mohistmc.academy.network.BeamEffectPacket;
import com.mohistmc.academy.world.effect.BeamStyle;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 固定在世界里的一道光束：磁轨炮，或原子崩坏系的绿色光束。 */
final class BeamEffect extends WorldEffect.Fixed {
    private final BeamStyle style;
    private final BeamLook look;
    private final Vec3 start, direction;
    private final double length;
    /** 只有磁轨炮有。 */
    private final RailgunArcs arcs;

    BeamEffect(BeamEffectPacket packet) {
        super(packet.life(), new AABB(packet.from(), packet.to()).inflate(2));
        style = packet.style();
        look = BeamLook.of(style);
        start = packet.from();
        Vec3 delta = packet.to().subtract(start);
        length = delta.length();
        direction = delta.normalize();
        arcs = style == BeamStyle.RAILGUN ? new RailgunArcs(direction, length) : null;
    }

    @Override
    boolean tick(ClientLevel level) {
        if (style != BeamStyle.RAILGUN && style != BeamStyle.BARRAGE_PRE)
            BeamLook.spark(level, style, start, direction, length, style == BeamStyle.MELTDOWN ? .8F : 1,
                    style == BeamStyle.SMALL ? .015 : .03);
        return super.tick(level);
    }

    @Override
    void draw(EffectCanvas canvas, float partial) {
        float now = age + partial;
        if (style == BeamStyle.RAILGUN) {
            float progress = Math.min(now / life, 1);
            // 前三成淡入，后三成淡出，粗细跟着一起变。
            float alpha = Mth.clamp(Math.min(progress, 1 - progress) / .3F, 0, 1);
            look.draw(canvas, start, direction, length, alpha, alpha);
            arcs.draw(canvas, look, start, direction, now, alpha);
            return;
        }
        // 1.0.7 的光束都在 200 毫秒内伸到全长。
        look.draw(canvas, start, direction, length * Math.min(now / 4, 1),
                Mth.clamp((life - now) / look.fadeTicks(), 0, 1), Mth.clamp((life - now) / look.shrinkTicks(), 0, 1));
    }
}
