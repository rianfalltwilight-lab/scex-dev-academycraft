package com.mohistmc.academy.skill;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.network.LearnSkillPacket;
import com.mohistmc.academy.network.RequestNodesPacket;
import com.mohistmc.academy.network.DevLearningSessionManager;
import com.mohistmc.academy.network.ConnectToNodePacket;
import com.mohistmc.academy.network.LocationTeleportActionPacket;
import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.LiveSkills;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = AcademyCraft.MODID)
public class SkillEventHandler {

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        PlayerAbilityData data = event.getEntity().getData(AcademyAttachments.PLAYER_ABILITY);
        if (event.getEntity() instanceof ServerPlayer player) data.setCreativeExempt(player.isCreative());
        data.applyAttributes(event.getEntity());
        data.tick(); // 服务端和客户端都递减冷却
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        if (data.consumeOverloadTrigger()) {
            onOverloaded(player, data);
        } else {
            DevLearningSessionManager.tick(player);
            DevLearningSessionManager.clearExpired(player);
            LocationTeleportActionPacket.clearExpired(player);
        }
        if (AbilityInterferenceService.isInterfered(player)) {
            LiveSkills.endAll(player, EndReason.INTERFERED);
            LocationTeleportActionPacket.forgetPlayer(player.getUUID());
        }
        LiveSkills.tick(player);
    }

    /** Keep the creative exemption current before any packet of the next tick is handled. */
    @SubscribeEvent
    public static void onGameModeChange(PlayerEvent.PlayerChangeGameModeEvent event) {
        event.getEntity().getData(AcademyAttachments.PLAYER_ABILITY)
                .setCreativeExempt(event.getNewGameMode() == net.minecraft.world.level.GameType.CREATIVE);
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            sp.getData(AcademyAttachments.PLAYER_ABILITY).setCreativeExempt(sp.isCreative());
            LearnSkillPacket.syncToClient(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        com.mohistmc.academy.network.SwitchPresetPacket.forget(event.getEntity().getUUID());
        RequestNodesPacket.forgetPlayer(event.getEntity().getUUID());
        ConnectToNodePacket.forgetPlayer(event.getEntity().getUUID());
        DevLearningSessionManager.clear(event.getEntity().getUUID());
        LocationTeleportActionPacket.forgetPlayer(event.getEntity().getUUID());
        com.mohistmc.academy.network.PayloadRateLimiter.forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) LearnSkillPacket.syncToClient(player);
        LocationTeleportActionPacket.forgetPlayer(event.getEntity().getUUID());
        DevLearningSessionManager.clear(event.getEntity().getUUID());
    }

    static void onConfirmedDeath(ServerPlayer player) {
        com.mohistmc.academy.network.TeleportChunkRequests.cancel(player.getUUID());
        LocationTeleportActionPacket.forgetPlayer(player.getUUID());
        DevLearningSessionManager.clear(player.getUUID());
    }

    /**
     * CPData.Events.playerDeath + CooldownData.onPlayerDead. ConfirmedAbilityDeath calls this after
     * every runtime cleanup (some of which set cooldowns) and before the copyOnDeath clone, so the
     * respawned player inherits full CP, no overload, no cooldowns and an inactive ability.
     */
    public static void resetOnDeath(ServerPlayer player) {
        PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
        data.recoverAll();
        data.clearCooldowns();
        if (data.isAbilityActive()) {
            data.setAbilityActive(false);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                    new com.mohistmc.academy.api.event.AbilityEvents.Deactivate(player));
        }
        data.syncTo(player);
    }

    /** CPData.Events.playerWakeup: only a full night's sleep (the server waking everyone) restores. */
    @SubscribeEvent
    public static void onPlayerWakeUp(net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || event.wakeImmediately() || event.updateLevel()) return;
        PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
        if (!data.hasAbility()) return;
        data.recoverAll();
        data.syncTo(player);
    }

    /**
     * Legacy activation-key priority: while the ability is on, a short V press first ends a
     * live special mode or held skill ({@code terminatesContext} / {@code abortDelegates}),
     * and only toggles the ability when nothing is running.  Returns whether anything ended.
     */
    public static boolean endSpecialFromActivateKey(ServerPlayer player) {
        return LiveSkills.endAll(player, EndReason.ACTIVATE_KEY);
    }

    /** ContextManager.__onOverload: reaching maximum overload disposes every live context. */
    private static void onOverloaded(ServerPlayer player, PlayerAbilityData data) {
        LiveSkills.endAll(player, EndReason.OVERLOAD);
        LocationTeleportActionPacket.forgetPlayer(player.getUUID());
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new com.mohistmc.academy.api.event.AbilityEvents.Overloaded(
                player, data.getCurrentOverload(), data.getMaxOverload()));
        data.syncTo(player);
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            DevLearningSessionManager.clear(sp.getUUID());
            sp.getData(AcademyAttachments.PLAYER_ABILITY).setCreativeExempt(sp.isCreative());
            // The dead entity keeps ticking until respawn; drop any cooldown a cleanup set then.
            if (!event.isEndConquered()) sp.getData(AcademyAttachments.PLAYER_ABILITY).clearCooldowns();
            LearnSkillPacket.syncToClient(sp);
        }
    }
}
