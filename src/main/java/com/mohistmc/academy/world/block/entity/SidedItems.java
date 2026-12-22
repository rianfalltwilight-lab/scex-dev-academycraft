package com.mohistmc.academy.world.block.entity;

import net.minecraft.core.Direction;
import net.neoforged.neoforge.items.IItemHandler;

/** 机器各个面看到的物品栏。{@code internal} 给不指定面的调用者（例如信息显示模组）。 */
record SidedItems(IItemHandler top, IItemHandler side, IItemHandler bottom, IItemHandler internal) {
    /** 只有一个充电槽的发电机：上面和侧面放入，下面取走充满的。 */
    static SidedItems charging(AcademyContainerBlockEntity machine) {
        IItemHandler input = MachineAutomationItems.chargingSlot(machine, Direction.UP, () -> true);
        return new SidedItems(input, input,
                MachineAutomationItems.chargingSlot(machine, Direction.DOWN, () -> true),
                MachineAutomationItems.chargingSlot(machine, null, () -> true));
    }

    IItemHandler get(Direction direction) {
        if (direction == null) return internal;
        return direction == Direction.UP ? top : direction == Direction.DOWN ? bottom : side;
    }
}
