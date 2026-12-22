package com.mohistmc.academy.regression;

import com.mohistmc.academy.network.SyncAbilityPacket;
import com.mohistmc.academy.skill.PlayerAbilityData;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Counts actual emitted payloads, with their production codec size including the payload ID.
 * Does not claim TCP framing/compression bytes for the in-memory client connection. */
final class AbilitySyncWire {
    static boolean relevant(CustomPacketPayload payload) { return payload instanceof SyncAbilityPacket; }

    static boolean full(CustomPacketPayload payload) { return ((SyncAbilityPacket) payload).update().isFull(); }

    static List<String> fields(CustomPacketPayload payload) { return ((SyncAbilityPacket) payload).update().fields(); }

    static void apply(CustomPacketPayload payload, PlayerAbilityData client) { ((SyncAbilityPacket) payload).update().applyTo(client); }

    static int bytes(CustomPacketPayload payload) {
        var buffer = Unpooled.buffer();
        var again = Unpooled.buffer();
        try {
            ResourceLocation.STREAM_CODEC.encode(buffer, payload.type().id());
            int start = buffer.readableBytes();
            SyncAbilityPacket.STREAM_CODEC.encode(buffer, (SyncAbilityPacket) payload);
            int size = buffer.readableBytes();
            byte[] body = ByteBufUtil.getBytes(buffer, start, size - start);
            buffer.readerIndex(start);
            SyncAbilityPacket.STREAM_CODEC.encode(again, SyncAbilityPacket.STREAM_CODEC.decode(buffer));
            if (buffer.isReadable() || !java.util.Arrays.equals(body, ByteBufUtil.getBytes(again)))
                throw new IllegalStateException("production codec round trip failed");
            return size;
        } finally { buffer.release(); again.release(); }
    }

    static String summary(List<CustomPacketPayload> packets) {
        return "packets=" + packets + ", full=" + packets.stream().filter(AbilitySyncWire::full).count()
                + ", payloadBytes=" + packets.stream().mapToInt(AbilitySyncWire::bytes).sum();
    }
}
