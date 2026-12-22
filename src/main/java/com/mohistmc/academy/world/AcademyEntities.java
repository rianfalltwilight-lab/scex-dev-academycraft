package com.mohistmc.academy.world;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.world.entity.PlasmaOrbEntity;
import com.mohistmc.academy.world.entity.CoinEntity;
import com.mohistmc.academy.world.entity.MagManipBlockEntity;
import com.mohistmc.academy.world.entity.EntitySilbarn;
import com.mohistmc.academy.world.entity.EntityMagHook;
import com.mohistmc.academy.world.entity.ExtraPaperPlaneEntity;
import com.mohistmc.academy.world.entity.PsychoProjectileEntity;
import com.mohistmc.academy.world.entity.AeroProjectileEntity;
import com.mohistmc.academy.world.entity.CruiseBombEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public class AcademyEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, AcademyCraft.MODID);
    public static final DeferredHolder<EntityType<?>, EntityType<com.mohistmc.academy.skill.ability.telekinesis.LiquidShadowEntity>> LIQUID_SHADOW = ENTITIES.register("liquid_shadow",
            () -> EntityType.Builder.of(com.mohistmc.academy.skill.ability.telekinesis.LiquidShadowEntity::new, MobCategory.MISC)
                    .sized(.6F, 1.8F).fireImmune().clientTrackingRange(8).updateInterval(1).noSave().noSummon().build("liquid_shadow"));

    public static final DeferredHolder<EntityType<?>, EntityType<CruiseBombEntity>> CRUISE_BOMB = ENTITIES.register("cruise_bomb",
            () -> EntityType.Builder.of(CruiseBombEntity::new, MobCategory.MISC).sized(.1F,.1F).fireImmune()
                    .clientTrackingRange(8).updateInterval(1).noSave().noSummon().build("cruise_bomb"));

    public static final DeferredHolder<EntityType<?>, EntityType<AeroProjectileEntity>> AERO_VOLCANIC_BALL = ENTITIES.register("aero_volcanic_ball",
            () -> EntityType.Builder.<AeroProjectileEntity>of((type, level) -> new AeroProjectileEntity(type, level, AeroProjectileEntity.Kind.VOLCANIC_BALL), MobCategory.MISC)
                    .sized(.2F, .2F).fireImmune().clientTrackingRange(8).updateInterval(1).noSave().noSummon().build("aero_volcanic_ball"));
    public static final DeferredHolder<EntityType<?>, EntityType<AeroProjectileEntity>> AERO_AIR_BLADE = ENTITIES.register("aero_air_blade",
            () -> EntityType.Builder.<AeroProjectileEntity>of((type, level) -> new AeroProjectileEntity(type, level, AeroProjectileEntity.Kind.AIR_BLADE), MobCategory.MISC)
                    .sized(2F, .02F).fireImmune().clientTrackingRange(8).updateInterval(1).noSave().noSummon().build("aero_air_blade"));
    public static final DeferredHolder<EntityType<?>, EntityType<AeroProjectileEntity>> AERO_BOMBER_LANCE = ENTITIES.register("aero_bomber_lance",
            () -> EntityType.Builder.<AeroProjectileEntity>of((type, level) -> new AeroProjectileEntity(type, level, AeroProjectileEntity.Kind.BOMBER_LANCE), MobCategory.MISC)
                    .sized(.4F, .4F).fireImmune().clientTrackingRange(8).updateInterval(1).noSave().noSummon().build("aero_bomber_lance"));

    public static final DeferredHolder<EntityType<?>, EntityType<CoinEntity>> COIN_ENTITY = ENTITIES.register("coin_entity",
            () -> EntityType.Builder.of(CoinEntity::new, MobCategory.MISC)
                    .sized(0.5F, 0.1F) // 硬币的大小
                    .clientTrackingRange(4)
                    .updateInterval(1)
                    .build("coin_entity"));

    public static final DeferredHolder<EntityType<?>, EntityType<EntitySilbarn>> SILBARN = ENTITIES.register("silbarn",
            () -> EntityType.Builder.of(EntitySilbarn::new, MobCategory.MISC)
                    .sized(0.4F, 0.4F)
                    .clientTrackingRange(64)
                    .updateInterval(1)
                    .noSave()
                    .build("silbarn"));

    public static final DeferredHolder<EntityType<?>, EntityType<EntityMagHook>> MAG_HOOK = ENTITIES.register("mag_hook_projectile",
            () -> EntityType.Builder.of(EntityMagHook::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F)
                    .clientTrackingRange(64)
                    .updateInterval(1)
                    .build("mag_hook_projectile"));

    public static final DeferredHolder<EntityType<?>, EntityType<PsychoProjectileEntity>> PSYCHO_STONE = ENTITIES.register("psycho_cobblestone",
            () -> EntityType.Builder.<PsychoProjectileEntity>of((type, level) -> new PsychoProjectileEntity(type, level, PsychoProjectileEntity.Kind.STONE), MobCategory.MISC)
                    .sized(1, 1).fireImmune().clientTrackingRange(4).updateInterval(1).noSummon().build("psycho_cobblestone"));
    public static final DeferredHolder<EntityType<?>, EntityType<PsychoProjectileEntity>> PSYCHO_NEEDLE = ENTITIES.register("psycho_needle",
            () -> EntityType.Builder.<PsychoProjectileEntity>of((type, level) -> new PsychoProjectileEntity(type, level, PsychoProjectileEntity.Kind.NEEDLE), MobCategory.MISC)
                    .sized(.5F, .5F).fireImmune().clientTrackingRange(4).updateInterval(1).noSummon().build("psycho_needle"));

    public static final DeferredHolder<EntityType<?>, EntityType<ExtraPaperPlaneEntity>> PAPER_PLANE = ENTITIES.register("paper_plane",
            () -> EntityType.Builder.of(ExtraPaperPlaneEntity::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F)
                    .clientTrackingRange(64)
                    .updateInterval(1)
                    .build("paper_plane"));

    public static final DeferredHolder<EntityType<?>, EntityType<MagManipBlockEntity>> MAG_MANIP_BLOCK = ENTITIES.register("mag_manip_block",
            () -> EntityType.Builder.of(MagManipBlockEntity::new, MobCategory.MISC).sized(1,1).clientTrackingRange(64).updateInterval(1).build("mag_manip_block"));

    public static final DeferredHolder<EntityType<?>, EntityType<PlasmaOrbEntity>> PLASMA_ORB = ENTITIES.register("plasma_orb",
            () -> EntityType.Builder.of(PlasmaOrbEntity::new, MobCategory.MISC).sized(2f,2f)
                    .clientTrackingRange(128).updateInterval(1).noSummon().build("plasma_orb"));
}

