package com.mohistmc.academy.world.block.entity;

import com.mohistmc.academy.AcademyCraft;
import java.util.ArrayList;
import java.util.List;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 机器的比较器输出变了，在 tick 末尾通知。工作中的机器每 tick 先用掉一点能量又被补满，
 * 输出会来回跳；只看最终值就不用通知。
 */
@EventBusSubscriber(modid = AcademyCraft.MODID)
public final class ComparatorUpdates {
    private static List<AcademyContainerBlockEntity> pending = new ArrayList<>(), sending = new ArrayList<>();

    private ComparatorUpdates() {}

    static void add(AcademyContainerBlockEntity machine) {
        pending.add(machine);
    }

    /** 排在最后：无线网络也在这个事件里输送能量。 */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onServerTick(ServerTickEvent.Post event) {
        flush();
    }

    /** 通知过程中又变化的机器留到下一 tick。 */
    public static void flush() {
        if (pending.isEmpty()) return;
        List<AcademyContainerBlockEntity> batch = pending;
        pending = sending;
        sending = batch;
        for (AcademyContainerBlockEntity machine : batch) machine.updateComparators();
        batch.clear();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        pending.clear();
    }
}
