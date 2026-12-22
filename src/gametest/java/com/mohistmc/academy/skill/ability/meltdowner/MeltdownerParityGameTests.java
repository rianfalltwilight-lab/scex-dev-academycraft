package com.mohistmc.academy.skill.ability.meltdowner;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.world.entity.PlasmaOrbEntity;
import com.mohistmc.academy.skill.AbilityCategory;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.cast.CastFixture;
import com.mohistmc.academy.skill.cast.LiveSkills;
import com.mohistmc.academy.world.AcademyEntities;
import com.mohistmc.academy.world.effect.AttachedEffect;
import com.mohistmc.academy.world.effect.AttachedEffects;
import com.mohistmc.academy.world.effect.BeamStyle;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AcademyCraft.MODID)
@PrefixGameTestTemplate(false)
public final class MeltdownerParityGameTests {
    private static final String EMPTY = "empty";

    private MeltdownerParityGameTests() {}

    private static PlayerAbilityData meltdowner(ServerPlayer player, String skill) {
        player.setGameMode(GameType.SURVIVAL);
        PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
        data.setCurrentAbility(AbilityCategory.MELTDOWNER);
        data.setPlayerLevel(5);
        data.setAbilityActive(true);
        data.learnSkill(skill);
        data.setProficiency(skill, 1);
        return data;
    }

