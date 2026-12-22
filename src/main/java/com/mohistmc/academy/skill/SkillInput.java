package com.mohistmc.academy.skill;

/** 按键怎么触发技能。由技能声明，客户端据此发包；服务端不靠它授权。 */
public enum SkillInput {
    /** 按下就放。 */
    PRESS,
    /** 按住蓄力，松键释放。 */
    HOLD,
    /** 按一下开始，再按一下结束，中间一直算在施法。 */
    TOGGLE,
    /** 按键交给客户端自己的界面或操作模式，见 {@code client.skill.ClientSkill#press}。 */
    CLIENT
}
