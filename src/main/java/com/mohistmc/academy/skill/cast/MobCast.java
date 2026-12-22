package com.mohistmc.academy.skill.cast;

import com.mohistmc.academy.api.mob.MobCastContext;
import com.mohistmc.academy.api.mob.MobCastable;
import java.util.function.Consumer;
import net.minecraft.world.entity.LivingEntity;

/**
 * 怪物的一次蓄力施法。和玩家不同，没有客户端握手和提示：只数 tick、每 tick 重新瞄准目标，
 * 到时间就放，中途死亡、离开世界或技能自己放弃就取消。
 */
public final class MobCast implements LiveSkill<LivingEntity> {
    /** 正在收尾的那一次。这时它已经移出 {@link LiveSkills}，但技能还要取回自己存的东西。 */
    private static MobCast ending;

    private final MobCastContext start;
    private final MobCastable castable;
    private final int charge;
    private final Consumer<MobCastContext> onCast;
    private int ticks;
    private boolean released;
    private Object state;

    private MobCast(MobCastContext start, MobCastable castable, int charge, Consumer<MobCastContext> onCast) {
        this.start = start;
        this.castable = castable;
        this.charge = charge;
        this.onCast = onCast;
    }

    /** {@code onCast} 在真正放出来之后调用一次。 */
    public static void begin(MobCastContext context, MobCastable castable, int charge, Consumer<MobCastContext> onCast) {
        LiveSkills.start(context.caster(), new MobCast(context, castable, charge, onCast));
    }

    public static boolean isCharging(LivingEntity caster) {
        MobCast cast = LiveSkills.get(caster, MobCast.class);
        return cast != null && !cast.released;
    }

    /** 不放出技能就结束蓄力。 */
    public static boolean abort(LivingEntity caster) {
        return isCharging(caster) && LiveSkills.end(caster, LiveSkills.get(caster, MobCast.class), EndReason.CANCELLED);
    }

    /** 技能为这次蓄力存的东西；没有就是 null。 */
    public static <S> S state(LivingEntity caster, Class<S> type) {
        MobCast cast = ending != null && ending.start.caster() == caster ? ending : LiveSkills.get(caster, MobCast.class);
        return cast != null && type.isInstance(cast.state) ? type.cast(cast.state) : null;
    }

    public static void state(LivingEntity caster, Object state) {
        MobCast cast = LiveSkills.get(caster, MobCast.class);
        if (cast != null) cast.state = state;
    }

    @Override
    public boolean tick(LivingEntity caster) {
        if (!caster.isAlive() || caster.level() != start.level()) return false;
        MobCastContext now = start.at(++ticks);
        if (!castable.mobChargeTick(now, ticks)) return false;
        if (ticks < charge || !LiveSkills.contains(caster, this)) return true;
        released = true;
        if (castable.mobCast(now)) onCast.accept(now);
        return false;
    }

    @Override
    public void end(LivingEntity caster, EndReason reason) {
        if (released) return;
        MobCast outer = ending;
        ending = this;
        try {
            castable.mobChargeAborted(start.at(ticks));
        } finally {
            ending = outer;
        }
    }
}
