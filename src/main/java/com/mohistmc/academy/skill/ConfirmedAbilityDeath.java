package com.mohistmc.academy.skill;

import com.mohistmc.academy.skill.ability.telekinesis.LiquidShadowEntity;
import com.mohistmc.academy.skill.ability.telekinesis.TelekinesisPassiveHandler;
import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.LiveSkills;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** Exactly the accepted death branch, before vanilla removes or drops player inventory. */
public final class ConfirmedAbilityDeath {
    private ConfirmedAbilityDeath() {}

    public static void accept(LivingEntity entity) {
        if (entity.level().isClientSide()) return;
        LiveSkills.endAll(entity, EndReason.DEATH);
        if (entity instanceof LiquidShadowEntity shadow) TelekinesisPassiveHandler.shadowGone(shadow);
        if (entity instanceof ServerPlayer player) {
            SkillEventHandler.onConfirmedDeath(player);
            com.mohistmc.academy.network.SkillInputSessionManager.onConfirmedDeath(player);
            // Last: ended skills may have set cooldowns that death must clear.
            SkillEventHandler.resetOnDeath(player);
        }
    }
}
