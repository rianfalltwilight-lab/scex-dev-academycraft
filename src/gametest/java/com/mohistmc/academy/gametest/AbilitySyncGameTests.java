package com.mohistmc.academy.gametest;

import com.mohistmc.academy.network.SyncAbilityPacket;
import com.mohistmc.academy.skill.AbilityCategory;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.PlayerAbilityDataCodec;
import com.mohistmc.academy.skill.Skill;
import com.mohistmc.academy.skill.SkillRegistry;
import com.mohistmc.academy.skill.TeleportLocation;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** 玩家数据同步：客户端拿到的和服务端一样，而且没有多发。走真正的连接和数据包编码。 */
@GameTestHolder("academy")
@PrefixGameTestTemplate(false)
public final class AbilitySyncGameTests {
    private AbilitySyncGameTests() {}

    @GameTest(template = "empty")
    public static void randomChangesReachTheClientExactly(GameTestHelper helper) {
        try (Peer peer = new Peer(helper)) {
            for (int seed = 0; seed < 25; seed++) {
                Random random = new Random(seed);
                PlayerAbilityData server = new PlayerAbilityData(), client = new PlayerAbilityData();
                // 客户端手上原来就有别的内容，全量同步要把它们清掉。
                mutate(client, random);
                server.syncFullTo(peer.player);
                for (int round = 0; round < 120; round++) {
                    for (int i = random.nextInt(4); i >= 0; i--) mutate(server, random);
                    // 存档前会先按新的上限修正当前值，所以要在同步之前取。
                    CompoundTag expected = synced(server);
                    if (random.nextInt(20) == 0) server.syncFullTo(peer.player);
                    else server.syncTo(peer.player);
                    peer.receive(client);
                    if (!expected.equals(synced(client))) {
                        helper.fail("seed " + seed + " round " + round + ": server " + expected + " client " + synced(client));
                        return;
                    }
                }
            }
        }
        helper.succeed();
    }

    /** 只有服务端关心的键不比较。 */
    private static CompoundTag synced(PlayerAbilityData data) {
        CompoundTag tag = PlayerAbilityDataCodec.save(data);
        tag.remove("tutorial_item_granted");
        return tag;
    }

    private static void mutate(PlayerAbilityData data, Random random) {
        List<Skill> skills = SkillRegistry.getAllSkills();
        // 附属模组卸载后，它的技能和物品名还会留在存档里。
        String skill = random.nextInt(8) == 0 ? "gone_skill" : skills.get(random.nextInt(skills.size())).getId();
        String item = random.nextInt(4) == 0 ? "gone_mod:item_" + random.nextInt(50)
                : BuiltInRegistries.ITEM.getKey(BuiltInRegistries.ITEM.byId(random.nextInt(BuiltInRegistries.ITEM.size()))).toString();
        List<AbilityCategory> categories = List.copyOf(AbilityCategory.all());
        switch (random.nextInt(24)) {
            case 0 -> data.changeCategory(categories.get(random.nextInt(categories.size())));
            case 1 -> data.setPlayerLevel(random.nextInt(6));
            case 2 -> data.addLevelProgress(random.nextFloat());
            case 3 -> data.setCurrentCp(random.nextFloat() * 8000);
            case 4 -> data.setCurrentOverload(random.nextFloat() * 400);
            case 5 -> data.setOverloadLocked(random.nextBoolean());
            case 6 -> data.tryConsumeDynamic(random.nextFloat() * 200, random.nextFloat() * 50);
            case 7, 8 -> data.learnSkill(skill);
            case 9 -> data.unlearnSkill(skill);
            case 10 -> data.addProficiency(skill, random.nextFloat() * .1f);
            case 11 -> data.setCooldown(skill, random.nextInt(200));
            case 12 -> data.clearCooldown(skill);
            case 13 -> data.toggleAbilityActive();
            case 14 -> data.setCurrentPreset(random.nextInt(4));
            case 15 -> data.setSlot(random.nextInt(4), random.nextInt(4), random.nextInt(3) == 0 ? null : skill);
            case 16 -> data.setUsageResourceGrowth(random.nextFloat() * 1000, random.nextFloat() * 50);
            case 17 -> data.tutorial().markObtained(item);
            case 18 -> data.tutorial().activate("tutorial_" + random.nextInt(9));
            case 19 -> data.terminal().installApp("app_" + random.nextInt(9));
            case 20 -> data.terminal().addMedia("song_" + random.nextInt(9));
            case 21 -> { data.terminal().setInstalled(random.nextBoolean()); data.terminal().setMisakaId(random.nextInt(20000) - 1); }
            case 22 -> {
                if (!data.teleportLocations().remove(random.nextInt(6)))
                    data.teleportLocations().add(new TeleportLocation("家", "minecraft:overworld", random.nextInt(), 64.5, -3));
            }
            default -> { if (random.nextInt(8) == 0) data.reset(); else for (int i = 0; i < 25; i++) data.tick(); }
        }
    }

