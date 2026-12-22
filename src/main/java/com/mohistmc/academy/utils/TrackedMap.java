package com.mohistmc.academy.utils;

import io.netty.buffer.ByteBuf;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import org.jetbrains.annotations.Nullable;

/**
 * 以名字为键的小表，记得每一项是第几次改动时变的，所以能只取出某次之后变了的部分。
 * 用来存玩家数据里会越攒越多、又要同步给客户端的集合。
 *
 * <p>空白或过长的名字、超出上限的新条目都不会存进来。按加入的先后排列。
 */
public final class TrackedMap<V> {
    /** 传给 {@link #since}：对方什么都还没有。 */
    public static final int NOTHING = -1;
    public static final int MAX_KEY_LENGTH = 128;

    private record Entry<V>(V value, int changedAt) {}

    private final Map<String, Entry<V>> entries = new LinkedHashMap<>();
    private final int maxSize;
    private int revision;
    private int shrunkAt;

    public TrackedMap(int maxSize) {
        this.maxSize = maxSize;
    }

    /** 每次有内容变化就加一；相等说明内容没变。 */
    public int revision() { return revision; }
    public int size() { return entries.size(); }
    public boolean contains(String key) { return entries.containsKey(key); }
    public Set<String> keys() { return Collections.unmodifiableSet(entries.keySet()); }

    public @Nullable V get(String key) {
        Entry<V> entry = entries.get(key);
        return entry == null ? null : entry.value;
    }

    /** 返回内容是否变了；没收下或和原来一样都是 false。 */
    public boolean put(String key, V value) {
        Entry<V> old = entries.get(key);
        if (old == null ? !validKey(key) || entries.size() >= maxSize : old.value.equals(value)) return false;
        entries.put(key, new Entry<>(value, ++revision));
        return true;
    }

    public boolean remove(String key) {
        if (entries.remove(key) == null) return false;
        shrunkAt = ++revision;
        return true;
    }

    public void clear() {
        if (entries.isEmpty()) return;
        entries.clear();
        shrunkAt = ++revision;
    }

    public static boolean validKey(@Nullable String key) {
        return key != null && !key.isBlank() && key.length() <= MAX_KEY_LENGTH;
    }

    /** 全部名字，用来写进存档。 */
    public ListTag saveKeys() {
        ListTag list = new ListTag();
        for (String key : entries.keySet()) list.add(StringTag.valueOf(key));
        return list;
    }

    /** 对方有第 {@code known} 次改动时的内容，还差哪些。之后删过东西就整份重发。 */
    public Delta<V> since(int known) {
        boolean replace = known < shrunkAt || known == NOTHING;
        Map<String, V> changed = new LinkedHashMap<>();
        entries.forEach((key, entry) -> {
            if (replace || entry.changedAt > known) changed.put(key, entry.value);
        });
        return new Delta<>(replace, changed);
    }

    public void apply(Delta<V> delta) {
        if (delta.replace) clear();
        delta.entries.forEach(this::put);
    }

    /** @param replace 先清空再放入，否则只覆盖或添加 */
    public record Delta<V>(boolean replace, Map<String, V> entries) {
        public static <V> StreamCodec<ByteBuf, Delta<V>> codec(StreamCodec<ByteBuf, String> key,
                                                              StreamCodec<ByteBuf, V> value) {
            return StreamCodec.composite(ByteBufCodecs.BOOL, Delta::replace,
                    ByteBufCodecs.map(LinkedHashMap::new, key, value), Delta::entries, Delta::new);
        }
    }
}
