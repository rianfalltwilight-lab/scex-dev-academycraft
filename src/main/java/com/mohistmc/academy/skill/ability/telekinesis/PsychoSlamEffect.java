package com.mohistmc.academy.skill.ability.telekinesis;

import com.mohistmc.academy.api.mob.MobCastContext;
import com.mohistmc.academy.api.mob.MobCastable;
import com.mohistmc.academy.config.DynamicSkillRules;
import com.mohistmc.academy.skill.ability.SkillRaycast;
import com.mohistmc.academy.skill.AcademyDamageHelper;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.ability.DynamicOneShotSkillEffect;
import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.LiveSkill;
import com.mohistmc.academy.skill.cast.LiveSkills;
import com.mohistmc.academy.world.effect.EffectHelper;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Legacy two-stage psycho slam: lift one sighted target for 30 ticks, then drive it down. */
public final class PsychoSlamEffect implements DynamicOneShotSkillEffect, MobCastable {
    /** 挂在被抓起的目标身上；施法者死亡或离开就松手。 */
    private record Slam(UUID owner, Vec3 horizontal, float proficiency, long started) implements LiveSkill<LivingEntity> {
        @Override
        public boolean tick(LivingEntity target) {
            if (!target.isAlive() || !(target.level() instanceof ServerLevel level)
                    || !(level.getEntity(owner) instanceof LivingEntity caster) || !caster.isAlive()) return false;
            long age = level.getGameTime() - started;
            if (age <= 0) return true;
            if (age < 30) {
                if (age == 1) {
                    AcademyDamageHelper.hurt(caster, target, com.mohistmc.academy.skill.SkillDamageSource.attack(caster),
                            DynamicSkillRules.damage("psycho_slam", 15 + 5 * proficiency));
                    if (!LiveSkills.contains(target, this) || !caster.isAlive() || !target.isAlive()
                            || caster.level() != level || target.level() != level) return true;
                }
                Vec3 push = new Vec3(horizontal.x, Math.sqrt(3), horizontal.z).normalize().scale(0.2);
                target.push(push.x, push.y, push.z);
                target.hurtMarked = true;
                return true;
            }
            // Remove this stage before damage callbacks can create another slam for the target.
            LiveSkills.remove(target, this);
            target.setDeltaMovement(0, -2, 0);
            target.hurtMarked = true;
            AcademyDamageHelper.hurt(caster, target, com.mohistmc.academy.skill.SkillDamageSource.attack(caster),
                    DynamicSkillRules.damage("psycho_slam", 2 * (15 + 5 * proficiency)));
            EffectHelper.psychoBurst(level, target.getX(), target.getY(), target.getZ(), 24, 0.6);
            return true;
        }

        /** 目标自己过载或被干扰，都救不了自己。 */
        @Override public boolean endsOn(EndReason reason) { return reason.lifecycle(); }
    }

    @Override public String getId() { return "psycho_slam"; }
    @Override public float rawCp(float p) { return 3000 - 1000 * Math.clamp(p, 0, 1); }
    @Override public float rawOverload(float p) { return 180 - 60 * Math.clamp(p, 0, 1); }

    @Override
    public boolean canActivate(ServerPlayer player, PlayerAbilityData data) {
        return findTarget(player, data.getProficiency(getId())) != null
                && DynamicOneShotSkillEffect.super.canActivate(player, data);
    }

    @Override
    public boolean executeAndReport(ServerPlayer player, PlayerAbilityData data) {
        float p = data.getProficiency(getId());
        LivingEntity target = findTarget(player, p);
        if (target == null || !DynamicSkillRules.tryPay(data, getId(), rawCp(p), rawOverload(p))) return false;
        launch(player, data, target, p);
        return true;
    }

    @Override
    public void execute(ServerPlayer player, PlayerAbilityData data) {
        LivingEntity target = findTarget(player, data.getProficiency(getId()));
        if (target != null) launch(player, data, target, data.getProficiency(getId()));
    }

    private static void launch(ServerPlayer player, PlayerAbilityData data, LivingEntity target, float p) {
        start(player, player.serverLevel(), target, p, player.getLookAngle());
        if (!data.isDevMode()) DynamicSkillRules.addExp(player, data, "psycho_slam", 0.001F);
    }

    /** Lifts the target for the tick to drive down; shared by players and mobs (sound source PLAYERS for players). */
    private static void start(LivingEntity caster, ServerLevel level, LivingEntity target, float p, Vec3 look) {
        Vec3 horizontal = new Vec3(look.x, 0, look.z);
        if (horizontal.lengthSqr() < 1.0e-6) horizontal = new Vec3(0, 0, 1);
        LiveSkills.start(target, new Slam(caster.getUUID(), horizontal.normalize(), p, level.getGameTime()));
        EffectHelper.psychoBurst(level, target.getX(), target.getY() + 0.8,
                target.getZ(), 18, 0.45);
        level.playSound(null, target.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL,
                caster.getSoundSource(), 0.75F, 1.35F);
    }

    /**
     * Mob path: slams {@code context.target()} if it lies within the player's reach (4 + 4p along the
     * aim), in clear sight, and is a target the mob may hurt. No target, no cast. No payment or experience.
     */
    @Override
    public boolean mobCast(MobCastContext context) {
        LivingEntity caster = context.caster();
        LivingEntity target = context.target();
        if (target == null || !target.isAlive() || target.level() != context.level()
                || !AcademyDamageHelper.allowsTarget(caster, target)) return false;
        float p = context.proficiency();
        Vec3 eye = context.eye();
        Vec3 reach = eye.add(context.look().normalize().scale(4 + 4 * Math.clamp(p, 0, 1)));
        if (!target.getBoundingBox().contains(eye) && target.getBoundingBox().clip(eye, reach).isEmpty()) return false;
        if (!SkillRaycast.hasClearPath(caster, target)) return false;
        start(caster, context.level(), target, p, context.look());
        return true;
    }

    @Override public int mobCooldownTicks(float p) { return getCooldownTicks(p); }

    private static LivingEntity findTarget(ServerPlayer player, float p) {
        Vec3 from = player.getEyePosition();
        Vec3 intended = from.add(player.getLookAngle().normalize().scale(4 + 4 * Math.clamp(p, 0, 1)));
        return SkillRaycast.trace(player, from, intended).firstEntity();
    }

    @Override public int getCooldownTicks(float p) { return (int) (200 - 100 * Math.clamp(p, 0, 1)); }
}
