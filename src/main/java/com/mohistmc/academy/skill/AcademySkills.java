package com.mohistmc.academy.skill;

import static com.mohistmc.academy.skill.AbilityCategory.*;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.skill.ability.MagManipEffect;
import com.mohistmc.academy.skill.ability.aerohand.AeroSeparatorEffect;
import com.mohistmc.academy.skill.ability.aerohand.AeroToggleEffect;
import com.mohistmc.academy.skill.ability.aerohand.AirBladeEffect;
import com.mohistmc.academy.skill.ability.aerohand.AirCoolingEffect;
import com.mohistmc.academy.skill.ability.aerohand.AirJetEffect;
import com.mohistmc.academy.skill.ability.aerohand.AirWallEffect;
import com.mohistmc.academy.skill.ability.aerohand.BomberLanceEffect;
import com.mohistmc.academy.skill.ability.aerohand.StormCoreEffect;
import com.mohistmc.academy.skill.ability.aerohand.VolcanicBallEffect;
import com.mohistmc.academy.skill.ability.electromaster.ArcGenEffect;
import com.mohistmc.academy.skill.ability.electromaster.BodyIntensifyEffect;
import com.mohistmc.academy.skill.ability.electromaster.ChargingEffect;
import com.mohistmc.academy.skill.ability.electromaster.MagMovementEffect;
import com.mohistmc.academy.skill.ability.electromaster.MineDetectEffect;
import com.mohistmc.academy.skill.ability.electromaster.RailgunEffect;
import com.mohistmc.academy.skill.ability.electromaster.ThunderBoltEffect;
import com.mohistmc.academy.skill.ability.electromaster.ThunderClapEffect;
import com.mohistmc.academy.skill.ability.meltdowner.ElectronBombEffect;
import com.mohistmc.academy.skill.ability.meltdowner.ElectronMissileEffect;
import com.mohistmc.academy.skill.ability.meltdowner.JetEngineEffect;
import com.mohistmc.academy.skill.ability.meltdowner.LightShieldEffect;
import com.mohistmc.academy.skill.ability.meltdowner.MeltdownerEffect;
import com.mohistmc.academy.skill.ability.meltdowner.MineRayBasicEffect;
import com.mohistmc.academy.skill.ability.meltdowner.MineRayExpertEffect;
import com.mohistmc.academy.skill.ability.meltdowner.MineRayLuckEffect;
import com.mohistmc.academy.skill.ability.meltdowner.RayBarrageEffect;
import com.mohistmc.academy.skill.ability.meltdowner.ScatterBombEffect;
import com.mohistmc.academy.skill.ability.telekinesis.CruiseBombEffect;
import com.mohistmc.academy.skill.ability.telekinesis.OverloadThinkingEffect;
import com.mohistmc.academy.skill.ability.telekinesis.PaperDrillEffect;
import com.mohistmc.academy.skill.ability.telekinesis.PsychoNeedlingEffect;
import com.mohistmc.academy.skill.ability.telekinesis.PsychoSlamEffect;
import com.mohistmc.academy.skill.ability.telekinesis.PsychoThrowingEffect;
import com.mohistmc.academy.skill.ability.telekinesis.PsychoTransmissionEffect;
import com.mohistmc.academy.skill.ability.telekinesis.TelekinesisToggleEffect;
import com.mohistmc.academy.skill.ability.teleporter.FlashingEffect;
import com.mohistmc.academy.skill.ability.teleporter.FleshRippingEffect;
import com.mohistmc.academy.skill.ability.teleporter.LocationTeleportEffect;
import com.mohistmc.academy.skill.ability.teleporter.MarkTeleportEffect;
import com.mohistmc.academy.skill.ability.teleporter.PenetrateTeleportEffect;
import com.mohistmc.academy.skill.ability.teleporter.ShiftTpEffect;
import com.mohistmc.academy.skill.ability.teleporter.ThreateningTeleportEffect;
import com.mohistmc.academy.skill.ability.vecmanip.BloodRetroEffect;
import com.mohistmc.academy.skill.ability.vecmanip.DirBlastEffect;
import com.mohistmc.academy.skill.ability.vecmanip.DirShockEffect;
import com.mohistmc.academy.skill.ability.vecmanip.GroundShockEffect;
import com.mohistmc.academy.skill.ability.vecmanip.PlasmaCannonEffect;
import com.mohistmc.academy.skill.ability.vecmanip.StormWingEffect;
import com.mohistmc.academy.skill.ability.vecmanip.VecAccelEffect;
import com.mohistmc.academy.skill.ability.vecmanip.VecDeviationEffect;
import com.mohistmc.academy.skill.ability.vecmanip.VecReflectionEffect;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 模组自带的全部技能。加一个技能：在对应的树里加一条，效果类放进 {@code skill/ability}，
 * 有客户端表现的再在 {@code client/skill} 里加一个类，最后补上图标和语言文件。
 *
 * <p>同一棵树里的先后顺序就是 {@code /aim} 的编号，新技能只能加在通用课程前面。
 */
