package com.mohistmc.academy.skill.ability.teleporter;

import com.mohistmc.academy.skill.ScrollRange;
import com.mohistmc.academy.skill.ability.LoadedRaycast;

import com.mohistmc.academy.config.DynamicSkillRules;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.ability.teleporter.PenetrateTargeting.Destination;
import com.mohistmc.academy.skill.cast.SkillCast;
import com.mohistmc.academy.world.AcademySounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

import static com.mohistmc.academy.utils.MathUtils.lerpf;

/** Final 1.12.2 wall scanner: hold a marker, tune distance with the wheel, then release. */
public final class PenetrateTeleportEffect implements ChargingSkillEffect<Void> {

    @Override public String getId() { return "penetrate_teleport"; }
    /** 滚轮调传送距离。 */
    @Override public ScrollRange scrollRange(PlayerAbilityData data) {
        return new ScrollRange(.5F, lerpf(10, 35, data.getProficiency(getId())));
    }
    @Override public boolean appliesBaseResourceCost() { return false; }
    @Override public boolean grantsActivationProficiency() { return false; }
    @Override public int getMinChargeTicks() { return 0; }
    @Override public int getMaxChargeTicks() { return 1; }
    @Override public int getSessionTimeoutTicks(PlayerAbilityData data) { return Integer.MAX_VALUE; }

    @Override public boolean canStartCharging(ServerPlayer player, PlayerAbilityData data) {
        return DynamicSkillRules.enabled(getId());
    }

    @Override
    public boolean release(SkillCast<Void> cast) {
        ServerPlayer player = cast.player();
        PlayerAbilityData data = cast.data();
        float exp = cast.proficiency();
        Destination destination = PenetrateTargeting.destination(player, data, cast.releaseValue());
        if (!destination.available()) return false;
        BlockPos pos = BlockPos.containing(destination.position());
        if (!LoadedRaycast.isLoaded(player.serverLevel(), pos)
                || !TeleportDestinations.isSafe(player, player.serverLevel(), destination.position())) return false;
        double distance = player.position().distanceTo(destination.position());
        if (!DynamicSkillRules.payForced(data, getId(),
                (float) (distance * lerpf(14, 9, exp)), lerpf(80, 50, exp))) return false;

        ServerLevel level = player.serverLevel();
        TeleportSkillHelper.teleport(player, destination.position());
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                AcademySounds.TP_TP, SoundSource.PLAYERS, .5f, 1f);
        DynamicSkillRules.addExp(player, data, getId(), (float) (.00014 * distance));
        return true;
    }

    @Override public int getCooldownTicks(float proficiency) { return (int) lerpf(50, 30, proficiency); }
}
