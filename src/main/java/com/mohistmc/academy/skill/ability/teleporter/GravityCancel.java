package com.mohistmc.academy.skill.ability.teleporter;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.LiveSkill;
import com.mohistmc.academy.skill.cast.LiveSkills;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Forty-tick post-Flashing partial gravity cancel, as legacy GravityCancellor: while airborne and not
 * flying it added {@link #LIFT}=0.072 to vertical velocity each tick, so gravity (0.08) was only partly
 * offset and fall distance kept building.
 *
 * <p>Legacy did this on the client. Writing a player's velocity from the server would overwrite the
 * client's motion with stale server values, so the lift is applied as a transient {@code generic.gravity}
 * modifier instead: the attribute syncs to the client, which then moves itself.  Flashing is the only user.
 */
final class GravityCancel implements LiveSkill<ServerPlayer> {
    static final double LIFT = 0.072;
    private static final ResourceLocation MODIFIER =
            ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "flashing_gravity_cancel");

    private long until;

    private GravityCancel(long until) { this.until = until; }

    static void start(ServerPlayer player) {
        long until = player.serverLevel().getGameTime() + 40;
        GravityCancel running = LiveSkills.get(player, GravityCancel.class);
        if (running != null) running.until = Math.max(running.until, until);
        else LiveSkills.start(player, new GravityCancel(until));
        AttributeInstance gravity = player.getAttribute(Attributes.GRAVITY);
        if (gravity != null && !gravity.hasModifier(MODIFIER)) {
            gravity.addTransientModifier(new AttributeModifier(MODIFIER, -LIFT,
                    AttributeModifier.Operation.ADD_VALUE));
        }
    }

    static boolean active(ServerPlayer player) { return LiveSkills.get(player, GravityCancel.class) != null; }

    @Override public boolean tick(ServerPlayer player) { return player.serverLevel().getGameTime() < until; }

    @Override
    public void end(ServerPlayer player, EndReason reason) {
        AttributeInstance gravity = player.getAttribute(Attributes.GRAVITY);
        if (gravity != null) gravity.removeModifier(MODIFIER);
    }
}
