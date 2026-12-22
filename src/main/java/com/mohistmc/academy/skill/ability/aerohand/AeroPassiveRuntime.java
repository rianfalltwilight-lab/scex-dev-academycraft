package com.mohistmc.academy.skill.ability.aerohand;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.config.DynamicSkillRules;
import com.mohistmc.academy.skill.AbilityCategory;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.AbilityInterferenceService;
import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.LiveSkill;
import com.mohistmc.academy.skill.cast.LiveSkills;
import com.mohistmc.academy.world.effect.EffectHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import com.mohistmc.academy.skill.AcceptedAbilityDamage;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Server-authoritative runtime for Aerohand's passive and sustained skills.
 */
@EventBusSubscriber(modid = AcademyCraft.MODID)
public final class AeroPassiveRuntime {
    private static final String ASCENDING_AIR = "ascending_air";
    private static final String AIRFLOW = "airflow";
    private static final String OFFENSE_ARMOUR = "offense_armour";
    private static final String FLYING = "flying";
    private static final double ARMOUR_RADIUS = 2;
    private static final ResourceLocation ARMOUR_KNOCKBACK_RESISTANCE =
            ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID,
                    "offense_armour_knockback_resistance");
    private static final ResourceLocation FLIGHT_PERMISSION =
            ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "aerohand_flying");

    private AeroPassiveRuntime() {}

    private static PlayerAbilityData data(ServerPlayer player) {
        return player.getData(AcademyAttachments.PLAYER_ABILITY);
    }

    private static boolean passive(ServerPlayer player, PlayerAbilityData data, String skillId) {
        return data.isAbilityActive() && learned(player, data, skillId);
    }

    /** ExtraAcC passives (Ascending Air, Airflow) only checked isSkillLearned, not activation. */
    private static boolean learned(ServerPlayer player, PlayerAbilityData data, String skillId) {
        return player.isAlive() && !AbilityInterferenceService.isInterfered(player)
                && data.getCurrentAbility() == AbilityCategory.AEROHAND
                && data.hasLearnedSkill(skillId) && DynamicSkillRules.enabled(skillId);
    }

    private static void tickAirflow(ServerPlayer player, PlayerAbilityData data) {
        if (player.tickCount % 20 == 0 && player.getAirSupply() < player.getMaxAirSupply()
                && learned(player, data, AIRFLOW) && data.getProficiency(AIRFLOW) >= 0.5F
                && DynamicSkillRules.tryPay(data, AIRFLOW, 50F, 0)) {
            player.setAirSupply(player.getMaxAirSupply());
            DynamicSkillRules.addExp(player, data, AIRFLOW, 0.001F);
        }
    }

    public static boolean isOffenseArmourEngaged(ServerPlayer player) {
        PlayerAbilityData data = data(player);
        return LiveSkills.get(player, OffenseArmour.class) != null && passive(player, data, OFFENSE_ARMOUR);
    }

    public static boolean isFlyingActive(ServerPlayer player) {
        PlayerAbilityData data = data(player);
        return LiveSkills.get(player, Flying.class) != null && passive(player, data, FLYING);
    }

    public static boolean toggleOffenseArmour(ServerPlayer player, PlayerAbilityData data) {
        if (LiveSkills.end(player, OffenseArmour.class, EndReason.CANCELLED)) return true;
        float p = data.getProficiency(OFFENSE_ARMOUR);
        if (!DynamicSkillRules.tryPay(data, OFFENSE_ARMOUR,
                600F - 200F * p, 80F - 30F * p)) return false;
        LiveSkills.end(player, Flying.class, EndReason.CANCELLED);
        LiveSkills.start(player, new OffenseArmour());
        applyArmourKnockbackResistance(player);
        return true;
    }

    public static boolean toggleFlying(ServerPlayer player, PlayerAbilityData data) {
        if (LiveSkills.end(player, Flying.class, EndReason.CANCELLED)) return true;
        float p = data.getProficiency(FLYING);
        if (!DynamicSkillRules.tryPay(data, FLYING, 0, 80F - 30F * p)) return false;
        LiveSkills.end(player, OffenseArmour.class, EndReason.CANCELLED);
        LiveSkills.start(player, new Flying());
        grantFlight(player);
        player.getAbilities().flying = player.mayFly();
        player.onUpdateAbilities();
        return true;
    }

    /** Level-five vacuum explicitly terminates both mutually exclusive sustained contexts. */
    public static void terminateSustained(ServerPlayer player) {
        LiveSkills.end(player, OffenseArmour.class, EndReason.CANCELLED);
        LiveSkills.end(player, Flying.class, EndReason.CANCELLED);
    }

    @SubscribeEvent
    public static void playerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) tickAirflow(player, data(player));
    }

    /**
     * 进攻装甲和飞行都要一直付费，两者互斥。失效（被干扰、遗忘、关掉能力）必须真的结束，
     * 不能只藏起效果，否则恢复之后不用重新施放就又有了。
     */
    private abstract static class Sustained implements LiveSkill<ServerPlayer> {
        private final String skillId;

        private Sustained(String skillId) { this.skillId = skillId; }

        abstract boolean run(ServerPlayer player, PlayerAbilityData data);

        abstract void cleanup(ServerPlayer player);

        @Override
        public final boolean tick(ServerPlayer player) {
            PlayerAbilityData data = data(player);
            return passive(player, data, skillId) && run(player, data);
        }

        // ExtraAcC set the 40-tick cooldown in every MSG_TERMINATED listener, so every
        // termination (toggle, CP run-out, deactivation, interference) starts it.
        @Override
        public final void end(ServerPlayer player, EndReason reason) {
            cleanup(player);
            if (!reason.lifecycle() && !data(player).isDevMode()) data(player).setCooldown(skillId, 40);
        }

        @Override public final boolean endsOn(EndReason reason) { return true; }
    }

    private static final class OffenseArmour extends Sustained {
        private OffenseArmour() { super(OFFENSE_ARMOUR); }

        @Override
        boolean run(ServerPlayer player, PlayerAbilityData data) {
            applyArmourKnockbackResistance(player);
            if (!DynamicSkillRules.tryPay(data, OFFENSE_ARMOUR, 1F, 0.5F)
                    || !tickOffenseArmour(player, data)) return false;
            DynamicSkillRules.addExp(player, data, OFFENSE_ARMOUR, 0.0001F);
            return true;
        }

        @Override void cleanup(ServerPlayer player) { removeArmourKnockbackResistance(player); }
    }

    private static final class Flying extends Sustained {
        private Flying() { super(FLYING); }

        @Override
        boolean run(ServerPlayer player, PlayerAbilityData data) {
            if (!DynamicSkillRules.tryPay(data, FLYING, 16F - 8F * data.getProficiency(FLYING), 0.5F)) return false;
            grantFlight(player);
            DynamicSkillRules.addExp(player, data, FLYING, 0.0001F);
            if (player.getAbilities().flying) player.resetFallDistance();
            float p = data.getProficiency(FLYING);
            if (p >= 0.5F) player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,
                    39, p >= 0.999F ? 1 : 0, false, false, false));
            return true;
        }

        @Override void cleanup(ServerPlayer player) { revokeGrantedFlight(player); }
    }

    private static boolean hostileProjectile(ServerPlayer player, Projectile projectile) {
        Entity owner = projectile.getOwner();
        return owner != player && (owner == null || !player.isAlliedTo(owner));
    }

    /** 返回 false 表示付不起，装甲要结束。 */
    private static boolean tickOffenseArmour(ServerPlayer player, PlayerAbilityData data) {
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                39, data.getProficiency(OFFENSE_ARMOUR) >= 0.5F ? 3 : 4,
                false, false, false));
        player.setAirSupply(player.getMaxAirSupply());
        for (Entity entity : player.serverLevel().getEntities(player,
                new net.minecraft.world.phys.AABB(player.position().add(0, player.getBbHeight() / 2, 0),
                        player.position().add(0, player.getBbHeight() / 2, 0)).inflate(ARMOUR_RADIUS), Entity::isAlive)) {
            if (entity instanceof Projectile projectile) {
                if (AeroProjectileRules.clearsLikeLegacy(projectile) && hostileProjectile(player, projectile)) {
                    if (!DynamicSkillRules.tryPay(data, OFFENSE_ARMOUR, 10F, 0)) return false;
                    projectile.discard();
                    DynamicSkillRules.addExp(player, data, OFFENSE_ARMOUR, 0.001F);
                }
                continue;
            }
            // ExtraAcC only damaged and pushed living targets; items, orbs and vehicles stay put.
            if (!(entity instanceof LivingEntity living) || player.isAlliedTo(living)) continue;
            if (!DynamicSkillRules.tryPay(data, OFFENSE_ARMOUR,
                    100F * living.getBbHeight(), 0)) return false;
            com.mohistmc.academy.skill.AcademyDamageHelper.hurt(player, living,
                    com.mohistmc.academy.skill.SkillDamageSource.attack(player), DynamicSkillRules.damage(
                            OFFENSE_ARMOUR, 8F + 4F * data.getProficiency(OFFENSE_ARMOUR)));
            DynamicSkillRules.addExp(player, data, OFFENSE_ARMOUR, 0.002F);
            Vec3 away = entity.position().subtract(player.position());
            if (away.lengthSqr() < 1.0e-6) away = new Vec3(0, 0.1, 0);
            away = away.normalize().scale(2.0);
            entity.push(away.x, away.y, away.z);
            entity.hurtMarked = true;
        }
        if (player.tickCount % 5 == 0) {
            EffectHelper.windBurst(player.serverLevel(), player.getX(),
                    player.getY() + player.getBbHeight() * 0.5, player.getZ(), 8, 0.4);
        }
        return true;
    }

    /** Invoked only after the complete public damage-veto, shield and iframe stages. */
    public static void incomingDamage(AcceptedAbilityDamage event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getAmount() <= 0) return;
        PlayerAbilityData data = data(player);
        float original = event.getAmount();
        if (event.getSource().is(net.minecraft.world.damagesource.DamageTypes.FALL)
                && learned(player, data, ASCENDING_AIR)) {
            float p = data.getProficiency(ASCENDING_AIR);
            float capped = AeroBehaviorMath.ascendingAirDamageCap(p);
            float saved = original - capped;
            if (saved > 0 && DynamicSkillRules.tryPay(data, ASCENDING_AIR,
                    (40F - 20F * p) * saved, 0)) {
                event.setAmount(capped);
                DynamicSkillRules.addExp(player, data, ASCENDING_AIR, saved * 0.001F);
            }
            return;
        }
        if ((event.getSource().is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)
                || event.getSource().is(DamageTypeTags.IS_DROWNING))
                && learned(player, data, AIRFLOW)) {
            // The released add-on accidentally keyed this curve to Ascending Air; preserve the played result.
            float p = data.getProficiency(ASCENDING_AIR);
            if (DynamicSkillRules.tryPay(data, AIRFLOW, (40F - 20F * p) * original, 0)) {
                event.setAmount(original * (1F - (0.75F + 0.20F * p)));
                DynamicSkillRules.addExp(player, data, AIRFLOW, original * 0.001F);
            }
            return;
        }
        if (!isOffenseArmourEngaged(player)
                || event.getSource().is(DamageTypeTags.BYPASSES_ARMOR)) return;
        float proficiency = data.getProficiency(OFFENSE_ARMOUR);
        if (!DynamicSkillRules.tryPay(data, OFFENSE_ARMOUR,
                original * 20F, original * 0.5F)) {
            LiveSkills.end(player, OffenseArmour.class, EndReason.RESOURCE);
            return;
        }
        event.setAmount(original * AeroBehaviorMath.offenseArmourDamageMultiplier(proficiency));
        DynamicSkillRules.addExp(player, data, OFFENSE_ARMOUR, original * 0.0005F);
    }

    private static void grantFlight(ServerPlayer player) {
        var attribute = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (attribute == null || attribute.hasModifier(FLIGHT_PERMISSION)) return;
        // BooleanAttribute's additive grants compose with other mods and game modes.
        attribute.addTransientModifier(new AttributeModifier(FLIGHT_PERMISSION,
                1, AttributeModifier.Operation.ADD_VALUE));
    }

    private static void revokeGrantedFlight(ServerPlayer player) {
        var attribute = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (attribute == null || !attribute.removeModifier(FLIGHT_PERMISSION)) return;
        if (player.getAbilities().flying && !player.mayFly()) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
    }

    private static void applyArmourKnockbackResistance(ServerPlayer player) {
        var attribute = player.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (attribute == null || attribute.hasModifier(ARMOUR_KNOCKBACK_RESISTANCE)) return;
        attribute.addTransientModifier(new AttributeModifier(ARMOUR_KNOCKBACK_RESISTANCE,
                0.9, AttributeModifier.Operation.ADD_VALUE));
    }

    private static void removeArmourKnockbackResistance(ServerPlayer player) {
        var attribute = player.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (attribute != null) attribute.removeModifier(ARMOUR_KNOCKBACK_RESISTANCE);
    }
}
