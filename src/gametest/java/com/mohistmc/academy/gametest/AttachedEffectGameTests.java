package com.mohistmc.academy.gametest;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.gametest.recheck.RecheckPlayers;
import com.mohistmc.academy.network.AttachedEffectEndPacket;
import com.mohistmc.academy.network.AttachedEffectPacket;
import com.mohistmc.academy.world.effect.AttachedEffect;
import com.mohistmc.academy.world.effect.AttachedEffects;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 跟随特效发给谁、发几次。 */
@GameTestHolder(AcademyCraft.MODID)
@PrefixGameTestTemplate(false)
public final class AttachedEffectGameTests {
    private AttachedEffectGameTests() {}

    private static RecheckPlayers.Session viewer(GameTestHelper helper) {
        var session = RecheckPlayers.connect(helper);
        session.listen(AttachedEffectPacket.TYPE, AttachedEffectEndPacket.TYPE);
        return session;
    }

    @GameTest(template = "empty")
    public static void ownerAndWatchersGetOneStartAndOneEnd(GameTestHelper helper) {
        var owner = viewer(helper);
        var watcher = viewer(helper);
        // 等服务端把两个玩家互相同步。
        helper.runAfterDelay(3, () -> {
            var handle = AttachedEffects.start(owner.player(), new AttachedEffect.Shield());
            helper.assertValueEqual(AttachedEffects.of(owner.player()), List.of(handle.effect()), "running effects");
            for (var session : List.of(owner, watcher)) {
                var started = session.received(AttachedEffectPacket.class);
                helper.assertValueEqual(started.size(), 1, "start messages");
                helper.assertValueEqual(started.getFirst().ownerId(), owner.player().getId(), "owner");
            }
            helper.runAfterDelay(10, () -> {
                for (var session : List.of(owner, watcher))
                    helper.assertValueEqual(session.received(AttachedEffectPacket.class).size(), 0, "messages while it runs");
                handle.stop();
                handle.stop();
                for (var session : List.of(owner, watcher))
                    helper.assertValueEqual(session.received(AttachedEffectEndPacket.class).size(), 1, "end messages");
                helper.assertTrue(AttachedEffects.of(owner.player()).isEmpty(), "the stopped effect is still running");
                owner.close();
                watcher.close();
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty")
    public static void lateWatchersJoinMidwayAndLeavingOwnersAreForgotten(GameTestHelper helper) {
        var pig = EntityType.PIG.create(helper.getLevel());
        pig.setNoAi(true);
        pig.moveTo(helper.absoluteVec(new Vec3(3.5, 2, 3.5)));
        helper.getLevel().addFreshEntity(pig);
        var wing = new AttachedEffect.StormWing(20);
        AttachedEffects.start(pig, wing);
        helper.runAfterDelay(10, () -> {
            var late = viewer(helper);
            helper.runAfterDelay(3, () -> {
                var started = late.received(AttachedEffectPacket.class);
                late.close();
                helper.assertValueEqual(started.size(), 1, "start messages for a late watcher");
                helper.assertValueEqual(started.getFirst().effect(), wing, "effect");
                helper.assertTrue(started.getFirst().age() >= 10, "a late watcher restarts the effect: " + started);
                pig.discard();
                helper.assertTrue(AttachedEffects.of(pig).isEmpty(), "the effect outlived its owner");
                helper.succeed();
            });
        });
    }
}
