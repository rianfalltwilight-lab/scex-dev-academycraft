package com.mohistmc.academy.world.effect;

/** 光束的样子。粗细、颜色和淡入淡出都在客户端，服务端只说是哪一种。 */
public enum BeamStyle {
    RAILGUN,
    /** 原子崩坏主炮。 */
    MELTDOWN,
    LUCK, EXPERT, SMALL,
    /** 弹幕射向目标点的那一道。 */
    BARRAGE_PRE;

    /** 1.0.7 里磁轨炮和主炮的光束都存在这么多 tick。 */
    public static final int LIFE = 50;
}
