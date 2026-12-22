package com.mohistmc.academy.gametest;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.gametest.recheck.RecheckPlayers;
import com.mohistmc.academy.network.SkillEffectPacket;
import com.mohistmc.academy.network.WaveRingsPacket;
import com.mohistmc.academy.skill.AbilityCategory;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.ability.vecmanip.VecDeviationEffect;
import com.mohistmc.academy.skill.ability.vecmanip.VecReflectionEffect;
import com.mohistmc.academy.skill.cast.CastFixture;
import com.mohistmc.academy.skill.passive.PassiveSkillEventHandler;
import com.mohistmc.academy.skill.passive.VecDefense;
import com.mohistmc.academy.world.effect.SkillEffect;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AcademyCraft.MODID)
@PrefixGameTestTemplate(false)
public final class VecDefenseGameTests {
    private static final String EMPTY = "empty";
    private static final String VECTOR_MARK = "academy:vec_deviated";

    private VecDefenseGameTests() {}

    private static PlayerAbilityData vector(ServerPlayer player, String skill, float proficiency, float cp) {
        player.setGameMode(GameType.SURVIVAL);
        PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
        data.setCurrentAbility(AbilityCategory.VECMANIP);
        data.setPlayerLevel(5);
        data.setAbilityActive(true);
        data.learnSkill(skill);
        data.setProficiency(skill, proficiency);
        data.setCurrentCp(cp);
        player.setData(AcademyAttachments.PLAYER_ABILITY, data);
        return data;
    }

