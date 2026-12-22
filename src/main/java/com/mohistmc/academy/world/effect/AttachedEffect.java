package com.mohistmc.academy.world.effect;

import net.minecraft.world.phys.Vec3;

/** 绑在一个实体身上、一直跟着它的特效。由 {@link AttachedEffects} 开始和结束，每一帧怎么画由客户端决定。 */
public sealed interface AttachedEffect {
    /** 光盾，挡在主人视线前方。 */
    record Shield() implements AttachedEffect {}

    /** 从主人手边射出、指向视线前方的采矿光束。 */
    record MineRay(BeamStyle style) implements AttachedEffect {}

    /** 背后的四道旋风，用 {@code chargeTicks} 渐显，结束后再淡出一小会儿。 */
    record StormWing(int chargeTicks) implements AttachedEffect {}

    /** 停在主人身边 {@code offset} 处的电子球；{@code life} 为 0 表示一直在，直到被叫停。 */
    record ElectronBall(Vec3 offset, int life) implements AttachedEffect {}

    /** 粒机波形炮蓄力：{@code balls} 颗电子球绕着视线收紧，{@code minTicks} 起可以释放，{@code fullTicks} 蓄满。 */
    record CannonCharge(int balls, int minTicks, int fullTicks) implements AttachedEffect {}
}
