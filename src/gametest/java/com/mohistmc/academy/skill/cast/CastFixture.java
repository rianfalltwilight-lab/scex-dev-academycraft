package com.mohistmc.academy.skill.cast;

import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.ChargingSkillEffect.TickResult;
import com.mohistmc.academy.skill.SkillRegistry;
import com.mohistmc.academy.skill.passive.VecDefense;
import net.minecraft.server.level.ServerPlayer;

/**
 * 测试里直接推动一次施法：不走网络包、键位和握手，tick 数由测试指定。
 * 没有先 {@link #start} 就 {@link #release} 的，用一次空白的施法，相当于刚好按到那个 tick 数。
 */
public final class CastFixture {
    private CastFixture() {}

    public static <S> boolean start(ChargingSkillEffect<S> effect, ServerPlayer player) { return start(effect, player, 0); }

    public static <S> boolean start(ChargingSkillEffect<S> effect, ServerPlayer player, int slot) {
        SkillCast<S> cast = blank(effect, player, slot);
        LiveSkills.start(player, cast);
        if (cast.start()) return true;
        LiveSkills.remove(player, cast);
        return false;
    }

    /** 返回技能还要不要继续；结束与否由测试决定。 */
    public static boolean tick(ServerPlayer player, int ticks) {
        SkillCast<?> cast = SkillCasting.current(player.getUUID());
        if (cast == null) return false;
        cast.ticks(ticks);
        return cast.step() == TickResult.CONTINUE;
    }

    /** 往前走一 tick，技能付不起时照正常流程结束。 */
    public static void step(ServerPlayer player) {
        SkillCast<?> cast = SkillCasting.current(player.getUUID());
        if (cast != null && !tick(player, cast.ticks() + 1)) LiveSkills.end(player, cast, EndReason.RESOURCE);
    }

    public static <S> boolean canRelease(ChargingSkillEffect<S> effect, ServerPlayer player, int ticks) {
        SkillCast<S> cast = current(effect, player);
        cast.ticks(ticks);
        return ticks >= effect.getMinChargeTicks(cast.data()) && effect.canRelease(cast);
    }

    public static <S> boolean release(ChargingSkillEffect<S> effect, ServerPlayer player, int ticks) {
        return release(effect, player, ticks, Float.NaN);
    }

    public static <S> boolean release(ChargingSkillEffect<S> effect, ServerPlayer player, int ticks, float value) {
        SkillCast<S> cast = current(effect, player);
        cast.releaseValue(value);
        if (!canRelease(effect, player, ticks)) return false;
        LiveSkills.remove(player, cast);
        cast.ticks(ticks);
        return effect.release(cast);
    }

    public static void abort(ServerPlayer player) {
        SkillCast<?> cast = SkillCasting.current(player.getUUID());
        if (cast != null) LiveSkills.end(player, cast, EndReason.CANCELLED);
    }

    /** 直接进入矢量偏移或反射，不付启动消耗。 */
    public static void defend(ServerPlayer player, VecDefense.Mode mode) {
        String id = mode == VecDefense.Mode.DEVIATION ? "vec_deviation" : "vec_reflection";
        @SuppressWarnings("unchecked")
        var effect = (ChargingSkillEffect<VecDefense>) SkillRegistry.getSkill(id).getEffect();
        SkillCast<VecDefense> cast = blank(effect, player, 0);
        cast.state(new VecDefense(mode));
        LiveSkills.start(player, cast);
    }

    @SuppressWarnings("unchecked")
    private static <S> SkillCast<S> current(ChargingSkillEffect<S> effect, ServerPlayer player) {
        SkillCast<?> cast = SkillCasting.current(player.getUUID());
        return cast != null && cast.skillId().equals(effect.getId())
                ? (SkillCast<S>) cast : blank(effect, player, 0);
    }

    private static <S> SkillCast<S> blank(ChargingSkillEffect<S> effect, ServerPlayer player, int slot) {
        return SkillCast.of(player, SkillRegistry.getSkill(effect.getId()), effect, slot, 1);
    }
}
