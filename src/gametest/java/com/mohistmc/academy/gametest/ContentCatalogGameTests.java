package com.mohistmc.academy.gametest;

import com.google.gson.JsonParser;
import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.crafting.ImagFusorRecipe;
import com.mohistmc.academy.skill.AbilityCategory;
import com.mohistmc.academy.world.AcademyBlocks;
import com.mohistmc.academy.world.AcademyEntities;
import com.mohistmc.academy.world.AcademyItems;
import com.mohistmc.academy.world.item.BaseFactor;
import com.mojang.serialization.JsonOps;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 方块、物品、实体的注册结果。 */
@GameTestHolder(AcademyCraft.MODID)
@PrefixGameTestTemplate(false)
public final class ContentCatalogGameTests {
    /** 只由机器自己放置的方块，玩家拿不到。 */
    private static final Set<String> INTERNAL_BLOCKS = Set.of("mag_manip_escrow", "windgen_base_sub", "phase_liquid",
            "matrix_sub", "dev_normal_sub", "dev_advanced_sub", "windgen_fan_block");
    /** 不是完整立方体的模型；其余方块都应遮挡相邻的面，否则区块网格会变大。 */
    private static final Set<String> SEE_THROUGH = Set.of("cat_engine", "dev_normal", "dev_normal_sub", "dev_advanced",
            "dev_advanced_sub", "matrix", "matrix_sub", "phase_gen", "solar_gen", "windgen_base", "windgen_base_sub",
            "windgen_main", "windgen_pillar", "windgen_fan_block", "phase_liquid", "mag_manip_escrow");

    private ContentCatalogGameTests() {}

    @GameTest(template = "empty")
    public static void onlyFullCubesHideNeighbouringFaces(GameTestHelper helper) {
        for (var entry : AcademyBlocks.BLOCKS.getEntries()) {
            String id = entry.getId().getPath();
            helper.assertTrue(entry.get().defaultBlockState().canOcclude() != SEE_THROUGH.contains(id), id + " occlusion");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void everyPlayerBlockHasItsOwnItemAndInternalPartsHaveNone(GameTestHelper helper) {
        for (var entry : AcademyBlocks.BLOCKS.getEntries()) {
            Block block = entry.get();
            String id = entry.getId().getPath();
            if (INTERNAL_BLOCKS.contains(id)) helper.assertTrue(block.asItem() == Items.AIR, id + " must not be obtainable");
            else helper.assertTrue(BuiltInRegistries.ITEM.get(entry.getId()) instanceof BlockItem item
                    && item.getBlock() == block && block.asItem() == item, id + " needs a BlockItem with the same id");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void creativeTabListsEveryEntryOnce(GameTestHelper helper) {
        CreativeModeTab tab = AcademyItems.TABS.getEntries().iterator().next().get();
        // 重复加入同一个物品时原版会直接抛异常，玩家打开创造模式物品栏就会崩溃。
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(FeatureFlags.DEFAULT_FLAGS, true,
                helper.getLevel().registryAccess()));
        Set<net.minecraft.world.item.Item> shown = new HashSet<>();
        for (ItemStack stack : tab.getDisplayItems()) shown.add(stack.getItem());
        for (var entry : AcademyBlocks.BLOCKS.getEntries())
            if (!INTERNAL_BLOCKS.contains(entry.getId().getPath()))
                helper.assertTrue(shown.contains(entry.get().asItem()), entry.getId() + " is missing from the creative tab");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void structurePartsCarryTheirMachinesName(GameTestHelper helper) {
        Map.of(AcademyBlocks.MATRIX_SUB, "matrix", AcademyBlocks.DEV_NORMAL_SUB, "dev_normal",
                AcademyBlocks.DEV_ADVANCED_SUB, "dev_advanced", AcademyBlocks.WIND_GEN_BASE_SUB, "windgen_base",
                AcademyBlocks.WINDGEN_FAN, "windgen_main").forEach((part, machine) -> helper.assertValueEqual(
                        part.get().getDescriptionId(), "block.academy." + machine, part.getId() + " name"));
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void effectEntitiesAreNeverSaved(GameTestHelper helper) {
        // 它们依附于施法过程；写进存档的话，重启后会留下没有主人的光束。
        for (Supplier<? extends EntityType<?>> type : List.<Supplier<? extends EntityType<?>>>of(
                AcademyEntities.RAILGUN_BEAM, AcademyEntities.MELTDOWN_BEAM, AcademyEntities.MELTDOWN_BARRAGE,
                AcademyEntities.SHIELD_EFFECT, AcademyEntities.PLASMA_ORB, AcademyEntities.MD_BALL,
                AcademyEntities.BLOOD_SPRAY_DECAL, AcademyEntities.BLOOD_SPLASH, AcademyEntities.LEGACY_FIELD_EFFECT,
                AcademyEntities.STORM_WING_VISUAL)) {
            Entity entity = type.get().create(helper.getLevel());
            helper.assertFalse(entity.shouldBeSaved() && type.get().canSerialize(), entity + " would be written to the save");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void inductionFactorsMatchTheirCategory(GameTestHelper helper) {
        Set<AbilityCategory> found = new HashSet<>();
        for (var entry : AcademyItems.ITEMS.getEntries()) {
            if (!(entry.get() instanceof BaseFactor factor)) continue;
            helper.assertValueEqual(entry.getId().getPath(), "factor_" + factor.getCategory().id(), "factor id");
            helper.assertValueEqual(factor.getDefaultMaxStackSize(), 1, entry.getId() + " stack size");
            found.add(factor.getCategory());
        }
        helper.assertValueEqual(found, new HashSet<>(AbilityCategory.all()), "categories with a factor");
        for (var unit : List.of(AcademyItems.MATTER_UNIT_NONE, AcademyItems.MATTER_UNIT_PHASE_LIQUID))
            helper.assertValueEqual(unit.get().getDefaultMaxStackSize(), 16, unit.getId() + " stack size");
        helper.succeed();
    }

    /** 0.0.4–0.0.10 的数据包用的是 imag_fusing 和 phase_liquid。 */
    @GameTest(template = "empty")
    public static void oldImagFusorRecipesStillLoad(GameTestHelper helper) {
        var ops = helper.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        String now = "{'type':'academy:imag_fusor','input':{'item':'academy:crystal_low'},'phaseLiquid':3000,"
                + "'output':{'id':'academy:crystal_normal','count':1}}";
        for (String json : List.of(now, now.replace("imag_fusor", "imag_fusing").replace("phaseLiquid", "phase_liquid"))) {
            Recipe<?> recipe = Recipe.CODEC.parse(ops, JsonParser.parseString(json)).getOrThrow();
            helper.assertTrue(recipe instanceof ImagFusorRecipe fusion && fusion.phaseLiquid() == 3000 && fusion.inputCount() == 1
                    && fusion.output().is(AcademyItems.CRYSTAL_NORMAL.get()), "wrong recipe from " + json);
        }
        helper.succeed();
    }
}
