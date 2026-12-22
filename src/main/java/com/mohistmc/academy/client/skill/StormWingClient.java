package com.mohistmc.academy.client.skill;

import com.mohistmc.academy.network.StormWingInputPacket;
import com.mohistmc.academy.skill.PlayerAbilityData;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.PacketDistributor;

/** Forwards WASD to the server while Storm Wing runs; see {@link StormWingInputPacket}. */
final class StormWingClient extends ClientSkill {
    private static final int HEARTBEAT_TICKS = 20;
    private byte lastForward, lastLeft;
    private int sinceSent;

    StormWingClient(String id) { super(id); }

    @Override public void reset() {
        lastForward = lastLeft = 0;
        sinceSent = 0;
    }

    @Override public void tick(Minecraft mc, PlayerAbilityData data) {
        if (mc.getConnection() == null || !charging()) {
            reset();
            return;
        }
        byte forward = StormWingInputPacket.axis(mc.player.input.forwardImpulse);
        byte left = StormWingInputPacket.axis(mc.player.input.leftImpulse);
        // Send on change, plus a slow heartbeat so a dropped packet cannot pin a direction.
        if (forward != lastForward || left != lastLeft || ++sinceSent >= HEARTBEAT_TICKS) {
            PacketDistributor.sendToServer(new StormWingInputPacket(forward, left));
            lastForward = forward;
            lastLeft = left;
            sinceSent = 0;
        }
    }
}
