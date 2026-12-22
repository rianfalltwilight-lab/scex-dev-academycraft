package com.mohistmc.academy.skill;

import com.mohistmc.academy.world.AcademyAttributes;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;

/** 玩家身上影响能力的属性倍率，每 tick 抄一份；不存盘，1 表示没有影响。 */
final class OwnerAttributes {
    float maxCp = 1, maxOverload = 1, cpRegen = 1, overloadRecovery = 1, cpCost = 1, cooldown = 1, proficiencyGain = 1;

    void update(LivingEntity owner) {
        maxCp = value(owner, AcademyAttributes.MAX_CP);
        maxOverload = value(owner, AcademyAttributes.MAX_OVERLOAD);
        cpRegen = value(owner, AcademyAttributes.CP_REGEN);
        overloadRecovery = value(owner, AcademyAttributes.OVERLOAD_RECOVERY);
        cpCost = value(owner, AcademyAttributes.CP_COST);
        cooldown = value(owner, AcademyAttributes.COOLDOWN);
        proficiencyGain = value(owner, AcademyAttributes.PROFICIENCY_GAIN);
    }

    private static float value(LivingEntity owner, Holder<Attribute> attribute) {
        var instance = owner.getAttribute(attribute);
        if (instance == null) return 1;
        double value = instance.getValue();
        return Double.isFinite(value) ? (float) Math.max(0, value) : 1;
    }
}
