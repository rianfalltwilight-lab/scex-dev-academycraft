package com.mohistmc.academy.world.block;

/** 比较器读机器时的输出：蓄能比例换成 0–15，和箱子一样，只要不是空的就至少是 1。 */
public final class MachineComparator {
    private MachineComparator() {}

    public static int signal(double stored, double max) {
        double energy = Math.floor(stored), full = Math.floor(max);
        if (!(energy > 0) || !(full > 0)) return 0;
        return energy >= full ? 15 : 1 + (int) (14 * energy / full);
    }
}
