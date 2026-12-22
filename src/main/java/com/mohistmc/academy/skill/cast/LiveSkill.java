package com.mohistmc.academy.skill.cast;

import net.minecraft.world.entity.LivingEntity;

/**
 * 一个已经生效、会持续一段时间的技能。需要的状态就放在实现类自己的字段里，跟着对象一起消失；
 * 什么时候开始、每 tick 和结束都由 {@link LiveSkills} 统一管，技能不用再各自监听下线、死亡、换维度。
 */
public interface LiveSkill<E extends LivingEntity> {
    /** 每 tick 一次；返回 false 就以 {@link EndReason#FINISHED} 结束。 */
    boolean tick(E owner);

    /** 只会调用一次；调用时它已经不在 {@link LiveSkills} 里。 */
    default void end(E owner, EndReason reason) {}

    /** 这个原因会不会结束它。默认只有过载和激活键不会。 */
    default boolean endsOn(EndReason reason) {
        return reason != EndReason.OVERLOAD && reason != EndReason.ACTIVATE_KEY;
    }
}
