package com.mohistmc.academy.skill.ability.vecmanip;

import com.mohistmc.academy.skill.SkillInput;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.cast.SkillCast;
import com.mohistmc.academy.skill.passive.PassiveSkillEventHandler;
import com.mohistmc.academy.skill.passive.VecDefense;
import net.minecraft.server.level.ServerPlayer;
import com.mohistmc.academy.config.DynamicSkillRules;

/** Key-controlled server-side lifetime for vector deviation. */
public final class VecDeviationEffect implements ChargingSkillEffect<VecDefense> {
    @Override
    public String getId() { return "vec_deviation"; }
    @Override public SkillInput input() { return SkillInput.TOGGLE; }
    @Override public String chargeHint(boolean full) { return "hud.academy.charge.vector"; }

    @Override public boolean appliesBaseResourceCost(){return false;}
    @Override public boolean grantsActivationProficiency(){return false;}
    @Override public int getMinChargeTicks(){return 0;}
    @Override public int getMaxChargeTicks(){return 1;}
    @Override public int getSessionTimeoutTicks(PlayerAbilityData d){return Integer.MAX_VALUE;}
    @Override public TickResult getSessionTimeoutResult(){return TickResult.ABORT_RESOURCE;}
    private float startOverload(PlayerAbilityData d){return 80-30*d.getProficiency(getId());}
    @Override public boolean canStartCharging(ServerPlayer p,PlayerAbilityData d){return DynamicSkillRules.canPay(d,getId(),0,startOverload(d));}
    @Override public boolean start(SkillCast<VecDefense> cast) {
        if (!DynamicSkillRules.tryPay(cast.data(), getId(), 0, startOverload(cast.data()))) return false;
        cast.holdOverload();
        cast.state(new VecDefense(VecDefense.Mode.DEVIATION));
        return true;
    }
    @Override public TickResult tick(SkillCast<VecDefense> cast) {
        return PassiveSkillEventHandler.deviation(cast) ? TickResult.CONTINUE : TickResult.ABORT_RESOURCE;
    }
    @Override public boolean release(SkillCast<VecDefense> cast) { return true; }
    @Override public int getCooldownTicks(float p){return 0;}
}
