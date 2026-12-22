package com.mohistmc.academy.energy.impl;

/** 外观会显示有没有连上网络的节点；连接变化后调用。 */
public interface ShowsConnection {
    void refreshConnectionState();
}
