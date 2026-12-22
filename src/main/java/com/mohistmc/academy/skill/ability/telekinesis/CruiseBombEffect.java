package com.mohistmc.academy.skill.ability.telekinesis;

import com.mohistmc.academy.api.mob.MobCastContext;
import com.mohistmc.academy.api.mob.MobCastable;
import com.mohistmc.academy.config.DynamicSkillRules;
import com.mohistmc.academy.skill.AbilityCategory;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.AcademyDamageHelper;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.SkillEffect;
import com.mohistmc.academy.skill.AbilityInterferenceService;
import com.mohistmc.academy.skill.ability.aerohand.AeroBehaviorMath;
import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.LiveSkill;
import com.mohistmc.academy.skill.cast.LiveSkills;
import com.mohistmc.academy.world.AcademyEntities;
import com.mohistmc.academy.world.entity.CruiseBombEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

/**
 * Paid water-bomb controller; each orb has its own real flight and collision lifecycle.  A mob cast
 * runs a bounded, unpaid session keyed by the mob that only locks onto the mob's target.
 */
public final class CruiseBombEffect implements SkillEffect, MobCastable {
    /** A mob session's lifetime; its orbs are discarded when it ends. */
    private static final int MOB_SESSION_TICKS = 100;
    private static final int SUMMON_INTERVAL = 11;

    /** 一位施法者放出的水弹；结束时全部收回。 */
    private abstract static class Session<E extends LivingEntity> implements LiveSkill<E> {
        final ServerLevel level;
        final float proficiency;
        final int maximumOrbs;
        final List<CruiseBombEntity> orbs = new ArrayList<>();
        long nextSummon;

        Session(ServerLevel level, float proficiency) {
            this.level = level;
            this.proficiency = proficiency;
            this.maximumOrbs = AeroBehaviorMath.cruiseBombOrbCount(proficiency);
            this.nextSummon = level.getGameTime();
        }

        final boolean due() {
            orbs.removeIf(Entity::isRemoved);
            return orbs.size() < maximumOrbs && level.getGameTime() >= nextSummon;
        }

        /** 放出一枚水弹；世界不收，或者回调里会话已经结束时返回 false。 */
        final boolean summon(E caster, boolean breaksBlocks) {
            var orb = new CruiseBombEntity(AcademyEntities.CRUISE_BOMB.get(), level);
            orb.prepare(caster, proficiency);
            orb.setMobBreaksBlocks(breaksBlocks);
            orbs.add(orb); // A reservation prevents a nested callback from adding another orb.
            nextSummon = level.getGameTime() + SUMMON_INTERVAL;
            if (!level.addFreshEntity(orb) || !orb.isAlive() || !LiveSkills.contains(caster, this) || !usable(caster)) {
                orbs.remove(orb);
                orb.discard();
                return false;
            }
            orb.arm();
            return true;
        }

        final boolean locked(Entity target) {
            for (CruiseBombEntity orb : orbs) if (orb.target() == target) return true;
            return false;
        }

        final CruiseBombEntity free() {
            for (CruiseBombEntity orb : orbs) if (orb.isAlive() && orb.target() == null) return orb;
            return null;
        }

        abstract boolean usable(E caster);

        @Override
        public void end(E caster, EndReason reason) {
            List<CruiseBombEntity> live = List.copyOf(orbs);
            orbs.clear();
            live.forEach(Entity::discard);
        }
    }

    private static final class PlayerSession extends Session<ServerPlayer> {
        private PlayerSession(ServerPlayer owner, float proficiency) { super(owner.serverLevel(), proficiency); }

        @Override
        boolean usable(ServerPlayer player) {
            PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
            return player.isAlive() && !AbilityInterferenceService.isInterfered(player)
                    && player.level() == level && data.isAbilityActive()
                    && data.getCurrentAbility() == AbilityCategory.TELEKINESIS && data.hasLearnedSkill("cruise_bomb")
                    && DynamicSkillRules.enabled("cruise_bomb");
        }

        @Override
        public boolean tick(ServerPlayer player) {
            PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
            if (!usable(player) || !DynamicSkillRules.tryPay(data, "cruise_bomb", 2 - proficiency, .05F)) return false;
            DynamicSkillRules.addExp(player, data, "cruise_bomb", .00002F);
            if (due()) {
                var before = data.captureDynamicResources();
                if (!DynamicSkillRules.tryPay(data, "cruise_bomb", 50, 0)) return false;
                var paid = data.captureDynamicResources();
                if (!summon(player, false)) {
                    data.rollbackDynamicPayment(before, paid);
                    return false;
                }
                DynamicSkillRules.addExp(player, data, "cruise_bomb", .0001F);
            }
            AABB area = new AABB(player.position(), player.position()).inflate(4);
            for (Entity target : level.getEntities(player, area, e -> targetable(player, e))) {
                if (locked(target)) continue;
                CruiseBombEntity free = free();
                if (free == null) return true;
                if (!DynamicSkillRules.tryPay(data, "cruise_bomb", 50, 0)) return false;
                free.lock(target);
                DynamicSkillRules.addExp(player, data, "cruise_bomb", .0002F);
            }
            return true;
        }

        @Override
        public void end(ServerPlayer player, EndReason reason) {
            super.end(player, reason);
            PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
            if (!reason.lifecycle() && !data.isDevMode()) data.setCooldown("cruise_bomb", 40);
        }

