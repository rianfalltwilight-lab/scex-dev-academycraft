package com.mohistmc.academy.gametest;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.gametest.recheck.RecheckPlayers;
import com.mohistmc.academy.skill.AbilityCategory;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.SkillRegistry;
import com.mohistmc.academy.skill.ability.teleporter.FlashingTargeting;
import com.mohistmc.academy.skill.ability.teleporter.PenetrateTargeting;
import com.mohistmc.academy.skill.cast.CastFixture;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 传送系各技能隔着墙时的不同表现，都以 1.12.2 最终版为准。玩家朝南站在墙前 2 格。 */
@GameTestHolder(AcademyCraft.MODID)
@PrefixGameTestTemplate(false)
public final class TeleporterTargetingGameTests {
    private static final BlockPos FEET = new BlockPos(5, 3, 3);

    private TeleporterTargetingGameTests() {}

    @GameTest(template = "empty")
    public static void threateningTeleportHitsThroughWallsButFleshRippingDoesNot(GameTestHelper helper) {
        try (var session = RecheckPlayers.connect(helper)) {
            ServerPlayer player = teleporter(helper, session.player());
            wall(helper, 1);
            helper.assertFalse(use(player, "flesh_ripping", victim(helper)), "Flesh Ripping reached through a wall");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 2));
            helper.assertTrue(use(player, "threatening_teleport", victim(helper)), "Threatening Teleport was stopped by a wall");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void penetrateTeleportCrossesAWallButNotPastItsRange(GameTestHelper helper) {
        try (var session = RecheckPlayers.connect(helper)) {
            ServerPlayer player = teleporter(helper, session.player());
            PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
            wall(helper, 1);
            var through = PenetrateTargeting.destination(player, data, 8);
            helper.assertTrue(through.available() && through.position().z > player.getZ() + 3
                    && through.position().z <= player.getZ() + 8, "thin wall: " + through);
            helper.assertTrue(player.level().noCollision(player,
                    player.getBoundingBox().move(through.position().subtract(player.position()))), "landed inside a block");
            wall(helper, 12);
            helper.assertFalse(PenetrateTargeting.destination(player, data, 8).available(), "a 12 block wall was crossed");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void flashingMayEndInMidAir(GameTestHelper helper) {
        try (var session = RecheckPlayers.connect(helper)) {
            ServerPlayer player = teleporter(helper, session.player());
            player.setPos(player.getX(), player.getY() + 10, player.getZ());
            Vec3 end = FlashingTargeting.destination(player, new Vec3(0, 0, 1), 6);
            helper.assertTrue(Math.abs(end.z - player.getZ() - 6) < .01, "an unobstructed flash was shortened to " + end);
        }
        helper.succeed();
    }

    /** 走完一次按住再松开，返回目标是否受伤。 */
    private static boolean use(ServerPlayer player, String skill, LivingEntity victim) {
        PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
        ChargingSkillEffect effect = (ChargingSkillEffect) SkillRegistry.getEffect(skill);
        float before = victim.getHealth();
        CastFixture.start(effect, player);
        CastFixture.tick(player, 1);
        CastFixture.release(effect, player, 1);
        boolean hurt = victim.getHealth() < before;
        victim.discard();
        return hurt;
    }

    private static ServerPlayer teleporter(GameTestHelper helper, ServerPlayer player) {
        player.setGameMode(GameType.SURVIVAL);
        PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
        data.setCurrentAbility(AbilityCategory.TELEPORTER);
        data.setPlayerLevel(5);
        data.setAbilityActive(true);
        data.setCurrentCp(data.getMaxCp());
        BlockPos feet = helper.absolutePos(FEET);
        player.moveTo(feet.getX() + .5, feet.getY(), feet.getZ() + .5, 0, 0);
        player.setYHeadRot(0);
        return player;
    }

    private static LivingEntity victim(GameTestHelper helper) {
        LivingEntity victim = helper.spawnWithNoFreeWill(EntityType.HUSK, FEET.south(4));
        victim.setNoGravity(true);
        return victim;
    }

    /** 在玩家前方第 2 格起放一道 {@code depth} 格厚的墙。 */
    private static void wall(GameTestHelper helper, int depth) {
        for (BlockPos pos : BlockPos.betweenClosed(FEET.offset(-3, -2, 2), FEET.offset(3, 5, 1 + depth)))
            helper.setBlock(pos, Blocks.STONE);
    }
}
