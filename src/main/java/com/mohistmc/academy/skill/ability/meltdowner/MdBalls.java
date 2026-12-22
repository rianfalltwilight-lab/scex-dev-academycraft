package com.mohistmc.academy.skill.ability.meltdowner;

import com.mohistmc.academy.entity.MdBallEntity;
import com.mohistmc.academy.world.AcademyEntities;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** 一次施法里绕着施法者转的电子球；玩家和怪物共用。 */
final class MdBalls {
    private final List<MdBallEntity> balls = new ArrayList<>();

    int size() { return balls.size(); }

    boolean isEmpty() { return balls.isEmpty(); }

    List<MdBallEntity> all() { return balls; }

    /** 再放出一个；{@code atFeet} 表示从施法者脚下出现，否则留在球自己随机出的轨道上。 */
    void spawn(LivingEntity caster, boolean atFeet) {
        MdBallEntity ball = AcademyEntities.MD_BALL.get().create(caster.level());
        if (ball == null) return;
        ball.bind(caster.getUUID(), balls.size(), false);
        if (atFeet) ball.setPos(caster.position());
        if (caster.level().addFreshEntity(ball)) balls.add(ball);
    }

    MdBallEntity takeRandom(LivingEntity caster) {
        return balls.remove(caster.getRandom().nextInt(balls.size()));
    }

    /** 射线从球的位置射出；球已经没了就从眼睛射出。 */
    static Vec3 muzzle(MdBallEntity ball, LivingEntity caster) {
        return ball.isRemoved() ? caster.getEyePosition() : ball.position();
    }

    void discard() {
        balls.forEach(Entity::discard);
        balls.clear();
    }
}
