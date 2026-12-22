package com.mohistmc.academy.skill;

/** 施法期间滚轮能调的数值范围，每格调 1，从最大值开始。选中的值随松键包发给服务端，由技能再校验。 */
public record ScrollRange(float minimum, float maximum) {}
