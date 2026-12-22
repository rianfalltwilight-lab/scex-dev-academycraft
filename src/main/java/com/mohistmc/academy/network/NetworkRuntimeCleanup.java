package com.mohistmc.academy.network;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.utils.PayloadRateLimiter;
import java.util.UUID;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** Integrated-server restart safety for process-static request and limiter ledgers. */
@EventBusSubscriber(modid = AcademyCraft.MODID)
public final class NetworkRuntimeCleanup {
    private NetworkRuntimeCleanup() {}

    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        PayloadRateLimiter.clearAll();
        RequestNodesPacket.clearAll();
        RequestMatrixNetworksPacket.clearAll();
        SwitchPresetPacket.clearAll();
        LocationTeleportActionPacket.clearAll();
        ConnectToNodePacket.clearAll();
        MatrixNodesPacket.clearAll();
        DevLearningSessionManager.clearAll();
        FreqTransmitterSessionManager.clearAll();
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID player = event.getEntity().getUUID();
        PayloadRateLimiter.forget(player);
        RequestNodesPacket.forgetPlayer(player);
        RequestMatrixNetworksPacket.forgetPlayer(player);
        SwitchPresetPacket.forget(player);
        LocationTeleportActionPacket.forgetPlayer(player);
        ConnectToNodePacket.forgetPlayer(player);
        MatrixNodesPacket.clearPlayer(player);
        DevLearningSessionManager.clear(player);
        FreqTransmitterSessionManager.clearPlayer(player);
    }

    @SubscribeEvent public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        UUID player = event.getEntity().getUUID();
        LocationTeleportActionPacket.forgetPlayer(player);
        DevLearningSessionManager.clear(player);
        FreqTransmitterSessionManager.clearPlayer(player);
    }
}
