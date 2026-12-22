package com.mohistmc.academy.client.skill;

import com.mohistmc.academy.client.ChargingHudOverlay;
import com.mohistmc.academy.skill.PlayerAbilityData;
import net.minecraft.client.Minecraft;

/** Camera pitch of the ground slam: looks up while charging, snaps down on release. Presentation only. */
final class GroundShockClient extends ClientSkill {
    private boolean wasCharging, releaseEligible;
    private int lastTicks, slamTicks;

    GroundShockClient(String id) { super(id); }

    @Override public void tick(Minecraft mc, PlayerAbilityData data) {
        if (mc.screen != null) {
            wasCharging = false;
            slamTicks = 0;
            return;
        }
        boolean charging = charging();
        if (charging) {
            int tick = Math.max(1, ChargingHudOverlay.currentTicks());
            float pitchDelta = tick < 4 ? tick / 4f : tick <= 20 ? 1f
                    : tick <= 25 ? 1f - (tick - 20) / 5f : 0;
            mc.player.setXRot(mc.player.getXRot() - pitchDelta * .2f);
            lastTicks = tick;
            releaseEligible = mc.player.onGround() && (data.isDevMode()
                    || data.getCurrentCp() >= 80 + 70 * proficiency(data) && !data.isOverloadLocked());
        } else if (wasCharging && lastTicks >= 5 && releaseEligible) {
            slamTicks = 4;
        }
        wasCharging = charging;
        if (slamTicks > 0) {
            mc.player.setXRot(mc.player.getXRot() + 3.4f);
            slamTicks--;
        }
    }

    @Override public void reset() {
        wasCharging = releaseEligible = false;
        lastTicks = slamTicks = 0;
    }
}
