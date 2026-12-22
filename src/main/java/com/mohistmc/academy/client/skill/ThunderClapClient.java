package com.mohistmc.academy.client.skill;

import com.mohistmc.academy.client.ChargingHudOverlay;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.ability.electromaster.ElectromasterRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Restores ThunderClapContextC's local 0.1 -> 0.001 walk-speed charge curve, and draws its aim. */
final class ThunderClapClient extends ClientSkill {
    private LocalPlayer slowedPlayer;
    private float originalSpeed;

    ThunderClapClient(String id) { super(id); }

    @Override public void tick(Minecraft mc, PlayerAbilityData data) {
        if (!charging()) {
            reset();
            return;
        }
        if (slowedPlayer != mc.player) {
            reset();
            slowedPlayer = mc.player;
            originalSpeed = slowedPlayer.getAbilities().getWalkingSpeed();
        }
        slowedPlayer.getAbilities().setWalkingSpeed(ElectromasterRules.thunderClapWalkSpeed(
                originalSpeed, ChargingHudOverlay.chargeProgress()));
    }

    @Override public void reset() {
        if (slowedPlayer != null) slowedPlayer.getAbilities().setWalkingSpeed(originalSpeed);
        slowedPlayer = null;
        originalSpeed = 0;
    }

    @Override public void renderWorld(RenderLevelStageEvent event, Minecraft mc, PlayerAbilityData data) {
        if (charging()) SkillAimRenderer.thunderClap(event, mc);
    }
}
