package com.mohistmc.academy.world.effect;

import com.mohistmc.academy.network.SkillEffectPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** 技能在世界里放一次的特效。服务端只说发生了什么，画成什么样由客户端决定。 */
public sealed interface SkillEffect {
    /** {@link Cannon#caster} 没有施法者时的值。 */
    int NOBODY = -1;

    /**
     * 粒机波形炮轰出的光束，起止和半径与伤害判定一致。
     * {@code power} 是蓄力程度（0 到 1）；被反射回去的光束没有施法者。
     */
    record Cannon(int caster, Vec3 from, Vec3 to, float radius, float power) implements SkillEffect {}

    /**
     * 矢量反射弹开了一样东西。{@code incoming} 是来的方向，{@code outgoing} 是弹回去的方向，长度是飞多远；
     * {@code strikes} 表示终点有目标挨打。
     */
    record Reflection(Vec3 at, Vec3 incoming, Vec3 outgoing, boolean strikes) implements SkillEffect {}

    /** 一个生物从 {@code from} 传送到 {@code to}，都是脚的位置。 */
    record Blink(int entity, Vec3 from, Vec3 to) implements SkillEffect {}

    /** 发给看得见任意一端的玩家。 */
    static void play(ServerLevel level, SkillEffect effect) {
        Vec3 a, b;
        switch (effect) {
            case Cannon cannon -> { a = cannon.from; b = cannon.to; }
            case Reflection reflection -> { a = reflection.at; b = reflection.at; }
            case Blink blink -> { a = blink.from; b = blink.to; }
        }
        EffectViewers.inView(level, new SkillEffectPacket(effect), a, b);
    }
}
