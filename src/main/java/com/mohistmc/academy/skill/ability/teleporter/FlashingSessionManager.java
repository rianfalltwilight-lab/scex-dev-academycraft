package com.mohistmc.academy.skill.ability.teleporter;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.network.FlashingStatePacket;
import com.mohistmc.academy.network.FlashingHeldInput;
import com.mohistmc.academy.network.SafePayloadSender;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.Skill;
import com.mohistmc.academy.skill.SkillRegistry;
import com.mohistmc.academy.skill.AbilityInterferenceService;
import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.LiveSkill;
import com.mohistmc.academy.skill.cast.LiveSkills;
import com.mohistmc.academy.world.AcademySounds;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** Server-owned Flashing context: direction keys preview while held and commit only on release. */
@EventBusSubscriber(modid = AcademyCraft.MODID)
public final class FlashingSessionManager {
    /** Lost key-up packets cancel the preview instead of causing a delayed teleport. */
    static final long HELD_INPUT_TIMEOUT_TICKS = 40;

    private static final class Flashing implements LiveSkill<ServerPlayer> {
        private final long epoch;
        private final long expires;
        private final float exp;
        private final float overloadKeep;
        private long lastBlink = -1;
        private int heldDirection = -1;
        private long heldSince = -1;

        private Flashing(long epoch, long expires, float exp, float overloadKeep) {
            this.epoch = epoch;
            this.expires = expires;
            this.exp = exp;
            this.overloadKeep = overloadKeep;
        }

        private void hold(int direction, long now) {
            heldDirection = direction;
            heldSince = now;
        }

        private void clearHeld() { hold(-1, -1); }

        private boolean expired(ServerPlayer player, PlayerAbilityData data, long now) {
            return AbilityInterferenceService.isInterfered(player)
                    || !data.isAbilityActive() || !data.hasLearnedSkill("flashing")
                    || !data.canUseSkill(SkillRegistry.getSkill("flashing")) || now > expires;
        }

        @Override
        public boolean tick(ServerPlayer player) {
            PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
            long now = player.serverLevel().getGameTime();
            if (expired(player, data, now)) return false;
            if (heldDirection != -1 && now - heldSince > HELD_INPUT_TIMEOUT_TICKS) clearHeld();
            if (data.getCurrentOverload() < overloadKeep) data.setCurrentOverload(overloadKeep);
            return true;
        }

        /** Legacy Flashing set its cooldown on every termination, overload included. */
        @Override
        public void end(ServerPlayer player, EndReason reason) {
            if (reason == EndReason.LOGOUT) return;
            if (!reason.lifecycle() || reason == EndReason.SERVER_STOP)
                player.getData(AcademyAttachments.PLAYER_ABILITY).setCooldown("flashing", (int) (900 - 500 * exp));
            SafePayloadSender.send(player, new FlashingStatePacket(false, epoch));
        }

        @Override public boolean endsOn(EndReason reason) { return true; }
    }

    private FlashingSessionManager() {}

    public static boolean start(ServerPlayer player, PlayerAbilityData data) {
        Skill skill = SkillRegistry.getSkill("flashing");
        if (LiveSkills.get(player, Flashing.class) != null) return false;
        if (skill == null || !player.isAlive() || AbilityInterferenceService.isInterfered(player)
                || !data.isAbilityActive()
                || !data.hasLearnedSkill(skill.getId()) || !data.canUseSkill(skill)
                || !com.mohistmc.academy.skill.SkillCastGate.allow(player, skill)) {
            SafePayloadSender.send(player, new FlashingStatePacket(false, 0)); return false;
        }
        float exp = data.getProficiency(skill.getId());
        if (!TeleportSkillHelper.consume(data,"flashing", 80 - 20 * exp, 250 - 70 * exp)) {
            // Legacy serverMadeAlive terminated on a failed start debit, and
            // serverTerminated always applied the full cooldown.
            data.setCooldown("flashing", (int) (900 - 500 * exp));
            SafePayloadSender.send(player, new FlashingStatePacket(false, 0)); return false;
        }
        long epoch = player.getRandom().nextLong(); if (epoch == 0) epoch = 1;
        LiveSkills.start(player, new Flashing(epoch, player.serverLevel().getGameTime() + (long) (60 + 90 * exp),
                exp, data.getCurrentOverload()));
        SafePayloadSender.send(player, new FlashingStatePacket(true, epoch));
        return true;
    }

    /** Begin a held preview. No CP is charged and no teleport occurs here. */
    public static boolean hold(ServerPlayer player, PlayerAbilityData data, int direction, long epoch) {
        Flashing session = find(player, direction, epoch);
        long now = player.serverLevel().getGameTime();
        if (session == null || session.expired(player, data, now)
                || !FlashingHeldInput.canHold(session.heldDirection, direction)) return false;
        session.hold(direction, now);
        return true;
    }

    /** Release the same held key to perform. Stale/mismatched releases are harmless. */
    public static boolean release(ServerPlayer player, PlayerAbilityData data, int direction, long epoch) {
        Flashing session = find(player, direction, epoch);
        long now = player.serverLevel().getGameTime();
        if (session == null || session.heldDirection != direction) return false;
        long heldSince = session.heldSince;
        session.clearHeld();
        if (session.expired(player, data, now)
                || !FlashingHeldInput.canRelease(direction, direction, heldSince, now, HELD_INPUT_TIMEOUT_TICKS)
                || session.lastBlink == now) return false;
        Vec3 vector = FlashingTargeting.direction(player, direction);
        Vec3 destination = FlashingTargeting.destination(player, vector, 12 + 6 * session.exp);
        if (destination == null || !TeleportSkillHelper.consume(data,"flashing", 13 - 7 * session.exp, 0)) return false;
        session.lastBlink = now;
        TeleportSkillHelper.teleport(player, destination);
        // Legacy getDest traced from the feet toward eye+dir*dist; this port traces from the eye. Kept as is.
        GravityCancel.start(player);
        player.serverLevel().playSound(null, player.blockPosition(), AcademySounds.TP_TP_FLASHING.value(), SoundSource.PLAYERS, 1, 1);
        com.mohistmc.academy.config.DynamicSkillRules.addExp(player,data,"flashing", .002f);
        com.mohistmc.academy.advancement.LegacyAdvancementBridge.award(player,"teleporter/flashing");
        return true;
    }

    public static boolean cancelHold(ServerPlayer player, int direction, long epoch) {
        Flashing session = find(player, direction, epoch);
        if (session == null || session.heldDirection != direction) return false;
        session.clearHeld();
        return true;
    }

    public static boolean end(ServerPlayer player, long epoch) {
        Flashing session = LiveSkills.get(player, Flashing.class);
        return session != null && session.epoch == epoch && LiveSkills.end(player, session, EndReason.CANCELLED);
    }

    public static void abort(ServerPlayer player) { LiveSkills.end(player, Flashing.class, EndReason.INTERFERED); }

    private static Flashing find(ServerPlayer player, int direction, long epoch) {
        Flashing session = LiveSkills.get(player, Flashing.class);
        return session != null && session.epoch == epoch && direction >= 0 && direction < 4 ? session : null;
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e) { if (e.getEntity() instanceof ServerPlayer p) SafePayloadSender.send(p,new FlashingStatePacket(false,0)); }
}
