package com.mohistmc.academy.gametest.recheck;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/** A real ServerPlayer with the production login/remove event path; never overrides hurt/die/tick. */
public final class RecheckPlayers {
    private RecheckPlayers() {}

    public static Session connect(GameTestHelper helper) {
        return connect(helper, new GameProfile(UUID.randomUUID(), "Recheck" + UUID.randomUUID().toString().substring(0, 8)));
    }

    public static Session connect(GameTestHelper helper, GameProfile profile) {
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(),
                profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        player.setPos(origin.getX() + 2.5, origin.getY() + 2, origin.getZ() + 2.5);
        player.setYRot(0); player.setXRot(0);
        if (player.getClass() != ServerPlayer.class || player.isFakePlayer()
                || helper.getLevel().getServer().getPlayerList().getPlayer(player.getUUID()) != player) {
            throw new IllegalStateException("fixture must register an unmodified real ServerPlayer");
        }
        // The production connection tick drives ServerPlayer.doTick and therefore PlayerTick events.
        helper.getLevel().getServer().getConnection().getConnections().add(connection);
        return new Session(player, connection, channel);
    }

    public static final class Session implements AutoCloseable {
        private final ServerPlayer player;
        private final Connection connection;
        private final EmbeddedChannel channel;
        private boolean closed;
        private Session(ServerPlayer player, Connection connection, EmbeddedChannel channel) { this.player = player; this.connection = connection; this.channel = channel; }
        public ServerPlayer player() { return player; }
        public Connection connection() { return connection; }
        /** 取走并返回到目前为止发给这个玩家的所有包。 */
        public java.util.List<Object> drainPackets() {
            // 服务端把一个 tick 里的包攒到最后才写出去。
            connection.flushChannel();
            var sent = new java.util.ArrayList<Object>();
            for (Object message; (message = channel.readOutbound()) != null; ) sent.add(message);
            return sent;
        }
        /** 从现在起记录这几种消息，并让玩家的视野移到当前位置，和真正走过来一样。 */
        public void listen(CustomPacketPayload.Type<?>... types) {
            var channels = ChannelAttributes.getOrCreateAdHocChannels(connection);
            for (var type : types) channels.add(type.id());
            player.serverLevel().getChunkSource().move(player);
            drainPackets();
        }
        /** 取走到目前为止收到的消息，只返回这一种。 */
        public <T extends CustomPacketPayload> java.util.List<T> received(Class<T> type) {
            return drainPackets().stream().filter(ClientboundCustomPayloadPacket.class::isInstance)
                    .map(packet -> ((ClientboundCustomPayloadPacket) packet).payload())
                    .filter(type::isInstance).map(type::cast).toList();
        }
        @Override public void close() {
            if (closed) return;
            closed = true;
            // Production PlayerList.remove fires logout before saving inventory/attachments.
            if (player.server.getPlayerList().getPlayer(player.getUUID()) == player) player.server.getPlayerList().remove(player);
            player.server.getConnection().getConnections().remove(connection);
            channel.finishAndReleaseAll();
        }
    }
}