public final class AcademySkills {
    public static final DeferredRegister<Skill> SKILLS =
            DeferredRegister.create(SkillRegistry.KEY, AcademyCraft.MODID);

    static {
        SKILLS.makeRegistry(builder -> builder.sync(true).onBake(SkillRegistry::index));
        electromaster();
        meltdowner();
        teleporter();
        vecmanip();
        aerohand();
        telekinesis();
    }

    private AcademySkills() {}

    private static void skill(Skill.Builder skill) {
        SKILLS.register(skill.id(), skill::build);
    }

    private static void electromaster() {
        // 电弧激发
        skill(new Skill.Builder("arc_gen", ELECTROMASTER, 1).effect(ArcGenEffect::new)
                .position(24, 46)
                .cpCost(10).overload(5)
                .damage(5, 9));

        // 电流回冲
        skill(new Skill.Builder("charging", ELECTROMASTER, 1).effect(ChargingEffect::new)
                .position(55, 18)
                .prereq("arc_gen", 0.3f)
                .cpCost(5).overload(10));

        // 电磁牵引
        skill(new Skill.Builder("mag_movement", ELECTROMASTER, 2).effect(MagMovementEffect::new)
                .position(137, 35)
                .prereq("arc_gen", 0.0f)
                .prereq("charging", 0.7f)
                .cpCost(8).overload(15));

        // 磁场控制
        skill(new Skill.Builder("mag_manip", ELECTROMASTER, 2).effect(MagManipEffect::new)
                .position(204, 33)
                .prereq("mag_movement", 0.5f)
                .cpCost(15).overload(20));

        // 矿物探测
        skill(new Skill.Builder("mine_detect", ELECTROMASTER, 3).effect(MineDetectEffect::new)
                .position(225, 12)
                .prereq("mag_manip", 1.0f)
                .cpCost(20).overload(10));

        // 生物电强化
        skill(new Skill.Builder("body_intensify", ELECTROMASTER, 3).effect(BodyIntensifyEffect::new)
                .position(97.1, 15)
                .prereq("arc_gen", 1.0f).prereq("charging", 1.0f)
                .cpCost(30).overload(40));

        // 雷击之枪
        skill(new Skill.Builder("thunder_bolt", ELECTROMASTER, 4).effect(ThunderBoltEffect::new)
                .position(86, 67)
                .prereq("arc_gen", 0.0f)
                .prereq("charging", 0.7f)
                .cpCost(40).overload(30)
                .damage(10, 25));

        // 超电磁炮
        skill(new Skill.Builder("railgun", ELECTROMASTER, 4).effect(RailgunEffect::new)
                .position(164, 59)
                .prereq("thunder_bolt", 0.3f).prereq("mag_manip", 1.0f)
                .cpCost(80).overload(60)
                .damage(60, 110));

        // 终极落雷
        skill(new Skill.Builder("thunder_clap", ELECTROMASTER, 5).effect(ThunderClapEffect::new)
                .position(204, 80)
                .prereq("thunder_bolt", 1.0f)
                .cpCost(100).overload(80));

        courses(ELECTROMASTER);
    }