    @GameTest(template = EMPTY)
    public static void deviationForceStopsOwnProjectileOnItsFinalUnpaidTick(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        PlayerAbilityData data = vector(player, "vec_deviation", 0, 1);
        Snowball snowball = new Snowball(helper.getLevel(), player);
        snowball.setPos(player.getX() + 1, player.getEyeY(), player.getZ());
        snowball.setDeltaMovement(new Vec3(.3, 0, 0));
        helper.getLevel().addFreshEntity(snowball);

        CastFixture.start(new VecDeviationEffect(), player);
        CastFixture.step(player);

        if (!snowball.getPersistentData().getBoolean(VECTOR_MARK)) {
            helper.fail("1.0.7 force-stop did not mark the defender's own projectile"); return;
        }
        if (data.getCurrentCp() != 0) {
            helper.fail("forced deviation debit did not clamp CP to zero"); return;
        }
        if (VecDefense.active(player, VecDefense.Mode.DEVIATION)) {
            helper.fail("unpaid deviation upkeep did not terminate after its final action"); return;
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void reflectionRedirectsWithoutStealingProjectileOwnership(GameTestHelper helper) {
        ServerPlayer reflector = helper.makeMockServerPlayerInLevel();
        ServerPlayer shooter = helper.makeMockServerPlayerInLevel();
        shooter.setPos(reflector.getX() + 10, reflector.getY(), reflector.getZ());
        PlayerAbilityData data = vector(reflector, "vec_reflection", 1, 1_000);
        Snowball snowball = new Snowball(helper.getLevel(), shooter);
        snowball.setPos(reflector.getX() + 1, reflector.getEyeY(), reflector.getZ());
        snowball.setDeltaMovement(new Vec3(.4, 0, 0));
        helper.getLevel().addFreshEntity(snowball);

        CastFixture.start(new VecReflectionEffect(), reflector);
        CastFixture.step(reflector);

        if (!snowball.getPersistentData().getBoolean(VECTOR_MARK)) {
            helper.fail("reflected projectile was not globally marked like EntityAffection.mark"); return;
        }
        if (snowball.getOwner() != shooter) {
            helper.fail("reflection stole the original shooter's damage attribution"); return;
        }
        if (!VecDefense.active(reflector, VecDefense.Mode.REFLECTION)) {
            helper.fail("paid reflection upkeep terminated unexpectedly"); return;
        }
        helper.succeed();
    }

    /** 画面要拿真实的来去方向：雪球从右边飞来，弹向准星所指。 */
    @GameTest(template = EMPTY)
    public static void reflectionShowsWhereThingsCameFromAndWent(GameTestHelper helper) {
        try (var session = RecheckPlayers.connect(helper)) {
            ServerPlayer player = session.player();
            vector(player, "vec_reflection", 1, 8_000);
            Snowball snowball = new Snowball(helper.getLevel(), player);
            snowball.setPos(player.getX() + 1, player.getEyeY(), player.getZ());
            snowball.setDeltaMovement(new Vec3(-.4, 0, 0));
            helper.getLevel().addFreshEntity(snowball);
            session.listen(SkillEffectPacket.TYPE);

            CastFixture.start(new VecReflectionEffect(), player);
            CastFixture.step(player);
            CastFixture.abort(player);
            var shown = session.received(SkillEffectPacket.class).stream().map(SkillEffectPacket::effect).toList();
            helper.assertTrue(shown.size() == 1 && shown.getFirst() instanceof SkillEffect.Reflection, "expected one reflection, got " + shown);
            var reflection = (SkillEffect.Reflection) shown.getFirst();
            helper.assertTrue(reflection.incoming().normalize().x < -.99, "came from " + reflection.incoming());
            helper.assertTrue(reflection.outgoing().normalize().distanceTo(snowball.getDeltaMovement().normalize()) < 1e-3,
                    "arrow " + reflection.outgoing() + " but the snowball went " + snowball.getDeltaMovement());
            helper.succeed();
        }
    }

    @GameTest(template = EMPTY)
    public static void deviationShowsItsWaveCue(GameTestHelper helper) {
        try (var session = RecheckPlayers.connect(helper)) {
            ServerPlayer player = session.player();
            vector(player, "vec_deviation", 1, 8_000);
            Snowball snowball = new Snowball(helper.getLevel(), player);
            snowball.setPos(player.getX() + 1, player.getEyeY(), player.getZ());
            helper.getLevel().addFreshEntity(snowball);
            session.listen(WaveRingsPacket.TYPE);

            CastFixture.start(new VecDeviationEffect(), player);
            for (int i = 0; i < 3; i++) CastFixture.step(player);
            CastFixture.abort(player);
            helper.assertFalse(session.received(WaveRingsPacket.class).isEmpty(), "vec_deviation showed no wave cue");
            helper.succeed();
        }
    }

    @GameTest(template = EMPTY)
    public static void zeroCpStillReflectsRaysAndIncomingDamageWithForcedDebit(GameTestHelper helper) {
        ServerPlayer reflector = helper.makeMockServerPlayerInLevel();
        PlayerAbilityData data = vector(reflector, "vec_reflection", 1, 0);
        Drowned attacker = EntityType.DROWNED.create(helper.getLevel());
        if (attacker == null) {
            helper.fail("could not create reflection attacker"); return;
        }
        attacker.setPos(reflector.getX() + 2, reflector.getY(), reflector.getZ());
        helper.getLevel().addFreshEntity(attacker);
        CastFixture.start(new VecReflectionEffect(), reflector);

        if (!PassiveSkillEventHandler.reflectSpecialRay(reflector, attacker, 10)) {
            helper.fail("live 1.0.7 reflection context rejected a ray solely because CP was zero"); return;
        }
        float attackerHealth = attacker.getHealth();
        DamageContainer container = new DamageContainer(
                helper.getLevel().damageSources().mobAttack(attacker), 10);
        com.mohistmc.academy.skill.AcceptedAbilityDamage event = new com.mohistmc.academy.skill.AcceptedAbilityDamage(reflector, container.getSource(), container.getNewDamage());
        PassiveSkillEventHandler.damage(event);

        if (event.getAmount() != 0 || !event.isCanceled()) {
            helper.fail("full-proficiency reflection left damage/knockback event active: "
                    + event.getAmount()); return;
        }
        if (attacker.getHealth() >= attackerHealth) {
            helper.fail("incoming damage was not reflected to its direct source"); return;
        }
        if (data.getCurrentCp() != 0) {
            helper.fail("forced reflection debit escaped the zero-CP clamp"); return;
        }
        helper.succeed();
    }
}
