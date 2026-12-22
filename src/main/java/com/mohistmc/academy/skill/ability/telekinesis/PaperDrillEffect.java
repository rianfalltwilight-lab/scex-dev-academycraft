package com.mohistmc.academy.skill.ability.telekinesis;

import com.mohistmc.academy.skill.SkillInput;
import com.mohistmc.academy.config.DynamicSkillRules;
import com.mohistmc.academy.skill.AcademyDamageHelper;
import com.mohistmc.academy.skill.AbilityCategory;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.SkillCast;
import com.mohistmc.academy.skill.cast.SkillCasting;
import com.mohistmc.academy.world.effect.EffectHelper;
import java.util.Comparator;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Paper drill: consumes one stack once, then drills along the server-authoritative look.
 *
 * <p>ExtraAcC bound it with {@code KeyDelegates.contextActivate}: the first press starts the
 * context, releasing the key does nothing, and a second press (or running out of CP) ends it.
 * Within the charging framework that is the StormWing toggle shape: the client routes the
 * second press as the release, {@link #canRelease} only accepts a paid running drill, and the
 * cast has no hard lifetime.
 */
public final class PaperDrillEffect implements ChargingSkillEffect<PaperDrillEffect.State> {
    private static final int COOLDOWN_TICKS = 100;

    private static float startCp(float proficiency) {
        return 20F * (200F - 100F * Math.clamp(proficiency, 0, 1));
    }
    private static float startOverload(float proficiency) {
        return 20F * (6F - 2F * Math.clamp(proficiency, 0, 1));
    }
    /**
     * The key-down packet creates this unpaid intent.  Payment is deliberately delayed until
     * the first acknowledged charging tick; otherwise a lost start acknowledgement can consume
     * a full stack of paper even though the client never entered the charging state.
     */
    static final class State {
        private final float proficiency;
        private boolean paid;

        private State(float proficiency) {
            this.proficiency = proficiency;
        }
    }

    @Override public String getId() { return "paper_drill"; }
    /** ExtraAcC 的纸钻用 contextActivate：按一下开始，再按一下停。 */
    @Override public SkillInput input() { return SkillInput.TOGGLE; }
    @Override public boolean appliesBaseResourceCost() { return false; }

    @Override
    public boolean canStartCharging(ServerPlayer player, PlayerAbilityData data) {
        float proficiency = data.getProficiency(getId());
        return DynamicSkillRules.enabled(getId())
                && data.getCurrentAbility() == AbilityCategory.TELEKINESIS
                && data.hasLearnedSkill("perfect_paper")
                && DynamicSkillRules.canPay(data, getId(), startCp(proficiency), startOverload(proficiency))
                && (player.getAbilities().instabuild
                || countPaper(player) >= TelekinesisRules.PAPER_DRILL_REQUIRED_PAPER);
    }

    @Override
    public boolean start(SkillCast<State> cast) {
        cast.state(new State(cast.proficiency()));
        return true;
    }

    /** Whether a paid drill is currently running for this player. */
    public static boolean isDrilling(ServerPlayer player) {
        State state = SkillCasting.state(player, State.class);
        return state != null && state.paid;
    }

    /**
     * EntityPaperDrill queried every living entity in the axis-aligned box spanned by the eye
     * and eye + 5 * look. It did not ray-trace, so blocks never shielded a target.
     */
    static List<LivingEntity> targets(ServerPlayer player, Vec3 from, Vec3 to) {
        return player.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(from, to),
                        entity -> entity != player && entity.isAlive() && entity.isPickable()
                                && !player.isAlliedTo(entity) && AcademyDamageHelper.allowsTarget(entity))
                .stream().sorted(Comparator.comparingInt(LivingEntity::getId)).toList();
    }

    @Override
    public TickResult tick(SkillCast<State> cast) {
        ServerPlayer player = cast.player();
        PlayerAbilityData data = cast.data();
        int ticks = cast.ticks();
        State state = cast.state();
        if (!state.paid) {
            var beforePayment = data.captureDynamicResources();
            if (!canStartCharging(player, data)
                    || !DynamicSkillRules.tryPay(data, getId(), startCp(state.proficiency),
                    startOverload(state.proficiency))) return TickResult.ABORT_RESOURCE;
            if (!consumePaper(player, TelekinesisRules.PAPER_DRILL_REQUIRED_PAPER)) {
                // Undo exactly this payment, including any overload lockout it latched
                // (and nothing at all in creative, where nothing was paid).
                data.rollbackDynamicPayment(beforePayment, data.captureDynamicResources());
                data.consumeOverloadTrigger();
                return TickResult.ABORT_RESOURCE;
            }
            state.paid = true;
            DynamicSkillRules.addExp(player, data, getId(), 0.002F);
            player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 1.0f, 0.65f);
        }
        if (!DynamicSkillRules.tryPay(data, getId(), 1F, 0)) return TickResult.ABORT_RESOURCE;
        DynamicSkillRules.addExp(player, data, getId(), 0.0001F);
        float proficiency = state.proficiency;
        Vec3 from = player.getEyePosition();
        Vec3 to = from.add(player.getLookAngle().normalize()
                .scale(TelekinesisRules.paperDrillRange(proficiency)));
        ServerLevel level = player.serverLevel();

        if ((ticks & 1) == 0) renderDrill(level, from, to);
        if (ticks % TelekinesisRules.PAPER_DRILL_PULSE_INTERVAL == 0) {
            float damage = DynamicSkillRules.damage(getId(),
                    TelekinesisRules.paperDrillDamage(proficiency));
            for (LivingEntity target : targets(player, from, to)) {
                float cost = 100F * target.getBbHeight();
                if (!DynamicSkillRules.canPay(data, getId(), cost, 0)) return TickResult.ABORT_RESOURCE;
                // Pulses run every tick but invulnerability frames eat most of them; only a hit that
                // lands is paid for and trains the skill (1.12.2 charged every pulse).
                if (!AcademyDamageHelper.hurt(player, target, com.mohistmc.academy.skill.SkillDamageSource.attack(player), damage))
                    continue;
                if (!DynamicSkillRules.tryPay(data, getId(), cost, 0)) return TickResult.ABORT_RESOURCE;
                DynamicSkillRules.addExp(player, data, getId(), 0.002F);
            }
        }
        return TickResult.CONTINUE;
    }

    /** Only the second press of the toggle reaches here; the drill has no maximum duration. */
    @Override public boolean canRelease(SkillCast<State> cast) { return cast.state().paid; }

    @Override public boolean release(SkillCast<State> cast) {
        givePaper(cast.player());
        // The release path applies getCooldownTicks (100) itself.
        return true;
    }

    /** ExtraAcC's s_terminate set the 100-tick cooldown on every end, including CP run-out. */
    @Override public void abort(SkillCast<State> cast, EndReason reason) {
        if (!cast.state().paid) return;
        givePaper(cast.player());
        if (!cast.data().isDevMode()) cast.data().setCooldown(getId(), COOLDOWN_TICKS);
    }

    @Override
    public int getSessionTimeoutTicks(PlayerAbilityData data) {
        return Integer.MAX_VALUE;
    }

    @Override public int getMinChargeTicks() { return 1; }
    @Override public int getMaxChargeTicks() { return 72_000; }
    @Override public int getCooldownTicks(float proficiency) {
        return COOLDOWN_TICKS;
    }
    @Override public int getCooldownTicks(float proficiency, int chargedTicks) {
        return COOLDOWN_TICKS;
    }

    static int countPaper(ServerPlayer player) {
        int total = 0;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(Items.PAPER)) total += stack.getCount();
        }
        return total;
    }

    static boolean consumePaper(ServerPlayer player, int amount) {
        if (player.getAbilities().instabuild) return true;
        if (amount <= 0 || countPaper(player) < amount) return false;
        int remaining = amount;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize() && remaining > 0; i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.is(Items.PAPER)) continue;
            int taken = Math.min(remaining, stack.getCount());
            stack.shrink(taken);
            remaining -= taken;
        }
        inventory.setChanged();
        return remaining == 0;
    }

    private static void givePaper(ServerPlayer player) {
        com.mohistmc.academy.world.item.ExtraPaperReturns.give(player,TelekinesisRules.PAPER_DRILL_REQUIRED_PAPER);
    }

    private static void renderDrill(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < 0.1) return;
        Vec3 step = delta.normalize().scale(1.25);
        for (double distance = 0.5; distance < length; distance += 1.25) {
            Vec3 at = from.add(step.scale(distance / 1.25));
            EffectHelper.glowBurst(level, at.x, at.y, at.z, 1, 0.45,
                    0xCCF2F2FF, 6, 0.18);
        }
        EffectHelper.psychoBurst(level, to.x, to.y, to.z, 3, 0.28);
    }
}
