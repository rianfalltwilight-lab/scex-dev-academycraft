package com.mohistmc.academy.gametest;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.data.DevMachineType;
import com.mohistmc.academy.data.ProgressionData;
import com.mohistmc.academy.gametest.recheck.RecheckPlayers;
import com.mohistmc.academy.network.DevLearningSessionManager;
import com.mohistmc.academy.network.LearnSkillPacket;
import com.mohistmc.academy.skill.AbilityCategory;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.SkillRegistry;
import com.mohistmc.academy.utils.PayloadRateLimiter;
import com.mohistmc.academy.world.AcademyBlocks;
import com.mohistmc.academy.world.AcademyItems;
import com.mohistmc.academy.world.block.entity.DevMachineBlockEntity;
import java.lang.reflect.Proxy;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 高级能力开发机的三种过程：觉醒、升级、重置。材料和结果只在全部刺激完成后一起结算。 */
@GameTestHolder(AcademyCraft.MODID)
@PrefixGameTestTemplate(false)
public final class DeveloperTransactionGameTests {
    private static final int FACTOR_SLOT = 9;

    private DeveloperTransactionGameTests() {}

    @GameTest(template = "empty")
    public static void inductionTakesTheFactorOnlyWhenItCompletes(GameTestHelper helper) {
        try (var machine = new Machine(helper)) {
            ServerPlayer player = machine.player;
            ItemStack factor = new ItemStack(AcademyItems.FACTOR_TELEPORTER.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, factor);
            factor.use(player.level(), player, InteractionHand.MAIN_HAND);
            helper.assertFalse(machine.data.hasAbility(), "right-clicking a factor in survival skipped the developer");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

            int ticks = machine.ticks(ProgressionData.inductionStimulations());
            player.getInventory().setItem(FACTOR_SLOT, factor);
            machine.start(LearnSkillPacket.INDUCTION_ACTION);
            machine.tick(ticks - 1);
            helper.assertTrue(!machine.data.hasAbility() && factor.getCount() == 1, "induction settled before it finished");
            // 中途换成另一枚一模一样的因子，也算材料已被取走。
            player.getInventory().setItem(FACTOR_SLOT, factor.copy());
            machine.tick(1);
            helper.assertTrue(!machine.data.hasAbility() && player.getInventory().getItem(FACTOR_SLOT).getCount() == 1,
                    "swapping the factor did not stop the induction");

            machine.start(LearnSkillPacket.INDUCTION_ACTION);
            machine.tick(ticks);
            helper.assertTrue(machine.data.getCurrentAbility() == AbilityCategory.TELEPORTER && machine.data.getPlayerLevel() == 1
                    && player.getInventory().getItem(FACTOR_SLOT).isEmpty(), "induction did not follow the factor");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void levelsAreGainedOnlyInTheDeveloper(GameTestHelper helper) {
        try (var machine = new Machine(helper)) {
            PlayerAbilityData data = machine.data;
            data.setCurrentAbility(AbilityCategory.ELECTROMASTER);
            data.setPlayerLevel(1);
            data.learnSkill("arc_gen");
            data.learnSkill("charging");
            data.setProficiency("arc_gen", 1);
            data.setProficiency("charging", 1);
            var next = SkillRegistry.getSkill(AbilityCategory.ELECTROMASTER, "mag_movement");
            int ticks = machine.ticks(ProgressionData.levelUpStimulations(1));

            machine.start(LearnSkillPacket.LEVEL_UP_ACTION);
            machine.tick(ticks);
            helper.assertValueEqual(data.getPlayerLevel(), 1, "level with an empty gauge");
            data.setLevelProgressExp(data.getLevelProgressThreshold());
            helper.assertTrue(data.getPlayerLevel() == 1 && !data.canLearnSkill(next), "a full gauge raised the level by itself");

            machine.start(LearnSkillPacket.LEVEL_UP_ACTION);
            machine.tick(ticks);
            helper.assertTrue(data.getPlayerLevel() == 2 && data.getLevelProgressExp() == 0 && data.canLearnSkill(next),
                    "the developer did not raise the level");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void resetNeedsLevelThreeACoilAndAnotherFactor(GameTestHelper helper) {
        try (var machine = new Machine(helper)) {
            ServerPlayer player = machine.player;
            PlayerAbilityData data = machine.data;
            data.setCurrentAbility(AbilityCategory.ELECTROMASTER);
            data.learnSkill("arc_gen");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AcademyItems.MAGNETIC_COIL.get()));
            player.getInventory().setItem(FACTOR_SLOT, new ItemStack(AcademyItems.FACTOR_VECMANIP.get()));
            int ticks = machine.ticks(ProgressionData.resetStimulations(3));

            data.setPlayerLevel(2);
            machine.start(LearnSkillPacket.RESET_ACTION);
            machine.tick(ticks);
            helper.assertTrue(data.getCurrentAbility() == AbilityCategory.ELECTROMASTER && !player.getMainHandItem().isEmpty(),
                    "a level 2 ability was reset");

            data.setPlayerLevel(3);
            machine.start(LearnSkillPacket.RESET_ACTION);
            machine.tick(ticks - 1);
            helper.assertTrue(data.hasLearnedSkill("arc_gen") && !player.getMainHandItem().isEmpty(), "reset settled too early");
            machine.tick(1);
            helper.assertTrue(data.getCurrentAbility() == AbilityCategory.VECMANIP && data.getPlayerLevel() == 2
                    && !data.hasLearnedSkill("arc_gen") && player.getMainHandItem().isEmpty()
                    && player.getInventory().getItem(FACTOR_SLOT).isEmpty(), "reset did not swap the ability for its materials");
        }
        helper.succeed();
    }

    /** 一台充满电的高级开发机和站在旁边的生存模式玩家。 */
    private static final class Machine implements AutoCloseable {
        final RecheckPlayers.Session session;
        final ServerPlayer player;
        final PlayerAbilityData data;
        final Optional<BlockPos> pos;
        final DevMachineBlockEntity block;

        Machine(GameTestHelper helper) {
            session = RecheckPlayers.connect(helper);
            player = session.player();
            player.setGameMode(GameType.SURVIVAL);
            data = player.getData(AcademyAttachments.PLAYER_ABILITY);
            BlockPos at = helper.absolutePos(new BlockPos(3, 2, 3));
            helper.getLevel().setBlock(at, AcademyBlocks.DEV_ADVANCED.get().defaultBlockState(), 2);
            block = (DevMachineBlockEntity) helper.getLevel().getBlockEntity(at);
            player.setPos(at.getX() + 2, at.getY(), at.getZ());
            pos = Optional.of(at);
        }

        int ticks(int stimulations) { return stimulations * DevMachineType.ADVANCED.developmentTicksPerStimulation(); }

        void start(String action) {
            block.setEnergy(DevMachineBlockEntity.maxEnergy(DevMachineType.ADVANCED));
            PayloadRateLimiter.forget(player.getUUID());
            UUID nonce = DevLearningSessionManager.issue(player, DevMachineType.ADVANCED, pos);
            LearnSkillPacket.handle(new LearnSkillPacket(action, DevMachineType.ADVANCED.ordinal(), pos, nonce), context());
        }

        void tick(int count) {
            for (int i = 0; i < count; i++) {
                block.setEnergy(DevMachineBlockEntity.maxEnergy(DevMachineType.ADVANCED));
                DevLearningSessionManager.tick(player);
            }
        }

        private IPayloadContext context() {
            return (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                    new Class<?>[] {IPayloadContext.class}, (proxy, method, args) -> {
                        if (method.getName().equals("player")) return player;
                        if (method.getName().equals("enqueueWork") && args[0] instanceof Runnable work) {
                            work.run();
                            return CompletableFuture.completedFuture(null);
                        }
                        throw new UnsupportedOperationException(method.getName());
                    });
        }

        @Override public void close() { session.close(); }
    }
}
