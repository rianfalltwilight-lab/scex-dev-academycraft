package com.mohistmc.academy.skill.ability.vecmanip;

import com.mohistmc.academy.skill.SkillInput;
import com.mohistmc.academy.skill.ability.LoadedRaycast;

import com.mohistmc.academy.config.DynamicSkillRules;

import com.mohistmc.academy.entity.StormWingVisualEntity;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.ServerScoped;
import com.mohistmc.academy.skill.cast.SkillCast;
import com.mohistmc.academy.skill.cast.SkillCasting;
import com.mohistmc.academy.world.AcademyEntities;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

import static com.mohistmc.academy.utils.MathUtils.lerpf;

/** 风暴之翼 —— 获得临时飞行能力，推开周围弱方块和实体 */
public class StormWingEffect implements ChargingSkillEffect<StormWingEffect.Flight> {
    private static final Set<UUID> EXTERNAL_FLIGHT = ServerScoped.track(new HashSet<>());

    static final class Flight {
        /** 飞行权限是这次施法给的，结束时要收回。 */
        private final boolean grantedMayfly;
        private final StormWingVisualEntity visual;
        /** Last WASD axes reported by the client; see StormWingInputPacket. */
        private byte forward, left;

        private Flight(boolean grantedMayfly, StormWingVisualEntity visual) {
            this.grantedMayfly = grantedMayfly;
            this.visual = visual;
        }

        private boolean hasVisual() { return visual != null && !visual.isRemoved(); }
    }

    /** Compatibility lease: another flight provider can retain flight across StormWing cleanup. */
    public static void claimExternalFlight(UUID player){EXTERNAL_FLIGHT.add(player);}
    public static void releaseExternalFlight(UUID player){EXTERNAL_FLIGHT.remove(player);}

    /** Stores movement keys only for a live Storm Wing context, so stray packets hold no state. */
    public static void acceptInput(ServerPlayer player, byte forward, byte left) {
        Flight flight = SkillCasting.state(player, Flight.class);
        if (flight == null) return;
        flight.forward = forward;
        flight.left = left;
    }

    @Override
    public String getId() {
        return "storm_wing";
    }

    @Override public SkillInput input() { return SkillInput.TOGGLE; }
    @Override public String chargeHint(boolean full) { return "hud.academy.charge.flight"; }
    @Override public boolean appliesBaseResourceCost(){return false;}
    @Override public boolean grantsActivationProficiency(){return false;}

    @Override
    public int getMinChargeTicks() {
        return (int) lerpf(70, 30, 0f) + 1;
    }

    @Override
    public int getMaxChargeTicks() {
        return (int) lerpf(70, 30, 0f);
    }

    @Override
    public int getMinChargeTicks(PlayerAbilityData data) {
        return (int) lerpf(70, 30, data.getProficiency(getId())) + 1;
    }

    @Override
    public int getMaxChargeTicks(PlayerAbilityData data) {
        return (int) lerpf(70, 30, data.getProficiency(getId()));
    }

    @Override
    public int getSessionTimeoutTicks(PlayerAbilityData data) {
        return Integer.MAX_VALUE;
    }

    @Override
    public TickResult getSessionTimeoutResult() {
        return TickResult.ABORT_RESOURCE;
    }

    @Override
    public boolean canStartCharging(ServerPlayer player, PlayerAbilityData data) {
        // 1.0.7 consumes nothing during the wind-up phase.
        return DynamicSkillRules.enabled(getId());
    }

    @Override
    public boolean start(SkillCast<Flight> cast) {
        ServerPlayer player = cast.player();
        StormWingVisualEntity visual = new StormWingVisualEntity(
                AcademyEntities.STORM_WING_VISUAL.get(), player.serverLevel())
                .configure(player, (int) lerpf(70, 30, cast.proficiency()));
        cast.state(new Flight(!player.getAbilities().mayfly,
                player.serverLevel().addFreshEntity(visual) ? visual : null));
        // The legacy context grants allowFlying as soon as it is made alive;
        // actual resource consumption starts only after the charge transition.
        player.getAbilities().mayfly = true;
        player.onUpdateAbilities();
        return true;
    }