        @Override public boolean endsOn(EndReason reason) { return reason != EndReason.OVERLOAD; }
    }

    /** 怪物的水弹不花钱，时间到就收回，只追它的目标。 */
    private static final class MobSession extends Session<LivingEntity> {
        private final long until;
        private final boolean breaksBlocks;
        private LivingEntity target;

        private MobSession(MobCastContext context) {
            super(context.level(), context.proficiency());
            until = nextSummon + MOB_SESSION_TICKS;
            breaksBlocks = context.mayDestroyBlocks();
            target = context.target();
        }

        @Override boolean usable(LivingEntity mob) { return mob.isAlive() && mob.level() == level; }

        @Override
        public boolean tick(LivingEntity mob) {
            if (!usable(mob) || level.getGameTime() >= until || !DynamicSkillRules.enabled("cruise_bomb")
                    || !target.isAlive() || target.level() != level
                    || due() && !summon(mob, breaksBlocks)) return false;
            CruiseBombEntity free = free();
            if (free != null && !locked(target) && AcademyDamageHelper.allowsTarget(mob, target)
                    && new AABB(mob.position(), mob.position()).inflate(4).intersects(target.getBoundingBox()))
                free.lock(target);
            return true;
        }
    }

    @Override public String getId() { return "cruise_bomb"; }
    @Override public boolean canActivate(ServerPlayer player,PlayerAbilityData data) {
        return LiveSkills.get(player, PlayerSession.class) != null || (player.hasInfiniteMaterials() || findWaterBucket(player)>=0)
                && DynamicSkillRules.canPay(data,getId(),200,20);
    }
    @Override public boolean appliesBaseResourceCost(){return false;}
    @Override public boolean grantsActivationProficiency(){return false;}
    @Override public boolean managesOwnCooldown() { return true; }
    @Override public boolean executeAndReport(ServerPlayer player,PlayerAbilityData data) {
        if(LiveSkills.end(player, PlayerSession.class, EndReason.CANCELLED))return true;
        int water=findWaterBucket(player);
        if(water<0&&!player.hasInfiniteMaterials() || !DynamicSkillRules.tryPay(data,getId(),200,20))return false;
        if(!player.hasInfiniteMaterials())player.getInventory().setItem(water,new ItemStack(Items.BUCKET));
        LiveSkills.start(player,new PlayerSession(player,data.getProficiency(getId())));
        player.serverLevel().playSound(null,player.blockPosition(),SoundEvents.BUCKET_EMPTY,SoundSource.PLAYERS,.8F,1.25F);
        return true;
    }
    @Override public void execute(ServerPlayer player,PlayerAbilityData data){executeAndReport(player,data);}
    private static int findWaterBucket(ServerPlayer player) {
        for(int slot=0;slot<player.getInventory().getContainerSize();slot++)
            if(player.getInventory().getItem(slot).is(Items.WATER_BUCKET))return slot;
        return -1;
    }
    public static boolean owns(LivingEntity caster,CruiseBombEntity orb) {
        Session<?> session=caster instanceof ServerPlayer?LiveSkills.get(caster,PlayerSession.class):LiveSkills.get(caster,MobSession.class);
        return session!=null&&session.level==orb.level()&&session.orbs.contains(orb);
    }
    private static boolean targetable(ServerPlayer player,Entity entity) {
        if(!entity.isAlive()||entity==player||entity instanceof CruiseBombEntity)return false;
        if(entity instanceof OwnableEntity owned&&player.getUUID().equals(owned.getOwnerUUID()))return false;
        if(entity instanceof Projectile projectile) {
            Entity owner=projectile.getOwner();return owner!=player&&(owner==null||!player.isAlliedTo(owner));
        }
        return entity instanceof LivingEntity living&&!player.isAlliedTo(living)&&AcademyDamageHelper.allowsTarget(living);
    }
    @Override public int getCooldownTicks(float proficiency){return 40;}

    /**
     * Mob path: no bucket, no CP, no experience. Spawns the first orb now and the rest every 11 ticks
     * (up to the player's orb count) for {@link #MOB_SESSION_TICKS}; free orbs lock only onto the
     * target once it is within the player's 4-block lock box. A recast while active retargets.
     */
    @Override public boolean mobCast(MobCastContext context) {
        LivingEntity caster=context.caster(), target=context.target();
        if(target==null||!target.isAlive()||target.level()!=context.level()
                ||!AcademyDamageHelper.allowsTarget(caster,target))return false;
        MobSession existing=LiveSkills.get(caster,MobSession.class);
        if(existing!=null) { existing.target=target;return true; }
        MobSession session=new MobSession(context);
        LiveSkills.start(caster,session);
        context.level().playSound(null,caster.blockPosition(),SoundEvents.BUCKET_EMPTY,caster.getSoundSource(),.8F,1.25F);
        if(!session.summon(caster,session.breaksBlocks)){LiveSkills.end(caster,session,EndReason.CANCELLED);return false;}
        return true;
    }
    // A mob session runs MOB_SESSION_TICKS; never let one caster stack overlapping sessions.
    @Override public int mobCooldownTicks(float proficiency){return Math.max(getCooldownTicks(proficiency),MOB_SESSION_TICKS);}
    public static boolean hasMobSession(UUID owner) { return LiveSkills.get(owner,MobSession.class)!=null; }
}
