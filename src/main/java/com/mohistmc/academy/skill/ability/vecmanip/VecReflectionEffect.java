package com.mohistmc.academy.skill.ability.vecmanip;

import com.mohistmc.academy.config.DynamicSkillRules;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.SkillInput;
import com.mohistmc.academy.skill.cast.SkillCast;
import com.mohistmc.academy.skill.passive.PassiveSkillEventHandler;
import com.mohistmc.academy.skill.passive.VecDefense;
import net.minecraft.server.level.ServerPlayer;

/** Held-key reflection context; all authority is server-side. */
public final class VecReflectionEffect implements ChargingSkillEffect<VecDefense> {
    @Override public String getId() { return "vec_reflection"; }
    @Override public SkillInput input() { return SkillInput.TOGGLE; }
    @Override public boolean appliesBaseResourceCost() { return false; }
    @Override public boolean grantsActivationProficiency() { return false; }
    @Override public int getMinChargeTicks() { return 0; }
    @Override public int getMaxChargeTicks() { return 1; }
    @Override public int getSessionTimeoutTicks(PlayerAbilityData data) { return Integer.MAX_VALUE; }
    @Override public TickResult getSessionTimeoutResult() { return TickResult.ABORT_RESOURCE; }
    private float startOverload(PlayerAbilityData data) { return 350 - 100 * data.getProficiency(getId()); }
    @Override public boolean canStartCharging(ServerPlayer player, PlayerAbilityData data) {
        return DynamicSkillRules.canPay(data, getId(), 0, startOverload(data));
    }
    @Override public boolean start(SkillCast<VecDefense> cast) {
        if (!DynamicSkillRules.tryPay(cast.data(), getId(), 0, startOverload(cast.data()))) return false;
        cast.holdOverload();
        cast.state(new VecDefense(VecDefense.Mode.REFLECTION));
        return true;
    }
    @Override public TickResult tick(SkillCast<VecDefense> cast) {
        return PassiveSkillEventHandler.reflection(cast) ? TickResult.CONTINUE : TickResult.ABORT_RESOURCE;
    }
    @Override public boolean release(SkillCast<VecDefense> cast) { return true; }
    @Override public int getCooldownTicks(float proficiency) { return 0; }
}
