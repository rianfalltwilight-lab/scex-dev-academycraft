package com.mohistmc.academy.gametest;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.gametest.recheck.RecheckPlayers;
import com.mohistmc.academy.network.SkillEffectPacket;
import com.mohistmc.academy.skill.AbilityCategory;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.ability.meltdowner.MeltdownerEffect;
import com.mohistmc.academy.skill.ability.teleporter.MarkTeleportEffect;
import com.mohistmc.academy.skill.cast.CastFixture;
import com.mohistmc.academy.world.effect.AttachedEffect;
import com.mohistmc.academy.world.effect.AttachedEffects;
import com.mohistmc.academy.world.effect.SkillEffect;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 服务端告诉客户端的特效必须和技能真正做的事一致：光束的长短粗细、从哪传到哪。 */
@GameTestHolder(AcademyCraft.MODID)
@PrefixGameTestTemplate(false)
public final class SkillEffectGameTests {
    private static final String EMPTY = "empty";

    private SkillEffectGameTests() {}

    private static ServerPlayer caster(RecheckPlayers.Session session, AbilityCategory category, String skill, float proficiency) {
        ServerPlayer player = session.player();
        player.setGameMode(GameType.SURVIVAL);
        PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
        data.setCurrentAbility(category);
        data.setPlayerLevel(5);
        data.setAbilityActive(true);
        data.learnSkill(skill);
        data.setProficiency(skill, proficiency);
        data.recoverAll();
        // 朝天，不碰到别的测试。
        player.setXRot(-90);
        session.listen(SkillEffectPacket.TYPE);
        return player;
    }

    @GameTest(template = EMPTY)
    public static void cannonBeamMatchesItsHitbox(GameTestHelper helper) {
        try (var session = RecheckPlayers.connect(helper)) {
            ServerPlayer player = caster(session, AbilityCategory.MELTDOWNER, "meltdowner", 1);
            var effect = new MeltdownerEffect();
            helper.assertTrue(CastFixture.start(effect, player), "cast refused");
            helper.assertValueEqual(AttachedEffects.of(player), List.of(new AttachedEffect.CannonCharge(5, 20, 40)), "while charging");
            for (int i = 0; i < 40; i++) CastFixture.step(player);
            helper.assertTrue(CastFixture.release(effect, player, 40), "release refused");
            helper.assertValueEqual(AttachedEffects.of(player), List.of(), "after release");
            var shown = session.received(SkillEffectPacket.class).stream().map(SkillEffectPacket::effect).toList();
            helper.assertTrue(shown.size() == 1 && shown.getFirst() instanceof SkillEffect.Cannon, "expected one beam, got " + shown);
            var beam = (SkillEffect.Cannon) shown.getFirst();
            helper.assertValueEqual(beam.caster(), player.getId(), "caster");
            helper.assertTrue(Math.abs(beam.from().distanceTo(beam.to()) - 50) < .01, "drawn " + beam.from().distanceTo(beam.to()) + " blocks long");
            helper.assertValueEqual(beam.radius(), 3F, "radius at full proficiency");
            helper.assertValueEqual(beam.power(), 1F, "power at full charge");
            helper.succeed();
        }
    }

    @GameTest(template = EMPTY)
    public static void cancelledCannonLeavesNothingBehind(GameTestHelper helper) {
        try (var session = RecheckPlayers.connect(helper)) {
            ServerPlayer player = caster(session, AbilityCategory.MELTDOWNER, "meltdowner", 0);
            CastFixture.start(new MeltdownerEffect(), player);
            helper.assertValueEqual(AttachedEffects.of(player), List.of(new AttachedEffect.CannonCharge(3, 20, 40)), "while charging");
            for (int i = 0; i < 5; i++) CastFixture.step(player);
            CastFixture.abort(player);
            helper.assertValueEqual(AttachedEffects.of(player), List.of(), "after cancelling");
            helper.assertTrue(session.received(SkillEffectPacket.class).isEmpty(), "a cancelled charge still fired a beam");
            helper.succeed();
        }
    }

    @GameTest(template = EMPTY)
    public static void blinkShowsBothEnds(GameTestHelper helper) {
        try (var session = RecheckPlayers.connect(helper)) {
            ServerPlayer player = caster(session, AbilityCategory.TELEPORTER, "mark_teleport", 1);
            Vec3 from = player.position();
            var effect = new MarkTeleportEffect();
            CastFixture.start(effect, player);
            for (int i = 0; i < 3; i++) CastFixture.step(player);
            helper.assertTrue(CastFixture.release(effect, player, 3), "release refused");
            var shown = session.received(SkillEffectPacket.class).stream().map(SkillEffectPacket::effect).toList();
            helper.assertValueEqual(shown, List.of(new SkillEffect.Blink(player.getId(), from, player.position())), "effects");
            helper.assertTrue(from.distanceTo(player.position()) > 3, "did not move");
            helper.succeed();
        }
    }
}