    /** 上限比实测略高：谁不小心把整份集合又塞进每次同步里，这里会失败。 */
    @GameTest(template = "empty")
    public static void unchangedDataIsNeverResent(GameTestHelper helper) {
        try (Peer peer = new Peer(helper)) {
            PlayerAbilityData data = new PlayerAbilityData();
            data.setCurrentAbility(AbilityCategory.ELECTROMASTER);
            data.setPlayerLevel(5);
            for (Skill skill : SkillRegistry.getSkillsByCategory(AbilityCategory.ELECTROMASTER)) data.learnSkill(skill.getId());
            BuiltInRegistries.ITEM.keySet().stream().limit(300).forEach(id -> data.tutorial().markObtained(id.toString()));
            data.syncFullTo(peer.player);
            check(helper, peer, 1100, "everything", null);

            data.syncTo(peer.player);
            if (peer.receive(new PlayerAbilityData()) != 0) { helper.fail("unchanged data was sent again"); return; }

            step(helper, peer, data, 24, List.of("obtained"), d -> d.tutorial().markObtained("minecraft:netherite_ingot"));
            step(helper, peer, data, 24, List.of("proficiency"), d -> d.addProficiency("railgun", .01f));
            step(helper, peer, data, 24, List.of("cp"), d -> d.setCurrentCp(100));
            step(helper, peer, data, 24, List.of("cooldowns"), d -> d.setCooldownRaw("railgun", 300));
            step(helper, peer, data, 55, List.of("presets"), d -> d.setSlot(1, 2, "railgun"));
            step(helper, peer, data, 20, List.of("current_preset"), d -> d.setCurrentPreset(1));
            data.resendPresetTo(peer.player);
            check(helper, peer, 20, "rejected preset switch", List.of("active", "current_preset"));
        }
        helper.succeed();
    }

    private static void step(GameTestHelper helper, Peer peer, PlayerAbilityData data, int maxBytes, List<String> fields,
                             Consumer<PlayerAbilityData> change) {
        change.accept(data);
        data.syncTo(peer.player);
        check(helper, peer, maxBytes, fields.toString(), fields);
    }

    /** @param fields 应当恰好包含的字段，null 表示全部 */
    private static void check(GameTestHelper helper, Peer peer, int maxBytes, String what, List<String> fields) {
        int bytes = peer.receive(new PlayerAbilityData());
        SyncAbilityPacket packet = peer.last;
        helper.assertTrue(fields == null ? packet.update().isFull() : packet.update().fields().equals(fields),
                what + " sent " + packet.update());
        helper.assertTrue(bytes > 0 && bytes <= maxBytes, what + " took " + bytes + " bytes, limit " + maxBytes);
    }

    private static final class Peer implements AutoCloseable {
        private final Connection connection = new Connection(PacketFlow.SERVERBOUND);
        private final EmbeddedChannel channel = new EmbeddedChannel(connection);
        final ServerPlayer player;
        SyncAbilityPacket last;

        Peer(GameTestHelper helper) {
            GameProfile profile = new GameProfile(UUID.randomUUID(), "ability-sync");
            var cookie = new CommonListenerCookie(profile, 0, ClientInformation.createDefault(), false, ConnectionType.NEOFORGE);
            player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), profile, cookie.clientInformation());
            NetworkRegistry.configureMockConnection(connection);
            player.server.getPlayerList().placeNewPlayer(connection, player, cookie);
            receive(new PlayerAbilityData());
        }

        /** 把发出来的包编码、解码再交给客户端那份数据，返回总字节数（含通道名）。 */
        int receive(PlayerAbilityData client) {
            channel.runPendingTasks();
            connection.flushChannel();
            channel.runPendingTasks();
            int bytes = 0;
            for (Object message; (message = channel.readOutbound()) != null; ReferenceCountUtil.release(message)) {
                if (!(message instanceof ClientboundCustomPayloadPacket packet) || !(packet.payload() instanceof SyncAbilityPacket)) continue;
                var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess(), ConnectionType.NEOFORGE);
                try {
                    ClientboundCustomPayloadPacket.GAMEPLAY_STREAM_CODEC.encode(buffer, packet);
                    bytes += buffer.readableBytes();
                    last = (SyncAbilityPacket) ClientboundCustomPayloadPacket.GAMEPLAY_STREAM_CODEC.decode(buffer).payload();
                    if (buffer.isReadable()) throw new IllegalStateException("unread bytes in " + last);
                    last.update().applyTo(client);
                } finally {
                    buffer.release();
                }
            }
            return bytes;
        }

        @Override
        public void close() {
            player.server.getPlayerList().remove(player);
            channel.finishAndReleaseAll();
        }
    }
}
