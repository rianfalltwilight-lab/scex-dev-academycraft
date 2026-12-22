package com.mohistmc.academy.energy.impl;

/**
 * 自己一有变化就会叫醒无线网络的机器。
 *
 * <p>只有全部端点都实现了它，网络才会休眠。别的模组直接实现 {@code IWirelessNode} 等接口的方块不会通知变化，
 * 连着它们的网络仍然每 tick 更新，和以前一样。继承本模组机器的类改了能量也要调用 {@code setChanged()}，
 * 这本来就是存档的要求。</p>
 */
public interface SleepAware {
    /** 下一次变化（能量、物品、设置，或者被移除、卸载）时叫醒 {@code sleeper} 一次。 */
    void wakeOnChange(Sleeper sleeper);

    /** 端点已加载并且会通知变化时登记 {@code sleeper} 并返回 true；返回 false 就不能休眠。 */
    static boolean watch(Object endpoint, Sleeper sleeper) {
        if (!(endpoint instanceof SleepAware machine)) return false;
        machine.wakeOnChange(sleeper);
        return true;
    }
}
