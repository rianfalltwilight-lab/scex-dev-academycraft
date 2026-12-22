package com.mohistmc.academy.skill;

import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.SkillCast;
import net.minecraft.server.level.ServerPlayer;

/**
 * 按住或开关着施放的技能。这里只写技能自己的几步，流程由 {@link SkillCast} 推动：
 * {@code canStartCharging} → {@code start} → 每 tick {@code tick} → {@code release} 或 {@code abort}。
 * 一次施法要记的东西放在 {@link SkillCast#state}，技能类本身不存任何玩家的状态。
 *
 * @param <S> 一次施法的状态类型；不需要就用 {@link Void}
 */
public interface ChargingSkillEffect<S> extends SkillEffect {

    enum TickResult { CONTINUE, RELEASE, ABORT_RESOURCE }

    @Override default SkillInput input() { return SkillInput.HOLD; }

    /** 蓄力条下面那行提示的语言键；{@code full} 表示已经蓄满。 */
    default String chargeHint(boolean full) {
        return full ? "hud.academy.charge.ready" : "hud.academy.charge.hold";
    }

    /** 施法期间播放的声音；没有就是 null。 */
    default ChargeSound chargeSound() { return null; }

    /** 施法期间能用滚轮调的数值；没有就是 null。 */
    default ScrollRange scrollRange(PlayerAbilityData data) { return null; }

    /** 开始之前的检查，不改任何东西。 */
    default boolean canStartCharging(ServerPlayer player, PlayerAbilityData data) { return true; }

    /** 开始施法：付开始的消耗、准备状态。返回 false 表示没能开始，这时不能留下任何东西。 */
    default boolean start(SkillCast<S> cast) { return true; }

    /** 客户端确认之后每 tick 一次。正常放出和资源不够要分清楚。 */
    default TickResult tick(SkillCast<S> cast) { return TickResult.CONTINUE; }

    /** 蓄够最短时间之后，现在能不能放。 */
    default boolean canRelease(SkillCast<S> cast) { return true; }

    /** 放出技能；返回 false 表示没放出来，接着会调用 {@link #abort}。 */
    boolean release(SkillCast<S> cast);

    /** 没放出来就结束了：收拾开始时留下的东西。 */
    default void abort(SkillCast<S> cast, EndReason reason) {}

    /** 按住类技能不走单次触发。 */
    @Override default void execute(ServerPlayer player, PlayerAbilityData data) {}

    /** Most held skills fire on key-up; a few legacy contexts (ThunderClap) cancel instead. */
    default boolean releasesOnKeyUp() { return true; }

    int getMinChargeTicks();

    default int getMinChargeTicks(PlayerAbilityData data) {
        return getMinChargeTicks();
    }

    int getMaxChargeTicks();

    default int getMaxChargeTicks(PlayerAbilityData data) {
        return getMaxChargeTicks();
    }

    /** Runtime-duration-aware cooldown; fixed-duration skills keep the legacy hook. */
    default int getCooldownTicks(float proficiency, int chargedTicks) {
        return getCooldownTicks(proficiency);
    }

    /** Some legacy contexts apply cooldown only after a context-specific success (for example, a melee hit). */
    default boolean shouldApplyCooldownAfterRelease(SkillCast<S> cast) {
        return true;
    }

    /**
     * Hard server-side lifetime of the held context. In final 1.12.2 the charge meter
     * often reached its cap long before key-up; that cap must not itself fire
     * the skill. Implementations with an over-hold penalty can use a longer
     * timeout while keeping {@link #getMaxChargeTicks(PlayerAbilityData)} as
     * the client meter's effective charge cap.
     */
    default int getSessionTimeoutTicks(PlayerAbilityData data) {
        return getMaxChargeTicks(data);
    }

    /** Result used when the hard lifetime is reached while normal ticking still continues. */
    default TickResult getSessionTimeoutResult() {
        return TickResult.RELEASE;
    }
}
