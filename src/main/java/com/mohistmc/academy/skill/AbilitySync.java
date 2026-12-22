package com.mohistmc.academy.skill;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.network.RegistryNames;
import com.mohistmc.academy.network.SafePayloadSender;
import com.mohistmc.academy.network.SyncAbilityPacket;
import com.mohistmc.academy.utils.TrackedMap;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.ToLongFunction;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * 把玩家数据发给他自己的客户端。只发变了的字段，集合只发变了的条目；全量就是“每个字段都变了”，走同一条路。
 *
 * <p>要多同步一样东西：在字段表末尾加一行，再提高 {@link AcademyCraft#NETWORK_PROTOCOL}。
 * 上限、回复速度这类能算出来的值不发，客户端收到后自己重算。
 */
@EventBusSubscriber(modid = AcademyCraft.MODID)
public final class AbilitySync {
    public static final int INTERVAL_TICKS = 5;

    /**
     * @param stamp 只要内容变了就会不同的数，用来判断要不要发
     * @param read  取出要发的内容，必须是以后不会再变的副本。单机时对象直接交给客户端，不经过编码。
     *              第二个参数是上次发送时的 stamp，没发过时是 {@link TrackedMap#NOTHING}
     * @param write 客户端原样放回去，不要顺带改别的字段
     */
    private record Field<T>(String name, ToLongFunction<PlayerAbilityData> stamp, Reader<T> read,
                            BiConsumer<PlayerAbilityData, T> write, StreamCodec<ByteBuf, T> codec) {
        void encode(ByteBuf buffer, Object value) { codec.encode(buffer, cast(value)); }
        void apply(PlayerAbilityData data, Object value) { write.accept(data, cast(value)); }
        @SuppressWarnings("unchecked")
        private T cast(Object value) { return (T) value; }
    }

    private interface Reader<T> {
        T read(PlayerAbilityData data, int known);
    }

    private static final StreamCodec<ByteBuf, String> NAME = ByteBufCodecs.STRING_UTF8;
    private static final StreamCodec<ByteBuf, Unit> NO_VALUE = StreamCodec.unit(Unit.INSTANCE);

    private static final Field<Boolean> ACTIVE =
            bool("active", PlayerAbilityData::isAbilityActive, PlayerAbilityData::setAbilityActive);
    private static final Field<Integer> CURRENT_PRESET =
            integer("current_preset", PlayerAbilityData::getCurrentPresetIndex, PlayerAbilityData::setCurrentPreset);

    /** 顺序就是包里的编号。变得最勤的放在前面，这样开头的标记通常只占一字节。 */
    private static final List<Field<?>> FIELDS = List.of(
            decimal("cp", d -> d.resources.cp, (d, v) -> d.resources.cp = v),
            decimal("overload", d -> d.resources.overload, (d, v) -> d.resources.overload = v),
            integer("cp_delay", d -> d.resources.cpDelay, (d, v) -> d.resources.cpDelay = v),
            integer("overload_delay", d -> d.resources.overloadDelay, (d, v) -> d.resources.overloadDelay = v),
            new Field<Map<String, Integer>>("cooldowns", d -> d.cooldowns.revision(),
                    (d, known) -> d.cooldowns.remaining(), (d, v) -> d.cooldowns.replace(v),
                    ByteBufCodecs.map(HashMap::new, RegistryNames.SKILL, ByteBufCodecs.VAR_INT)),
            map("proficiency", d -> d.progress.proficiency, RegistryNames.SKILL, ByteBufCodecs.FLOAT),
            decimal("level_exp", d -> d.progress.levelExp, (d, v) -> d.progress.levelExp = v),
            decimal("growth_cp", d -> d.resources.growthCp, (d, v) -> d.resources.growthCp = v),
            decimal("growth_overload", d -> d.resources.growthOverload, (d, v) -> d.resources.growthOverload = v),
            bool("locked", d -> d.resources.locked, (d, v) -> d.resources.locked = v),
            ACTIVE, CURRENT_PRESET,
            new Field<>("category", d -> d.hasAbility() ? d.progress.category.id().hashCode() : 0,
                    (d, known) -> d.hasAbility() ? d.progress.category.id() : "",
                    (d, v) -> d.progress.category = AbilityCategory.fromId(v), NAME),
            integer("level", d -> d.progress.level, (d, v) -> d.progress.level = v),
            map("learned", d -> d.progress.learned, RegistryNames.SKILL, NO_VALUE),
            new Field<>("presets", d -> d.presets.revision(), (d, known) -> d.presets.slots(),
                    (d, v) -> d.presets.setSlots(v), RegistryNames.SKILL.apply(ByteBufCodecs.list())),
            bool("dev_mode", PlayerAbilityData::isDevMode, PlayerAbilityData::setDevMode),
            bool("terminal", d -> d.terminal().isInstalled(), (d, v) -> d.terminal().setInstalled(v)),
            integer("misaka_id", d -> d.terminal().getMisakaId(), (d, v) -> d.terminal().setMisakaId(v)),
            map("apps", d -> d.terminal().apps(), NAME, NO_VALUE),
            map("media", d -> d.terminal().media(), NAME, NO_VALUE),
            map("obtained", d -> d.tutorial().obtained(), RegistryNames.ITEM, NO_VALUE),
            map("tutorials", d -> d.tutorial().activated(), NAME, NO_VALUE),
            new Field<>("locations", d -> d.teleportLocations().revision(),
                    (d, known) -> List.copyOf(d.teleportLocations().all()),
                    (d, v) -> d.teleportLocations().replace(v), TeleportLocations.CODEC));

    private static final int PRESET_MASK = 1 << FIELDS.indexOf(ACTIVE) | 1 << FIELDS.indexOf(CURRENT_PRESET);

    private static Field<Float> decimal(String name, Function<PlayerAbilityData, Float> get,
                                        BiConsumer<PlayerAbilityData, Float> set) {
        return new Field<>(name, d -> Float.floatToIntBits(get.apply(d)), (d, known) -> get.apply(d), set, ByteBufCodecs.FLOAT);
    }

    private static Field<Integer> integer(String name, Function<PlayerAbilityData, Integer> get,
                                        BiConsumer<PlayerAbilityData, Integer> set) {
        return new Field<>(name, get::apply, (d, known) -> get.apply(d), set, ByteBufCodecs.VAR_INT);
    }

    private static Field<Boolean> bool(String name, Function<PlayerAbilityData, Boolean> get,
                                        BiConsumer<PlayerAbilityData, Boolean> set) {
        return new Field<>(name, d -> get.apply(d) ? 1 : 0, (d, known) -> get.apply(d), set, ByteBufCodecs.BOOL);
    }

    private static <V> Field<TrackedMap.Delta<V>> map(String name, Function<PlayerAbilityData, TrackedMap<V>> get,
                                                      StreamCodec<ByteBuf, String> key, StreamCodec<ByteBuf, V> value) {
        return new Field<>(name, d -> get.apply(d).revision(), (d, known) -> get.apply(d).since(known),
                (d, delta) -> get.apply(d).apply(delta), TrackedMap.Delta.codec(key, value));
    }

    // ---------------------------------------------------------------- 服务端

    private final PlayerAbilityData data;
    /** 每个字段上次发出去时的 stamp；还没发过时是 null。 */
    private long[] sent;

    AbilitySync(PlayerAbilityData data) { this.data = data; }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % INTERVAL_TICKS == 0)
            player.getData(AcademyAttachments.PLAYER_ABILITY).syncTo(player);
    }

    void sendAll(ServerPlayer player) {
        sent = null;
        sendChanges(player);
    }

    void sendChanges(ServerPlayer player) { send(player, 0); }
    void resendPreset(ServerPlayer player) { send(player, PRESET_MASK); }

    /** 没发出去就不更新 {@link #sent}，下次会再试。 */
    private void send(ServerPlayer player, int forced) {
        int count = FIELDS.size(), mask = forced;
        for (int i = 0; i < count; i++)
            if (sent == null || sent[i] != FIELDS.get(i).stamp.applyAsLong(data)) mask |= 1 << i;
        if (mask == 0 || !SafePayloadSender.canSend(player, SyncAbilityPacket.TYPE)) return;
        long[] now = sent == null ? new long[count] : sent.clone();
        Object[] values = new Object[count];
        for (int i = 0; i < count; i++) {
            if ((mask & 1 << i) == 0) continue;
            Field<?> field = FIELDS.get(i);
            values[i] = field.read.read(data, sent == null ? TrackedMap.NOTHING : (int) sent[i]);
            now[i] = field.stamp.applyAsLong(data);
        }
        if (SafePayloadSender.send(player, new SyncAbilityPacket(new Update(values)))) sent = now;
    }

    // ---------------------------------------------------------------- 包的内容和客户端

    /** 一次同步的内容。下标是字段编号，没变的是 null；发出后不能再改。 */
    public static final class Update {
        public static final StreamCodec<ByteBuf, Update> CODEC = StreamCodec.ofMember(Update::write, Update::new);

        private final Object[] values;

        private Update(Object[] values) { this.values = values; }

        private Update(ByteBuf buffer) {
            this(new Object[FIELDS.size()]);
            int mask = VarInt.read(buffer);
            if (mask >>> values.length != 0) throw new DecoderException("Unknown ability fields: " + Integer.toBinaryString(mask));
            for (int i = 0; i < values.length; i++) if ((mask & 1 << i) != 0) values[i] = FIELDS.get(i).codec.decode(buffer);
        }

        private void write(ByteBuf buffer) {
            int mask = 0;
            for (int i = 0; i < values.length; i++) if (values[i] != null) mask |= 1 << i;
            VarInt.write(buffer, mask);
            for (int i = 0; i < values.length; i++) if (values[i] != null) FIELDS.get(i).encode(buffer, values[i]);
        }

        /** 直接改客户端手上的那份，不换对象，正在显示它的界面不用重新取。 */
        public void applyTo(PlayerAbilityData data) {
            for (int i = 0; i < values.length; i++) if (values[i] != null) FIELDS.get(i).apply(data, values[i]);
            data.recalculateMaxResources(false);
        }

        /** 是不是包含全部字段。 */
        public boolean isFull() { return fields().size() == FIELDS.size(); }

        /** 包含的字段名，用来排查和测试有没有多发。 */
        public List<String> fields() {
            List<String> names = new ArrayList<>();
            for (int i = 0; i < values.length; i++) if (values[i] != null) names.add(FIELDS.get(i).name);
            return names;
        }

        @Override
        public String toString() { return "Update" + fields(); }
    }
}
