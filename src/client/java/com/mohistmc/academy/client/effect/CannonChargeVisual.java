package com.mohistmc.academy.client.effect;

import com.mohistmc.academy.world.effect.AttachedEffect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** 粒机波形炮蓄力：电子球绕着视线收紧，刻度环是进度。自己看是一圈准星，别人看是施法者面前的一轮刻度盘。 */
final class CannonChargeVisual extends WorldEffect.Attached {
    private static final double AHEAD = 1.6, DIAL = .4;
    private static final int TICKS = 40, TRAIL = 7, COLLAPSE = 2;

    private final int balls, minTicks, fullTicks;
    /** 叫停之后还剩几 tick；-1 是还没叫停。 */
    private int closing = -1;

    CannonChargeVisual(int id, Entity owner, int age, AttachedEffect.CannonCharge charge) {
        super(id, owner, age, 4);
        balls = charge.balls();
        minTicks = charge.minTicks();
        fullTicks = charge.fullTicks();
    }

    @Override
    boolean stop() {
        if (closing < 0) closing = COLLAPSE;
        return true;
    }

    @Override
    boolean tick(ClientLevel level) {
        if (closing == 0) return false;
        if (closing > 0) closing--;
        else if (owner == Minecraft.getInstance().player) ScreenImpact.holdZoom(-.1F * Math.min(1F, (float) age / fullTicks));
        return super.tick(level);
    }

    @Override
    void draw(EffectCanvas canvas, float partial) {
        var shapes = new Shapes(canvas);
        float now = age + partial, charge = Shapes.clamp(now / fullTicks);
        // 按得太久会作废，最后这段越来越不稳。
        float strain = Shapes.clamp((now - fullTicks) / fullTicks - .4F);
        float shut = closing < 0 ? 0 : Shapes.clamp((COLLAPSE - closing + partial) / COLLAPSE);
        Vec3 look = owner.getViewVector(partial), right = Vec3.directionFromRotation(0, owner.getViewYRot(partial) + 90);
        Vec3 up = right.cross(look), centre = owner.getEyePosition(partial).add(look.scale(AHEAD));
        if (strain > 0) {
            int beat = (int) (now * 1.5F);
            centre = centre.add(right.scale((Shapes.random(beat, 1) - .5) * .06 * strain))
                    .add(up.scale((Shapes.random(beat, 2) - .5) * .06 * strain));
        }
        boolean ready = now >= minTicks;
        if (shut == 0) dial(shapes, centre, up, right, charge, ready, now);
        // 越转越快；蓄满以后匀速。
        double turned = .06 * now + .5 * .22 * Math.min(now, fullTicks) * Math.min(now, fullTicks) / fullTicks
                + .22 * Math.max(0, now - fullTicks);
        double orbit = (1.05 - .45 * Shapes.ease(charge)) * (1 - shut);
        for (int i = 0; i < balls; i++) {
            float grown = Shapes.clamp(charge * balls * 1.3F - i);
            if (grown <= 0) continue;
            double angle = turned + i * Shapes.TAU / balls, size = .052 * grown;
            for (int j = TRAIL; j > 0; j--)
                shapes.shard(Shapes.polar(centre, up, right, angle - j * .1 * (1 + charge), orbit), size * (1 - j * .11), .5F,
                        Shapes.solid(j > 3 ? CannonEffect.DARK : CannonEffect.MID), TRAIL - j);
            Vec3 at = Shapes.polar(centre, up, right, angle, orbit);
            disc(shapes, at, size * 1.35, Shapes.solid(CannonEffect.MID), TRAIL + 1);
            disc(shapes, at, size, Shapes.solid(CannonEffect.PALE), TRAIL + 2);
        }
    }

    private void dial(Shapes shapes, Vec3 centre, Vec3 up, Vec3 right, float charge, boolean ready, float now) {
        shapes.arc(centre, up, right, DIAL, .012, 0, Shapes.TAU, 0x50000000 | CannonEffect.MID, 0);
        shapes.arc(centre, up, right, DIAL, .016, 0, Shapes.TAU * charge,
                Shapes.solid(ready ? CannonEffect.PALE : CannonEffect.MID), 1);
        if (charge >= 1) {
            // 蓄满：外面再荡开一圈，每半秒一次。
            float beat = (now - fullTicks) % 10 / 10;
            shapes.arc(centre, up, right, DIAL * (1.12 + .22 * Shapes.ease(beat)), .02 * (1 - beat), 0, Shapes.TAU,
                    Shapes.solid(CannonEffect.PALE), 1);
        }
        double least = (double) minTicks / fullTicks;
        for (int i = 0; i < TICKS; i++) {
            double part = (double) i / TICKS, angle = part * Shapes.TAU;
            boolean limit = Math.abs(part - least) < .5 / TICKS, passed = part < charge;
            double reach = limit ? .12 : i % 10 == 0 ? .075 : .035;
            shapes.line(Shapes.polar(centre, up, right, angle, DIAL + .04), Shapes.polar(centre, up, right, angle, DIAL + .04 + reach),
                    limit ? .007 : .004, limit ? .007 : .004,
                    passed ? Shapes.solid(limit ? CannonEffect.PALE : CannonEffect.MID) : 0x70000000 | CannonEffect.DARK, 0);
        }
    }

    private static void disc(Shapes shapes, Vec3 at, double radius, int argb, int lift) {
        shapes.ring(at, radius / 2, radius, argb, lift);
    }
}
