package com.mohistmc.academy.gametest;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.config.BalanceProfile;
import com.mohistmc.academy.data.BalanceProfileData;
import com.mohistmc.academy.skill.AbilityCategory;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.ability.vecmanip.DirBlastEffect;
import com.mohistmc.academy.skill.ability.vecmanip.DirShockEffect;
import com.mohistmc.academy.skill.cast.CastFixture;
import com.mohistmc.academy.world.AcademyItems;
import com.mohistmc.academy.world.entity.CoinEntity;
import com.mohistmc.academy.world.item.Coin;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AcademyCraft.MODID)
@PrefixGameTestTemplate(false)
public final class SkillFeedbackGameTests {
    private SkillFeedbackGameTests() {}

    /** Mock players stay in the level's player list and disturb later AI fixtures. */
    private static void remove(ServerPlayer player) {
        player.server.getPlayerList().remove(player);
    }

    @GameTest(template = "empty", batch = "skill_feedback")
    public static void directedStrikesStayArmedPastTheMeter(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
        data.setCurrentAbility(AbilityCategory.VECMANIP);
        data.setPlayerLevel(5);
        data.setAbilityActive(true);
        data.setCurrentCp(data.getMaxCp());
        for (var effect : new com.mohistmc.academy.skill.ChargingSkillEffect[]{new DirShockEffect(), new DirBlastEffect()}) {
            helper.assertTrue(!CastFixture.canRelease(effect, player, 6), "released before the minimum charge");
            helper.assertTrue(CastFixture.canRelease(effect, player, 49), "lost the strike at a full meter");
            helper.assertTrue(CastFixture.canRelease(effect, player, 120), "lost the strike when held past the meter");
            helper.assertTrue(!CastFixture.canRelease(effect, player, 201), "survived the session timeout");
        }
        remove(player);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "skill_feedback")
    public static void coinMirrorsItsProgressForTheTimingBar(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
        player.setDeltaMovement(Vec3.ZERO);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AcademyItems.COIN.get()));
        ((Coin) AcademyItems.COIN.get()).use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        CoinEntity coin = CoinEntity.getPlayerCoinInAir(player);
        helper.assertTrue(coin != null, "coin toss did not create the entity");
        int open = 0;
        for (int i = 0; i < 60 && coin.isAlive() && !coin.isReturning(); i++) {
            coin.tick();
            if (coin.isInRailgunWindow(player)) {
                open++;
                helper.assertTrue(coin.syncedProgress() > coin.windowStart(), "bar disagrees with the server window");
            }
        }
        helper.assertTrue(open >= 5, "railgun window lasted only " + open + " ticks");
        coin.discard();
        remove(player);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "skill_feedback")
    public static void modernProfileLengthensStormWingAndDeviation(GameTestHelper helper) {
        // The GameTest server runs LEGACY, so read both layers directly.
        var wing = BalanceProfileData.skill(BalanceProfile.MODERN, "storm_wing");
        var deviation = BalanceProfileData.skill(BalanceProfile.MODERN, "vec_deviation");
        helper.assertTrue(BalanceProfileData.skill(BalanceProfile.LEGACY, "storm_wing") == null
                && BalanceProfileData.skill(BalanceProfile.LEGACY, "vec_deviation") == null,
                "legacy profile must keep the 1.0.7 numbers");
        helper.assertTrue(wing != null && wing.cp() == 0.5f && wing.overload() == 0.15f,
                "modern storm_wing tuning missing: " + wing);
        helper.assertTrue(deviation != null && deviation.cp() == 0.5f, "modern vec_deviation tuning missing: " + deviation);
        helper.succeed();
    }
}
