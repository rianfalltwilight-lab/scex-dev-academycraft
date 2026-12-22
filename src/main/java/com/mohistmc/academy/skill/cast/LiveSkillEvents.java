package com.mohistmc.academy.skill.cast;

import com.mohistmc.academy.AcademyCraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 使用者离场时结束他身上所有的技能，全模组只在这里监听。死亡走
 * {@link com.mohistmc.academy.skill.ConfirmedAbilityDeath}，过载、干扰和玩家的 tick 走
 * {@link com.mohistmc.academy.skill.SkillEventHandler}。
 */
@EventBusSubscriber(modid = AcademyCraft.MODID)
final class LiveSkillEvents {
    private LiveSkillEvents() {}

    // 先结束技能，其他监听随后同步资料、清冷却时才能看到收尾的结果。
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void logout(PlayerEvent.PlayerLoggedOutEvent event) { LiveSkills.endAll(event.getEntity(), EndReason.LOGOUT); }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        LiveSkills.endAll(event.getEntity(), EndReason.DIMENSION);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void respawn(PlayerEvent.PlayerRespawnEvent event) { LiveSkills.endAll(event.getEntity(), EndReason.RESPAWN); }

    @SubscribeEvent
    static void leave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof LivingEntity living
                && !(living instanceof ServerPlayer)) LiveSkills.left(living);
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) { LiveSkills.tickMobs(); }

    /** 这时玩家还没存盘，步行速度、飞行权限之类的改动来得及还原。 */
    @SubscribeEvent
    static void stopping(ServerStoppingEvent event) { LiveSkills.stopAll(); }
}