    private static void meltdowner() {
        // 电子弹
        skill(new Skill.Builder("electron_bomb", MELTDOWNER, 1).effect(ElectronBombEffect::new)
                .position(15, 45)
                .cpCost(5).overload(2));

        // 辐射强化(被动)
        skill(new Skill.Builder("rad_intensify", MELTDOWNER, 1)
                .position(35, 75)
                .type(SkillType.PASSIVE)
                .prereq("electron_bomb", 0.5f));

        // 散射弹
        skill(new Skill.Builder("scatter_bomb", MELTDOWNER, 2).effect(ScatterBombEffect::new)
                .position(70, 50)
                .prereq("electron_bomb", 0.8f)
                .cpCost(25).overload(50)
                .damagePerHit(5, 9));

        // 光盾
        skill(new Skill.Builder("light_shield", MELTDOWNER, 2).effect(LightShieldEffect::new)
                .position(55, 15)
                .prereq("electron_bomb", 1.0f)
                .cpCost(40).overload(30));

        // 原子崩坏
        skill(new Skill.Builder("meltdowner", MELTDOWNER, 3).effect(MeltdownerEffect::new)
                .position(115, 40)
                .prereq("scatter_bomb", 0.8f).prereq("light_shield", 0.8f)
                .cpCost(60).overload(50)
                .damage(18, 50));

        // 矿物射线(基础)
        skill(new Skill.Builder("mine_ray_basic", MELTDOWNER, 3).effect(MineRayBasicEffect::new)
                .position(140, 70)
                .prereq("meltdowner", 0.3f)
                .cpCost(10).overload(5));

        // 射线弹幕
        skill(new Skill.Builder("ray_barrage", MELTDOWNER, 4).effect(RayBarrageEffect::new)
                .position(140, 10)
                .prereq("meltdowner", 0.5f)
                .cpCost(50).overload(40));

        // 喷射引擎
        skill(new Skill.Builder("jet_engine", MELTDOWNER, 4).effect(JetEngineEffect::new)
                .position(170, 32)
                .prereq("meltdowner", 1.0f)
                .cpCost(35).overload(25));

        // 矿物射线(专家)
        skill(new Skill.Builder("mine_ray_expert", MELTDOWNER, 4).effect(MineRayExpertEffect::new)
                .position(172, 70)
                .prereq("mine_ray_basic", 0.8f)
                .cpCost(12).overload(5));

        // 矿物射线(幸运)
        skill(new Skill.Builder("mine_ray_luck", MELTDOWNER, 5).effect(MineRayLuckEffect::new)
                .position(205, 82)
                .prereq("mine_ray_expert", 1.0f)
                .cpCost(15).overload(5));

        // 电子导弹
        skill(new Skill.Builder("electron_missile", MELTDOWNER, 5).effect(ElectronMissileEffect::new)
                .position(210, 35)
                .prereq("jet_engine", 0.3f)
                .cpCost(70).overload(60)
                .damagePerHit(10, 18));

        courses(MELTDOWNER);
    }

    private static void teleporter() {
        // 威胁传送
        skill(new Skill.Builder("threatening_teleport", TELEPORTER, 1).effect(ThreateningTeleportEffect::new)
                .position(14, 42)
                .cpCost(0).overload(0)
                .damagePerHit(3, 6));

        // 维度折叠定理(被动)
        skill(new Skill.Builder("dim_folding_theorem", TELEPORTER, 1)
                .position(50, 75)
                .type(SkillType.PASSIVE)
                .prereq("threatening_teleport", 0.2f));

        // 穿透传送
        skill(new Skill.Builder("penetrate_teleport", TELEPORTER, 2).effect(PenetrateTeleportEffect::new)
                .position(60, 46)
                .prereq("threatening_teleport", 0.5f)
                .cpCost(0).overload(0));

        // 标记传送
        skill(new Skill.Builder("mark_teleport", TELEPORTER, 2).effect(MarkTeleportEffect::new)
                .position(70, 16)
                .prereq("threatening_teleport", 0.4f)
                .cpCost(0).overload(0));

        // 撕裂肉体
        skill(new Skill.Builder("flesh_ripping", TELEPORTER, 3).effect(FleshRippingEffect::new)
                .position(130, 12)
                .prereq("mark_teleport", 0.5f).prereq("penetrate_teleport", 0.5f)
                .cpCost(0).overload(0));

        // 位置传送
        skill(new Skill.Builder("location_teleport", TELEPORTER, 3).effect(LocationTeleportEffect::new)
                .position(118, 50)
                .prereq("penetrate_teleport", 0.8f).prereq("mark_teleport", 0.8f)
                .cpCost(0).overload(0));

        // 位移传送
        skill(new Skill.Builder("shift_tp", TELEPORTER, 4).effect(ShiftTpEffect::new)
                .position(175, 47)
                .prereq("location_teleport", 0.5f)
                .cpCost(0).overload(0));

        // 空间波动(被动)
        skill(new Skill.Builder("space_fluct", TELEPORTER, 4)
                .position(160, 80)
                .type(SkillType.PASSIVE)
                .prereq("shift_tp", 0.0f));

        // 闪烁
        skill(new Skill.Builder("flashing", TELEPORTER, 5).effect(FlashingEffect::new)
                .position(220, 20)
                .prereq("shift_tp", 0.8f)
                .cpCost(0).overload(0));

        courses(TELEPORTER);
    }

