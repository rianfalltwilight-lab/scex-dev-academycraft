package com.mohistmc.academy.world.effect;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.network.AttachedEffectEndPacket;
import com.mohistmc.academy.network.AttachedEffectPacket;
import com.mohistmc.academy.skill.cast.ServerScoped;
import com.mohistmc.academy.utils.SafePayloadSender;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * 正在播放的绑定特效。看得见主人的玩家（和主人自己）各收到一次开始、一次结束，中间不占流量；
 * 后来才看见主人的玩家补发一次，带上已经过了多久。主人离开世界时客户端会自己收掉，这里只要忘记它。
 */
@EventBusSubscriber(modid = AcademyCraft.MODID)
public final class AttachedEffects {
    private static final List<Handle> LIVE = ServerScoped.track(new ArrayList<>());
    private static int lastId;

    /** 一个正在播放的特效，由放出它的技能保管。 */
    public static final class Handle {
        private final Entity owner;
        private final AttachedEffect effect;
        private final int id;
        private final long since;

        private Handle(Entity owner, AttachedEffect effect) {
            this.owner = owner;
            this.effect = effect;
            this.id = ++lastId;
            this.since = owner.level().getGameTime();
        }

        public AttachedEffect effect() { return effect; }

        /** 可以重复调用。 */
        public void stop() {
            if (LIVE.remove(this)) broadcast(owner, new AttachedEffectEndPacket(id));
        }

        private AttachedEffectPacket packet() {
            int age = (int) Math.min(owner.level().getGameTime() - since, Integer.MAX_VALUE);
            return new AttachedEffectPacket(owner.getId(), id, age, effect);
        }
    }

    private AttachedEffects() {}

    public static Handle start(Entity owner, AttachedEffect effect) {
        var handle = new Handle(owner, effect);
        LIVE.add(handle);
        broadcast(owner, handle.packet());
        return handle;
    }

    /** 停掉这个实体身上的一种特效。怪物施法没有地方存 {@link Handle}，用这个收尾。 */
    public static void stop(Entity owner, Class<? extends AttachedEffect> kind) {
        for (Handle handle : List.copyOf(LIVE))
            if (handle.owner == owner && kind.isInstance(handle.effect)) handle.stop();
    }

    /** 这个实体身上正在播放的特效。 */
    public static List<AttachedEffect> of(Entity owner) {
        return LIVE.stream().filter(handle -> handle.owner == owner).map(Handle::effect).toList();
    }

    private static void broadcast(Entity owner, CustomPacketPayload packet) {
        if (owner instanceof ServerPlayer self) SafePayloadSender.send(self, packet);
        if (owner.level() instanceof ServerLevel level)
            for (ServerPlayer viewer : level.getChunkSource().chunkMap.getPlayersWatching(owner))
                SafePayloadSender.send(viewer, packet);
    }

    @SubscribeEvent
    public static void startTracking(PlayerEvent.StartTracking event) {
        if (LIVE.isEmpty() || !(event.getEntity() instanceof ServerPlayer viewer)) return;
        for (Handle handle : LIVE) if (handle.owner == event.getTarget()) SafePayloadSender.send(viewer, handle.packet());
    }

    @SubscribeEvent
    public static void left(EntityLeaveLevelEvent event) {
        if (!LIVE.isEmpty() && !event.getLevel().isClientSide()) LIVE.removeIf(handle -> handle.owner == event.getEntity());
    }
}