    @GameTest(template = EMPTY)
    public static void jetEngineKeepsLegacyEightTickVectorThroughTermination(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        Vec3 start = player.position();
        Vec3 target = start.add(4, 0, 0);
        float priorWalkSpeed = player.getAbilities().getWalkingSpeed();
        JetEngineRuntime.start(player, target, 0);

        for (int i = 0; i < 8; i++) LiveSkills.tick(player);
        if (player.position().distanceToSqr(target) > 1.0e-6) {
            helper.fail("Jet Engine did not reach its marker on legacy tick 8");
            return;
        }
        for (int i = 8; i < 16; i++) LiveSkills.tick(player);
        Vec3 legacyEnd = start.add(target.subtract(start).scale(2));
        if (player.position().distanceToSqr(legacyEnd) > 1.0e-6) {
            helper.fail("Jet Engine lost the 1.0.7 unclamped post-marker travel");
            return;
        }
        if (Math.abs(player.getAbilities().getWalkingSpeed() - priorWalkSpeed) > 1.0e-6) {
            helper.fail("Jet Engine did not restore the pre-cast walking speed");
            return;
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void jetEngineReleaseUsesFinal112UnraisedRayEndpoint(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        PlayerAbilityData data = meltdowner(player, "jet_engine");
        data.setDevMode(true);
        player.setYRot(0);
        player.setYHeadRot(0);
        player.setXRot(0);
        Vec3 expected = JetEngineEffect.legacyDestination(player);

        JetEngineEffect effect = new JetEngineEffect();
        if (!CastFixture.release(effect, player, 1)) {
            helper.fail("Jet Engine release was rejected in dev-mode parity fixture");
            return;
        }
        for (int i = 0; i < 8; i++) LiveSkills.tick(player);
        if (player.position().distanceToSqr(expected) > 1.0e-6) {
            helper.fail("Jet Engine reintroduced the pre-769f45c1 +1.65 Y target offset");
            return;
        }
        // Finish the deliberately unclamped final 1.12.2 lifetime so no
        // static runtime state escapes this fixture.
        for (int i = 8; i < 16; i++) LiveSkills.tick(player);
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void electronBallsAppearWithinTheLegacySpawnRange(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        PlayerAbilityData data = meltdowner(player, "electron_bomb");
        data.setDevMode(true);
        ElectronBombEffect effect = new ElectronBombEffect();
        for (int i = 0; i < 20; i++) helper.assertTrue(effect.executeAndReport(player, data), "Electron Bomb was rejected");
        var balls = AttachedEffects.of(player);
        helper.assertValueEqual(balls.size(), 20, "balls on the caster");
        for (AttachedEffect visual : balls) {
            Vec3 offset = ((AttachedEffect.ElectronBall) visual).offset();
            double horizontal = offset.horizontalDistance();
            helper.assertTrue(horizontal >= .79 && horizontal <= 1.31 && offset.y >= .39 && offset.y <= 1.81,
                    "ball offset left the final 1.12.2 spawn range: " + offset);
        }
        player.server.getPlayerList().remove(player);
        helper.assertTrue(AttachedEffects.of(player).isEmpty(), "balls outlived their caster");
        helper.succeed();
    }

    // This assertion needs a singleton five-block Mob population because the
    // final 1.12.2 implementation deliberately chooses a random nearby Mob.
    // Default GameTests run concurrently in neighbouring fixtures, so a mob
    // created by another test can legitimately become the chosen target and
    // make this test fail even though auto-aim worked.  A separate batch keeps
    // the production random-selection rule intact while making the assertion
    // deterministic.
    @GameTest(template = EMPTY, batch = "scatter_bomb_isolated")
    public static void scatterBombMasteryAutoTargetsNearbyMob(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        // makeMockServerPlayerInLevel logs in at the shared world spawn, not this fixture.
        // Put this test's ray beside its own structure so prior mock players cannot occlude it.
        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));
        player.setPos(origin.getX() + .5, origin.getY(), origin.getZ() + .5);
        Zombie target = null;
        try {
            PlayerAbilityData data = meltdowner(player, "scatter_bomb");
            data.setDevMode(true);
            player.setYRot(0);
            player.setYHeadRot(0);
            player.setXRot(0);

            // Batch isolation prevents neighbouring tests from contributing mobs,
            // but it does not disable natural spawning in the shared GameTest
            // level.  The legacy implementation deliberately picks a random Mob,
            // so enforce the singleton population promised by this test instead
            // of assuming the world starts empty.
            helper.getLevel().getEntitiesOfClass(Mob.class,
                    player.getBoundingBox().inflate(5)).forEach(Mob::discard);

            target = EntityType.ZOMBIE.create(helper.getLevel());
            if (target == null) {
                helper.fail("could not create Scatter Bomb auto target");
                return;
            }
            // Ninety degrees away from the look vector: the final 1.12.2
            // high-proficiency auto-target branch is the only way this ray hits.
            target.setPos(player.getX() + 3, player.getY(), player.getZ());
            helper.getLevel().addFreshEntity(target);
            float health = target.getHealth();

            ScatterBombEffect effect = new ScatterBombEffect();
            CastFixture.start(effect, player);
            if (!CastFixture.tick(player, 20)) {
                helper.fail("Scatter Bomb could not reach its first ball cadence");
                return;
            }
            var balls = AttachedEffects.of(player);
            if (balls.size() != 1) {
                helper.fail("Scatter Bomb created " + balls.size() + " balls at its first cadence, expected 1");
                return;
            }
            var traced = ScatterBombEffect.nearestVisibleTarget(player,
                    player.position().add(((AttachedEffect.ElectronBall) balls.getFirst()).offset()),
                    target.position().add(0, target.getEyeHeight(), 0));
            if (traced != target) {
                helper.fail("Scatter Bomb auto-target ray selected "
                        + (traced == null ? "nothing" : traced.getType().toString())
                        + " instead of the nearby zombie");
                return;
            }
            if (!CastFixture.release(effect, player, 20)) {
                helper.fail("Scatter Bomb did not release its accumulated ball");
                return;
            }
            if (target.getHealth() >= health) {
                helper.fail("Scatter Bomb lost final 1.12.2 mastery auto-targeting");
                return;
            }
            helper.succeed();
        } finally {
            CastFixture.abort(player);
            if (target != null) target.discard();
            player.server.getPlayerList().remove(player);
        }
    }

    @GameTest(template = EMPTY)
    public static void lightShieldAbsorbsFallAndOnlyFrontalDirectDamage(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        PlayerAbilityData data = meltdowner(player, "light_shield");
        data.setDevMode(true);
        player.setYRot(0);
        player.setYHeadRot(0);

        LightShieldEffect effect = new LightShieldEffect();
        CastFixture.start(effect, player);
        CastFixture.tick(player, 1);
        com.mohistmc.academy.skill.AcceptedAbilityDamage fall = new com.mohistmc.academy.skill.AcceptedAbilityDamage(player, helper.getLevel().damageSources().fall(), 10);
        LightShieldEffect.damage(fall);
        if (fall.getAmount() != 0 || !fall.isCanceled()) {
            helper.fail("Light Shield lost the final 1.12.2 fall-damage fix");
            return;
        }

        CastFixture.tick(player, 20);
        Zombie attacker = EntityType.ZOMBIE.create(helper.getLevel());
        if (attacker == null) {
            helper.fail("could not create Light Shield directional attacker");
            return;
        }
        attacker.setPos(player.getX(), player.getY(), player.getZ() - 2);
        helper.getLevel().addFreshEntity(attacker);
        com.mohistmc.academy.skill.AcceptedAbilityDamage rear = new com.mohistmc.academy.skill.AcceptedAbilityDamage(player, helper.getLevel().damageSources().mobAttack(attacker), 10);
        LightShieldEffect.damage(rear);
        if (rear.getAmount() != 10 || rear.isCanceled()) {
            helper.fail("Light Shield incorrectly absorbed a rear direct attack");
            return;
        }

        attacker.setPos(player.getX(), player.getY(), player.getZ() + 2);
        com.mohistmc.academy.skill.AcceptedAbilityDamage front = new com.mohistmc.academy.skill.AcceptedAbilityDamage(player, helper.getLevel().damageSources().mobAttack(attacker), 10);
        LightShieldEffect.damage(front);
        CastFixture.release(effect, player, 20);
        if (front.getAmount() != 0 || !front.isCanceled()) {
            helper.fail("Light Shield failed to absorb a frontal direct attack");
            return;
        }
        helper.succeed();
    }

    /** 光盾不能把别的技能的光球或打不动的东西当成碰到的目标收钱。 */
    @GameTest(template = EMPTY)
    public static void lightShieldOnlyChargesForRealTargets(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        PlayerAbilityData data = meltdowner(player, "light_shield");
        data.setProficiency("light_shield", .5F);
        // 默认位置在出生点，别的测试的玩家也站在那里。
        player.setPos(helper.absoluteVec(new Vec3(1.5, 30, 1.5)));
        data.recoverAll();
        player.setYRot(0);
        player.setYHeadRot(0);
        PlasmaOrbEntity otherVisual = new PlasmaOrbEntity(AcademyEntities.PLASMA_ORB.get(), helper.getLevel());
        otherVisual.setPos(player.position().add(0, 1, 2));
        helper.getLevel().addFreshEntity(otherVisual);
        // 插在面前地上的箭：打不动，也没有无敌帧。
        var arrow = EntityType.ARROW.create(helper.getLevel());
        arrow.setNoGravity(true);
        arrow.setPos(player.position().add(0, 0, 1));
        helper.getLevel().addFreshEntity(arrow);
        Zombie zombie = EntityType.ZOMBIE.create(helper.getLevel());
        zombie.setNoAi(true);
        zombie.setPos(player.position().add(0, 0, 2));
        try {
            helper.assertTrue(CastFixture.start(new LightShieldEffect(), player), "Light Shield did not start");
            float cp = data.getCurrentCp(), overload = data.getCurrentOverload();
            for (int i = 1; i <= 10; i++) CastFixture.tick(player, i);
            near(helper, cp - data.getCurrentCp(), 65, "CP for ten ticks of upkeep");
            near(helper, data.getCurrentOverload() - overload, 0, "overload while touching nothing");
            near(helper, data.getProficiency("light_shield"), .5F, "proficiency while touching nothing");

            helper.getLevel().addFreshEntity(zombie);
            cp = data.getCurrentCp();
            CastFixture.tick(player, 11);
            near(helper, cp - data.getCurrentCp(), 46.5F, "CP for upkeep and one touch");
            near(helper, data.getCurrentOverload() - overload, 4, "overload for one touch");
            helper.assertTrue(zombie.getHealth() < zombie.getMaxHealth(), "Light Shield did not hurt the zombie it touched");
            helper.succeed();
        } finally {
            CastFixture.abort(player);
            otherVisual.discard();
            arrow.discard();
            zombie.discard();
            player.server.getPlayerList().remove(player);
        }
    }

    private static void near(GameTestHelper helper, float actual, float expected, String what) {
        helper.assertTrue(Math.abs(actual - expected) < .02F, what + ": expected " + expected + ", got " + actual);
    }

    @GameTest(template = EMPTY)
    public static void mineRayCompletesItsFinalProgressTickAfterCpFailure(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        PlayerAbilityData data = meltdowner(player, "mine_ray_expert");
        player.setYRot(0); player.setYHeadRot(0); player.setXRot(0);
        BlockPos target = BlockPos.containing(player.getEyePosition().add(0, 0, 3));
        helper.getLevel().setBlock(target, Blocks.GLASS.defaultBlockState(), 3);
        MineRayExpertEffect effect = new MineRayExpertEffect();
        CastFixture.start(effect, player);
        if (!CastFixture.tick(player, 1)) {
            helper.fail("Mine Ray failed before acquiring its first target");
            return;
        }
        data.setCurrentCp(0);
        if (CastFixture.tick(player, 2)) {
            helper.fail("Mine Ray upkeep unexpectedly succeeded at zero CP");
            return;
        }
        CastFixture.abort(player);
        if (!helper.getLevel().getBlockState(target).isAir()) {
            helper.fail("Mine Ray skipped the final 1.0.7 progress tick after CP failure");
            return;
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void basicMineRayUsesItsOwnIronHarvestTier(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        PlayerAbilityData data = meltdowner(player, "mine_ray_basic");
        data.setDevMode(true);
        player.setYRot(0); player.setYHeadRot(0); player.setXRot(0);
        BlockPos target = BlockPos.containing(player.getEyePosition().add(0, 0, 3));
        helper.getLevel().setBlock(target, Blocks.DIAMOND_ORE.defaultBlockState(), 3);
        MineRayBasicEffect effect = new MineRayBasicEffect();
        CastFixture.start(effect, player);
        for (int tick = 1; tick <= 10 && !helper.getLevel().getBlockState(target).isAir(); tick++) {
            CastFixture.tick(player, tick);
        }
        CastFixture.release(effect, player, 10);
        if (!helper.getLevel().getBlockState(target).isAir()) {
            helper.fail("Basic Mine Ray could not harvest diamond ore at legacy tier 2");
            return;
        }
        boolean diamond = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new net.minecraft.world.phys.AABB(target).inflate(2), ItemEntity::isAlive).stream()
                .anyMatch(item -> item.getItem().is(Items.DIAMOND));
        if (!diamond) {
            helper.fail("Basic Mine Ray used the player's empty hand and lost the legacy ore drop");
            return;
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void mineRayUsesOnePersistentFollowingBeam(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        PlayerAbilityData data = meltdowner(player, "mine_ray_basic");
        data.setDevMode(true);
        MineRayBasicEffect effect = new MineRayBasicEffect();
        CastFixture.start(effect, player);
        List<AttachedEffect> beam = List.of(new AttachedEffect.MineRay(BeamStyle.SMALL));
        helper.assertValueEqual(AttachedEffects.of(player), beam, "beam after key-down");
        for (int tick = 1; tick <= 5; tick++) CastFixture.tick(player, tick);
        helper.assertValueEqual(AttachedEffects.of(player), beam, "beam during upkeep");
        CastFixture.release(effect, player, 5);
        helper.assertValueEqual(AttachedEffects.of(player), List.of(), "beam after release");
        helper.succeed();
    }
}