    @Override
    public TickResult tick(SkillCast<Flight> cast) {
        ServerPlayer player = cast.player();
        PlayerAbilityData data = cast.data();
        int ticks = cast.ticks();
        int chargeTime = (int) lerpf(70, 30, cast.proficiency());

        player.fallDistance = 0;
        performEnvironmentalEffects(player, data, ticks);

        // Legacy transition is stateTick > chargeTime, not meter == chargeTime.
        if (ticks <= chargeTime) {
            // StormWing.scala l_tick ran its no-key branch in both CHARGE and
            // ACTIVE: keys are only bound on activation, so the wind-up always
            // hovers. Wind-up stays free and has no directional flight.
            hover(player);
            player.hurtMarked = true;
            return TickResult.CONTINUE;
        }
        if (!payFlightTick(data)) return TickResult.ABORT_RESOURCE;
        if (ticks == chargeTime + 1) performActivate(player, data, cast.state());
        return performFlightEffects(player, data, cast.state()) || ticks == chargeTime + 1
                ? TickResult.CONTINUE : TickResult.ABORT_RESOURCE;
    }

    /** The original key is a toggle: a second press ends the already-active context, however long it ran. */
    @Override
    public boolean release(SkillCast<Flight> cast) {
        cleanupFlight(cast.player(), cast.state());
        return true;
    }

    @Override
    public void abort(SkillCast<Flight> cast, EndReason reason) {
        cleanupFlight(cast.player(), cast.state());
        if (!cast.data().isDevMode()) cast.data().setCooldown(getId(), getCooldownTicks(cast.proficiency()));
    }

    private void performActivate(ServerPlayer player, PlayerAbilityData data, Flight flight) {
        float exp = data.getProficiency(getId());
        ServerLevel level = player.serverLevel();

        // 1.0.7 granted allowFlying but never switched the vanilla flying
        // flag on.  Movement belongs to StormWing itself; enabling creative
        // flight here adds a second, incompatible movement controller.
        player.getAbilities().mayfly = true;
        player.onUpdateAbilities();
        if (flight.hasVisual()) flight.visual.activate();

        // 熟练度=1 时推开周围实体
        if (exp == 1.0f) {
            for (Entity e : level.getEntities(player,
                    new AABB(player.getX() - 6, player.getY() - 6, player.getZ() - 6,
                            player.getX() + 6, player.getY() + 6, player.getZ() + 6),
                    ent -> ent.isAlive() && ent.position().distanceToSqr(player.position()) <= 36)) {
                Vec3 delta = e.getEyePosition().subtract(player.position());
                // The old source randomized each component before normalizing.
                delta = new Vec3(delta.x * (.9 + level.random.nextDouble() * .3),
                        delta.y * (.9 + level.random.nextDouble() * .3),
                        delta.z * (.9 + level.random.nextDouble() * .3)).normalize()
                        .scale(0.5 + level.random.nextFloat() * 0.5);
                e.setDeltaMovement(delta.x, delta.y, delta.z);
                e.hurtMarked = true;
            }
        }

    }

