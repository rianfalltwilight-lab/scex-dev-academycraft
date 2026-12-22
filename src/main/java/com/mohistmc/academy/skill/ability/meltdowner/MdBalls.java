package com.mohistmc.academy.skill.ability.meltdowner;

import com.mohistmc.academy.world.effect.AttachedEffect;
import com.mohistmc.academy.world.effect.AttachedEffects;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** 一次施法里绕着施法者转的电子球；玩家和怪物共用。 */
final class MdBalls {
    /** 一个球：施法者身边一个固定偏移的位置，射线从这里射出；画面由客户端负责。 */
    static final class Ball {
        private final LivingEntity caster;
        private final Level level;
        private final Vec3 offset;
        private final AttachedEffects.Handle visual;
        /** 从脚下出现的球，在这一 tick 里还没飞到自己的位置。 */
        private final long atFeetUntil;

        /** {@code life} 为 0 表示一直在，直到 {@link #discard}。 */
        Ball(LivingEntity caster, int life, boolean atFeet) {
            this.caster = caster;
            level = caster.level();
            offset = orbit(caster.getYRot(), level.random);
            visual = AttachedEffects.start(caster, new AttachedEffect.ElectronBall(offset, life));
            atFeetUntil = atFeet ? level.getGameTime() : -1;
        }

        /** 施法者前方 81 度以内，近处随机一点。 */
        private static Vec3 orbit(float yaw, RandomSource random) {
            float theta = (float) (-yaw / 180 * Math.PI + (random.nextFloat() * .9f - .45f) * Math.PI);
            float range = .8f + random.nextFloat() * .5f;
            return new Vec3((float) Math.sin(theta) * range, .4f + random.nextFloat() * 1.4f, (float) Math.cos(theta) * range);
        }

        Level level() { return level; }

        Vec3 position() {
            return level.getGameTime() == atFeetUntil ? caster.position() : caster.position().add(offset);
        }

        void discard() { visual.stop(); }
    }

    private final List<Ball> balls = new ArrayList<>();

    int size() { return balls.size(); }

    boolean isEmpty() { return balls.isEmpty(); }

    List<Ball> all() { return balls; }

    /** 再放出一个；{@code atFeet} 表示从施法者脚下出现，否则直接出现在自己随机出的位置。 */
    void spawn(LivingEntity caster, boolean atFeet) { balls.add(new Ball(caster, 0, atFeet)); }

    Ball takeRandom(LivingEntity caster) { return balls.remove(caster.getRandom().nextInt(balls.size())); }

    void discard() {
        balls.forEach(Ball::discard);
        balls.clear();
    }
}
