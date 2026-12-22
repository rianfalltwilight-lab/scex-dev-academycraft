package com.mohistmc.academy.energy.impl;

/** 没事做时停止每 tick 更新、等别人叫醒的东西：无线网络和节点连接。 */
@FunctionalInterface
public interface Sleeper {
    void wake();
}
