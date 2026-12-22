package com.mohistmc.academy.gametest;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.skill.AbilityCategory;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.Skill;
import com.mohistmc.academy.skill.SkillEffect;
import com.mohistmc.academy.skill.SkillRegistry;
import com.mohistmc.academy.skill.SkillType;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import net.minecraft.core.Registry;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 技能表是整合包和存档都依赖的公开数据：顺序、等级、位置和前置都不能悄悄变。 */
@GameTestHolder(AcademyCraft.MODID)
@PrefixGameTestTemplate(false)
public final class SkillCatalogGameTests {
    private static final DecimalFormat NUMBER = new DecimalFormat("0.###", DecimalFormatSymbols.getInstance(Locale.ROOT));

    private SkillCatalogGameTests() {}

    /** 每行：id 等级 类型 坐标 前置:熟练度… 前四棵树来自 1.12.2 最终版，后两棵来自 ExtraAcC。 */
    @GameTest(template = "empty")
    public static void skillTreesMatchTheOriginals(GameTestHelper helper) {
        tree(helper, AbilityCategory.ELECTROMASTER, """
                arc_gen 1 active 24,46
                charging 1 active 55,18 arc_gen:0.3
                mag_movement 2 active 137,35 arc_gen:0 charging:0.7
                mag_manip 2 active 204,33 mag_movement:0.5
                mine_detect 3 active 225,12 mag_manip:1
                body_intensify 3 active 97.1,15 arc_gen:1 charging:1
                thunder_bolt 4 active 86,67 arc_gen:0 charging:0.7
                railgun 4 active 164,59 thunder_bolt:0.3 mag_manip:1
                thunder_clap 5 active 204,80 thunder_bolt:1
                brain_course 3 passive 30,110 any_level_3:0
                brain_course_advanced 4 passive 115,110 brain_course:0 any_level_4:0
                mind_course 5 passive 205,110 brain_course_advanced:0 any_level_5:0
                """);
        tree(helper, AbilityCategory.MELTDOWNER, """
                electron_bomb 1 active 15,45
                rad_intensify 1 passive 35,75 electron_bomb:0.5
                scatter_bomb 2 active 70,50 electron_bomb:0.8
                light_shield 2 active 55,15 electron_bomb:1
                meltdowner 3 active 115,40 scatter_bomb:0.8 light_shield:0.8
                mine_ray_basic 3 active 140,70 meltdowner:0.3
                ray_barrage 4 active 140,10 meltdowner:0.5
                jet_engine 4 active 170,32 meltdowner:1
                mine_ray_expert 4 active 172,70 mine_ray_basic:0.8
                mine_ray_luck 5 active 205,82 mine_ray_expert:1
                electron_missile 5 active 210,35 jet_engine:0.3
                brain_course 3 passive 30,110 any_level_3:0
                brain_course_advanced 4 passive 115,110 brain_course:0 any_level_4:0
                mind_course 5 passive 205,110 brain_course_advanced:0 any_level_5:0
                """);
        tree(helper, AbilityCategory.TELEPORTER, """
                threatening_teleport 1 active 14,42
                dim_folding_theorem 1 passive 50,75 threatening_teleport:0.2
                penetrate_teleport 2 active 60,46 threatening_teleport:0.5
                mark_teleport 2 active 70,16 threatening_teleport:0.4
                flesh_ripping 3 active 130,12 mark_teleport:0.5 penetrate_teleport:0.5
                location_teleport 3 active 118,50 penetrate_teleport:0.8 mark_teleport:0.8
                shift_tp 4 active 175,47 location_teleport:0.5
                space_fluct 4 passive 160,80 shift_tp:0
                flashing 5 active 220,20 shift_tp:0.8
                brain_course 3 passive 30,110 any_level_3:0
                brain_course_advanced 4 passive 115,110 brain_course:0 any_level_4:0
                mind_course 5 passive 205,110 brain_course_advanced:0 any_level_5:0
                """);
        tree(helper, AbilityCategory.VECMANIP, """
                dir_shock 1 active 16,45
                ground_shock 1 active 64,85 dir_shock:0
                vec_accel 2 active 76,40 dir_shock:0
                vec_deviation 2 active 145,53 vec_accel:0
                dir_blast 3 active 136,80 ground_shock:0
                storm_wing 3 active 130,20 vec_accel:0
                blood_retro 4 active 204,83 dir_blast:0
                vec_reflection 4 active 210,50 vec_deviation:0
                plasma_cannon 5 active 175,14 storm_wing:0
                brain_course 3 passive 30,110 any_level_3:0
                brain_course_advanced 4 passive 115,110 brain_course:0 any_level_4:0
                mind_course 5 passive 205,110 brain_course_advanced:0 any_level_5:0
                """);
        tree(helper, AbilityCategory.AEROHAND, """
                volcanic_ball 1 active 20,25
                ascending_air 1 passive 30,70
                air_blade 2 active 65,20 volcanic_ball:0.5
                airflow 2 passive 75,85 ascending_air:0.5
                air_cooling 3 active 80,55 ascending_air:0
                air_wall 3 active 110,35 air_blade:0.5
                air_jet 3 active 120,75 airflow:0.1
                bomber_lance 4 active 150,10 air_blade:0.5
                offense_armour 4 active 160,45 air_wall:1
                flying 4 active 165,85 air_jet:0.5
                aero_separator 5 active 200,25 bomber_lance:0.5
                storm_core 5 active 205,65 flying:0.5
                brain_course 3 passive 30,110 any_level_3:0
                brain_course_advanced 4 passive 115,110 brain_course:0 any_level_4:0
                mind_course 5 passive 205,110 brain_course_advanced:0 any_level_5:0
                """);
        tree(helper, AbilityCategory.TELEKINESIS, """
                psycho_throwing 1 active 20,25
                psycho_transmission 1 active 30,65
                psycho_needling 2 active 65,20 psycho_throwing:0.5
                insulation 1 passive 70,70 psycho_transmission:0
                cruise_bomb 3 active 110,15 psycho_needling:0.5
                overload_thinking 3 active 115,55 insulation:0
                perfect_paper 3 passive 120,85 insulation:0
                psycho_slam 4 active 160,30 cruise_bomb:0.5
                psycho_harden 4 active 165,60 overload_thinking:0.5
                liquid_shadow 5 active 190,15 cruise_bomb:0.9
                paper_drill 5 active 205,80 perfect_paper:0.5
                brain_course 3 passive 30,110 any_level_3:0
                brain_course_advanced 4 passive 115,110 brain_course:0 any_level_4:0
                mind_course 5 passive 205,110 brain_course_advanced:0 any_level_5:0
                """);
        helper.succeed();
    }

