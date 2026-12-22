package com.mohistmc.academy.skill.cast;

/** 一个正在生效的技能为什么结束。 */
public enum EndReason {
    /** 技能自己到了头：时间到、资源不够、条件不再满足。 */
    FINISHED,
    /** 同一个技能重新开始，旧的一份让位。 */
    REPLACED,
    /** 没放出来就松键、客户端取消、换了键位或关掉能力。 */
    CANCELLED,
    /** 付不起维持消耗，或者施法条件没了。 */
    RESOURCE,
    /** 能力干扰器。 */
    INTERFERED,
    /** 过载到顶。 */
    OVERLOAD,
    /** 按能力激活键先结束正在生效的技能。 */
    ACTIVATE_KEY,
    // 下面这些是使用者自己离场，不是技能正常收尾。
    LOGOUT,
    DIMENSION,
    DEATH,
    RESPAWN,
    SERVER_STOP,
    /** 怪物死亡、消失或所在区块卸载。 */
    LEFT;

    /** 使用者离场：通常只收拾东西，不算一次正常结束。 */
    public boolean lifecycle() { return ordinal() >= LOGOUT.ordinal(); }
}
