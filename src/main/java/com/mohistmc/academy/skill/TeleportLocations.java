package com.mohistmc.academy.skill;

import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** 传送系“定点传送”存下的地点。 */
public final class TeleportLocations {
    public static final int MAX = 32;
    static final StreamCodec<ByteBuf, List<TeleportLocation>> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, TeleportLocation::name, ByteBufCodecs.STRING_UTF8, TeleportLocation::dimension,
            ByteBufCodecs.DOUBLE, TeleportLocation::x, ByteBufCodecs.DOUBLE, TeleportLocation::y,
            ByteBufCodecs.DOUBLE, TeleportLocation::z, TeleportLocation::new).apply(ByteBufCodecs.list(MAX));

    private final List<TeleportLocation> locations = new ArrayList<>();
    private int revision;

    int revision() { return revision; }
    public List<TeleportLocation> all() { return Collections.unmodifiableList(locations); }

    public boolean add(TeleportLocation location) {
        TeleportLocation safe = TeleportLocation.sanitize(location);
        if (safe == null || locations.size() >= MAX) return false;
        locations.add(safe);
        revision++;
        return true;
    }

    public boolean remove(int index) {
        if (index < 0 || index >= locations.size()) return false;
        locations.remove(index);
        revision++;
        return true;
    }

    void replace(List<TeleportLocation> next) {
        locations.clear();
        revision++;
        next.forEach(this::add);
    }

    void save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (TeleportLocation location : locations) {
            CompoundTag entry = new CompoundTag();
            entry.putString("name", location.name());
            entry.putString("dimension", location.dimension());
            entry.putDouble("x", location.x());
            entry.putDouble("y", location.y());
            entry.putDouble("z", location.z());
            list.add(entry);
        }
        tag.put("teleport_locations", list);
    }

    /** 只看前 {@link #MAX} 条，其中不合法的跳过。 */
    void load(CompoundTag tag) {
        ListTag list = tag.getList("teleport_locations", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(list.size(), MAX); i++) {
            CompoundTag entry = list.getCompound(i);
            add(new TeleportLocation(entry.getString("name"), entry.getString("dimension"),
                    entry.getDouble("x"), entry.getDouble("y"), entry.getDouble("z")));
        }
    }
}