    /** 别的模组和数据包可能引用注册名。通用课程每棵树一份，但只算一个 id。 */
    @GameTest(template = "empty")
    public static void skillsAreRegisteredUnderStableNames(GameTestHelper helper) {
        Registry<Skill> registry = helper.getLevel().registryAccess().registryOrThrow(SkillRegistry.KEY);
        for (Skill skill : registry) {
            String path = (skill.isCourse() ? skill.getCategory().id() + "/" : "") + skill.getId();
            helper.assertValueEqual(registry.getKey(skill).toString(), "academy:" + path, "registry name");
            helper.assertTrue(SkillRegistry.getSkill(skill.getCategory(), skill.getId()) == skill, path + " lookup");
        }
        helper.assertValueEqual(registry.size(), 79, "tree nodes");
        helper.assertValueEqual(SkillRegistry.getAllSkills().size(), 64, "skill ids");
        helper.assertTrue(SkillRegistry.getSkill(AbilityCategory.MELTDOWNER, "railgun") == null, "railgun is not a meltdowner skill");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void everyActiveSkillHasABehaviour(GameTestHelper helper) {
        for (Skill skill : SkillRegistry.getAllSkills())
            helper.assertTrue(skill.getType() != SkillType.ACTIVE || skill.hasEffect(),
                    skill.getId() + " can be assigned to a key but does nothing");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void heldSkillsKeepTheirSessionRules(GameTestHelper helper) {
        PlayerAbilityData data = new PlayerAbilityData();
        for (String id : List.of("shift_tp", "penetrate_teleport", "flesh_ripping", "threatening_teleport", "mark_teleport"))
            helper.assertTrue(SkillRegistry.getEffect(id) instanceof ChargingSkillEffect held && held.releasesOnKeyUp(),
                    id + " must be aimed while held and fire on release");
        helper.assertFalse(((ChargingSkillEffect) SkillRegistry.getEffect("thunder_clap")).releasesOnKeyUp(),
                "letting go of Thunder Clap early must cancel it");
        for (String id : List.of("mag_manip", "paper_drill", "threatening_teleport", "flesh_ripping"))
            helper.assertTrue(((ChargingSkillEffect) SkillRegistry.getEffect(id)).getSessionTimeoutTicks(data)
                    == Integer.MAX_VALUE, id + " must not time out while held");
        for (String id : List.of("offense_armour", "flying", "psycho_harden", "liquid_shadow", "cruise_bomb",
                "psycho_transmission"))
            helper.assertTrue(SkillRegistry.getEffect(id).managesOwnCooldown(), id + " must start its cooldown when it ends");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void addonCooldownsTruncateInsteadOfRounding(GameTestHelper helper) {
        // 20→5 刻，熟练度 50% 时是 12.5，ExtraAcC 用 (int) 截断。
        SkillEffect effect = SkillRegistry.getEffect("volcanic_ball");
        helper.assertValueEqual(effect.getCooldownTicks(.5f), 12, "volcanic_ball cooldown");
        helper.succeed();
    }

    private static void tree(GameTestHelper helper, AbilityCategory category, String expected) {
        String actual = SkillRegistry.getSkillsByCategory(category).stream().map(SkillCatalogGameTests::describe)
                .collect(Collectors.joining("\n", "", "\n"));
        helper.assertValueEqual(actual, expected, category.id() + " tree");
    }

    private static String describe(Skill skill) {
        return skill.getId() + " " + skill.getLevel() + " " + skill.getType().name().toLowerCase(Locale.ROOT) + " "
                + NUMBER.format(skill.getTreeX()) + "," + NUMBER.format(skill.getTreeY())
                + skill.getPrerequisites().stream().map(p -> " " + p.skillId() + ":" + NUMBER.format(p.proficiencyRequired()))
                        .collect(Collectors.joining());
    }
}
