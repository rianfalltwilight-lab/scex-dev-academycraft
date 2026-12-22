package com.mohistmc.academy.energy.impl;

import com.mohistmc.academy.energy.api.block.IWirelessMatrix;

/** 自己也存着网络名称、密码和“已初始化”标记的矩阵；{@link WirelessSystem#reconcileMatrixNetwork} 让两边保持一致。 */
public interface StoredMatrix extends IWirelessMatrix {
    boolean isInitialized();
    void setInitialized(boolean initialized);
    /** 核心和板子是否足够建立网络。 */
    boolean hasInitializationMaterials();
    String getSSID();
    void setSSID(String ssid);
    String getPassword();
    void setPassword(String password);
}
