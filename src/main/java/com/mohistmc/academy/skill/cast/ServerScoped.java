package com.mohistmc.academy.skill.cast;

import com.mohistmc.academy.AcademyCraft;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** 挂在世界里、不属于某个使用者的效果列表。停服时统一清空，单人游戏换存档不会带过去。 */
@EventBusSubscriber(modid = AcademyCraft.MODID)
public final class ServerScoped {
    private static final List<Collection<?>> ALL = new ArrayList<>();

    private ServerScoped() {}

    /** 登记一个集合，原样返回，写在静态字段的初始化里。 */
    public static synchronized <C extends Collection<?>> C track(C collection) {
        ALL.add(collection);
        return collection;
    }

    @SubscribeEvent
    public static synchronized void stopped(ServerStoppedEvent event) { ALL.forEach(Collection::clear); }
}
