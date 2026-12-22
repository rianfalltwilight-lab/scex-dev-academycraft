package com.mohistmc.academy.client.effect;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;

/** 客户端正在播放的一类特效。换了世界就清空；超过上限时丢掉最早的，混战时也不会无限增长。 */
public final class ActiveEffects<E> {
    private final List<E> effects = new ArrayList<>();
    private final int limit;
    private Object level;

    public ActiveEffects(int limit) { this.limit = limit; }

    /** 当前世界里的特效；换世界后第一次用到时才清空旧的，所以刚进世界就收到的特效不会丢。 */
    public List<E> all() {
        Object current = Minecraft.getInstance().level;
        if (current != level) {
            level = current;
            effects.clear();
        }
        return effects;
    }

    public void add(E effect) {
        List<E> effects = all();
        if (level == null) return;
        if (effects.size() >= limit) effects.removeFirst();
        effects.add(effect);
    }

    /** 每个客户端 tick 调用一次；{@code advance} 返回 false 的特效就此结束。暂停时不动。 */
    public void tick(Predicate<E> advance) {
        List<E> effects = all();
        if (!effects.isEmpty() && !Minecraft.getInstance().isPaused()) effects.removeIf(effect -> !advance.test(effect));
    }
}