    private static void vecmanip() {
        // 定向冲击
        skill(new Skill.Builder("dir_shock", VECMANIP, 1).effect(DirShockEffect::new)
                .position(16, 45)
                .cpCost(50).overload(18)
                .damage(7, 15));

        // 地面冲击
        skill(new Skill.Builder("ground_shock", VECMANIP, 1).effect(GroundShockEffect::new)
                .position(64, 85)
                .prereq("dir_shock", 0.0f)
                .cpCost(80).overload(15)
                .damage(4, 6));

        // 矢量加速
        skill(new Skill.Builder("vec_accel", VECMANIP, 2).effect(VecAccelEffect::new)
                .position(76, 40)
                .prereq("dir_shock", 0.0f)
                .cpCost(120).overload(30));

        // 矢量偏转(被动)
        skill(new Skill.Builder("vec_deviation", VECMANIP, 2).effect(VecDeviationEffect::new)
                .position(145, 53)
                .prereq("vec_accel", 0.0f)
                .type(SkillType.ACTIVE).cpCost(0).overload(0));

        // 定向爆破
        skill(new Skill.Builder("dir_blast", VECMANIP, 3).effect(DirBlastEffect::new)
                .position(136, 80)
                .prereq("ground_shock", 0.0f)
                .cpCost(160).overload(50)
                .damage(10, 25));

        // 风暴之翼
        skill(new Skill.Builder("storm_wing", VECMANIP, 3).effect(StormWingEffect::new)
                .position(130, 20)
                .prereq("vec_accel", 0.0f)
                .cpCost(40).overload(10));

        // 血液回流
        skill(new Skill.Builder("blood_retro", VECMANIP, 4).effect(BloodRetroEffect::new)
                .position(204, 83)
                .prereq("dir_blast", 0.0f)
                .cpCost(280).overload(55)
                .damage(30, 60));

        // 矢量反射
        skill(new Skill.Builder("vec_reflection", VECMANIP, 4).effect(VecReflectionEffect::new)
                .position(210, 50)
                .prereq("vec_deviation", 0.0f)
                .cpCost(15).overload(350));

        // 等离子炮
        skill(new Skill.Builder("plasma_cannon", VECMANIP, 5).effect(PlasmaCannonEffect::new)
                .position(175, 14)
                .prereq("storm_wing", 0.0f)
                .cpCost(18).overload(500)
                .damage(80, 150));

        courses(VECMANIP);
    }

    private static void aerohand() {
        // 火山球
        skill(new Skill.Builder("volcanic_ball", AEROHAND, 1).effect(VolcanicBallEffect::new)
                .position(20, 25)
                .cpCost(40).overload(40));

        // 上升气流(被动)
        skill(new Skill.Builder("ascending_air", AEROHAND, 1)
                .position(30, 70)
                .type(SkillType.PASSIVE)
                );

        // 空气刃
        skill(new Skill.Builder("air_blade", AEROHAND, 2).effect(AirBladeEffect::new)
                .position(65, 20)
                .prereq("volcanic_ball", 0.5f)
                .cpCost(100).overload(60));

        // 气流(被动)
        skill(new Skill.Builder("airflow", AEROHAND, 2)
                .position(75, 85)
                .type(SkillType.PASSIVE)
                .prereq("ascending_air", 0.5f));

        // 空气冷却
        skill(new Skill.Builder("air_cooling", AEROHAND, 3).effect(AirCoolingEffect::new)
                .position(80, 55)
                .prereq("ascending_air", 0.0f)
                // Cooling must remain usable at maximum overload and must not
                // first heat the player it is meant to cool.
                .cpCost(400).overload(0));

        // 空气墙
        skill(new Skill.Builder("air_wall", AEROHAND, 3).effect(AirWallEffect::new)
                .position(110, 35)
                .prereq("air_blade", 0.5f)
                .cpCost(500).overload(90));

        // 空气喷射
        skill(new Skill.Builder("air_jet", AEROHAND, 3).effect(AirJetEffect::new)
                .position(120, 75)
                .prereq("airflow", 0.1f)
                .cpCost(200).overload(80));

        // 轰炸长矛
        skill(new Skill.Builder("bomber_lance", AEROHAND, 4).effect(BomberLanceEffect::new)
                .position(150, 10)
                .prereq("air_blade", 0.5f)
                .cpCost(600).overload(240));

        // 攻击装甲（原版为按键开关的持续主动技能）
        skill(new Skill.Builder("offense_armour", AEROHAND, 4).effect(() -> new AeroToggleEffect("offense_armour"))
                .position(160, 45)
                .prereq("air_wall", 1.0f));

        // 飞行（原版为按键开关的持续主动技能）
        skill(new Skill.Builder("flying", AEROHAND, 4).effect(() -> new AeroToggleEffect("flying"))
                .position(165, 85)
                .prereq("air_jet", 0.5f));

        // 空气分离器
        skill(new Skill.Builder("aero_separator", AEROHAND, 5).effect(AeroSeparatorEffect::new)
                .position(200, 25)
                .prereq("bomber_lance", 0.5f)
                .cpCost(1200).overload(480));

        // 风暴核心
        skill(new Skill.Builder("storm_core", AEROHAND, 5).effect(StormCoreEffect::new)
                .position(205, 65)
                .prereq("flying", 0.5f)
                .cpCost(3000).overload(300));

        courses(AEROHAND);
    }

