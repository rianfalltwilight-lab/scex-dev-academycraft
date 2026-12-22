package com.mohistmc.academy.world.block;

import java.util.function.Consumer;
import net.minecraft.world.level.block.entity.BlockEntity;

/** 机器在客户端每 tick 要做的事（现在只有循环音效），由客户端启动时装上。 */
public final class MachineClientTick {
    private static volatile Consumer<BlockEntity> action = machine -> {};

    private MachineClientTick() {}

    public static void install(Consumer<BlockEntity> clientAction) { action = clientAction; }

    static void run(BlockEntity machine) { action.accept(machine); }
}