    private static void cleanupFlight(ServerPlayer player, Flight flight) {
        if (flight.hasVisual()) {
            if (!player.isAlive() || flight.visual.level() != player.level()) flight.visual.discard();
            else flight.visual.terminate();
        }
        if (flight.grantedMayfly && !player.isCreative() && !player.isSpectator()
                && !EXTERNAL_FLIGHT.contains(player.getUUID())) {
            player.getAbilities().mayfly = false;
            if (!player.mayFly()) player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
        player.fallDistance = 0;
    }

    private boolean payFlightTick(PlayerAbilityData data) {
        float exp = data.getProficiency(getId());
        float cp = lerpf(40, 25, exp);
        float overload = lerpf(10, 7, exp);
        return DynamicSkillRules.tryPay(data,getId(),cp,overload);
    }

    private boolean performFlightEffects(ServerPlayer player, PlayerAbilityData data, Flight flight) {
        if(!player.getAbilities().mayfly) return false;
        float exp = data.getProficiency(getId());

        DynamicSkillRules.addExp(player,data, getId(), 0.00005f);
        player.fallDistance = 0;

        // Approach the legacy target velocity by exactly ACCEL=.16 per axis.
        Vec3 forward = player.getLookAngle().normalize();
        // With yaw=0 the old A-key vector is +X.  The reported left axis is the
        // client's leftImpulse, so the lateral basis must be (forward.z, 0, -forward.x).
        Vec3 left = new Vec3(forward.z, 0, -forward.x);
        if (left.lengthSqr() > 1.0e-6) left = left.normalize();
        // ServerPlayer.xxa/zza stay 0 unless the player rides something, so read
        // the keys the client reported for this flight instead.
        Vec3 direction = forward.scale(flight.forward).add(left.scale(flight.left));
        if (direction.lengthSqr() > 1.0e-6) {
            float speed = (exp < .45f ? .7f : 1.2f) * lerpf(2, 3, exp);
            Vec3 target = direction.normalize().scale(speed);
            Vec3 current = player.getDeltaMovement();
            player.setDeltaMovement(approach(current.x, target.x, .16),
                    approach(current.y, target.y, .16), approach(current.z, target.z, .16));
        } else {
            hover(player);
        }
        player.hurtMarked=true;

        return true;
    }

    /** Legacy no-key branch: +.078 Y per tick in the air, or a fixed .1 near the ground. */
    private static void hover(ServerPlayer player) {
        Vec3 current = player.getDeltaMovement();
        Vec3 feet = player.position();
        HitResult ground = LoadedRaycast.clip(player.level(), new ClipContext(feet.add(0, .5, 0),
                feet.add(0, -.3, 0), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player));
        player.setDeltaMovement(current.x,
                ground.getType() == HitResult.Type.MISS ? current.y + .078 : .1,
                current.z);
    }

    private void performEnvironmentalEffects(ServerPlayer player, PlayerAbilityData data, int ticks) {
        float exp = data.getProficiency(getId());
        ServerLevel level = player.serverLevel();
        // The old server context performs this during both CHARGE and ACTIVE.
        if (exp < 0.15f && DynamicSkillRules.destroysBlocks(level, getId())) {
            for (int i = 0; i < 40; i++) {
                int dx = level.random.nextIntBetweenInclusive(-10, 10);
                int dy = level.random.nextIntBetweenInclusive(-10, 10);
                int dz = level.random.nextIntBetweenInclusive(-10, 10);
                BlockPos pos = player.blockPosition().offset(dx, dy, dz);
                if (!LoadedRaycast.isLoaded(level, pos) || !player.mayInteract(level, pos)) continue;
                BlockState state = level.getBlockState(pos);
                float hardness = state.getDestroySpeed(level, pos);
                if (hardness >= 0 && hardness <= 0.3f && !state.isAir()) {
                    BlockEvent.BreakEvent breakEvent = new BlockEvent.BreakEvent(level, pos, state, player);
                    NeoForge.EVENT_BUS.post(breakEvent);
                    if (!breakEvent.isCanceled() && level.getBlockState(pos) == state) {
                        level.destroyBlock(pos, false);
                    }
                }
            }
        }
    }

    private static double approach(double from, double to, double limit) {
        double delta = to - from;
        return from + Math.min(Math.abs(delta), limit) * Math.signum(delta);
    }

    @Override
    public int getCooldownTicks(float proficiency) {
        return (int) lerpf(30, 10, proficiency);
    }
}