    private static void telekinesis() {
        // 念力投掷
        skill(new Skill.Builder("psycho_throwing", TELEKINESIS, 1).effect(PsychoThrowingEffect::new)
                .position(20, 25)
                .cpCost(400).overload(30));

        // 念力传输
        skill(new Skill.Builder("psycho_transmission", TELEKINESIS, 1).effect(PsychoTransmissionEffect::new)
                .position(30, 65)
                .cpCost(0).overload(5));

        // 念力针
        skill(new Skill.Builder("psycho_needling", TELEKINESIS, 2).effect(PsychoNeedlingEffect::new)
                .position(65, 20)
                .prereq("psycho_throwing", 0.5f)
                .cpCost(800).overload(20));

        // 绝缘(被动)
        skill(new Skill.Builder("insulation", TELEKINESIS, 1)
                .position(70, 70)
                .type(SkillType.PASSIVE)
                .prereq("psycho_transmission", 0.0f));

        // 巡航炸弹
        skill(new Skill.Builder("cruise_bomb", TELEKINESIS, 3).effect(CruiseBombEffect::new)
                .position(110, 15)
                .prereq("psycho_needling", 0.5f)
                .cpCost(0).overload(0));

        // 过载思维
        skill(new Skill.Builder("overload_thinking", TELEKINESIS, 3).effect(OverloadThinkingEffect::new)
                .position(115, 55)
                .prereq("insulation", 0.0f)
                .cpCost(0).overload(0));

        // 完美纸张(被动)
        skill(new Skill.Builder("perfect_paper", TELEKINESIS, 3)
                .position(120, 85)
                .type(SkillType.PASSIVE)
                .prereq("insulation", 0.0f));

        // 念力猛击
        skill(new Skill.Builder("psycho_slam", TELEKINESIS, 4).effect(PsychoSlamEffect::new)
                .position(160, 30)
                .prereq("cruise_bomb", 0.5f)
                .cpCost(3000).overload(180));

        // 念力硬化（原版为按键开关的持续主动技能）
        skill(new Skill.Builder("psycho_harden", TELEKINESIS, 4).effect(() -> new TelekinesisToggleEffect("psycho_harden"))
                .position(165, 60)
                .prereq("overload_thinking", 0.5f));

        // 液态阴影（原版为按键开关的持续主动技能）
        skill(new Skill.Builder("liquid_shadow", TELEKINESIS, 5).effect(() -> new TelekinesisToggleEffect("liquid_shadow"))
                .position(190, 15)
                .prereq("cruise_bomb", 0.9f));

        // 纸张钻头
        skill(new Skill.Builder("paper_drill", TELEKINESIS, 5).effect(PaperDrillEffect::new)
                .position(205, 80)
                .prereq("perfect_paper", 0.5f)
                .cpCost(4000).overload(120));

        courses(TELEKINESIS);
    }

    /** 六棵树共用同样三门课程，id 相同，所以注册名带上类别。1.12.2 把它们排在每棵树的最后。 */
    private static void courses(AbilityCategory category) {
        // 大脑训练课程(被动)
        course(new Skill.Builder("brain_course", category, 3)
                .position(30, 110));

        // 大脑训练课程(高级)(被动)
        course(new Skill.Builder("brain_course_advanced", category, 4)
                .position(115, 110)
                .prereq("brain_course", 0.0f));

        // 思维修养课程(被动)
        course(new Skill.Builder("mind_course", category, 5)
                .position(205, 110)
                .prereq("brain_course_advanced", 0.0f));
    }

    private static void course(Skill.Builder course) {
        SKILLS.register(course.category().id() + "/" + course.id(), course.course()::build);
    }
}
