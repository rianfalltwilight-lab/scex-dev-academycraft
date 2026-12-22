package com.mohistmc.academy.client;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import com.mohistmc.academy.network.ChargingHandshake;

class AbilityLoopLifecycleContractTest {
    @Test void chargingProtocolIsSafeUnderDuplicateReorderedDelayedAndLostPackets() {
        assertEquals(ChargingHandshake.AckAction.ACCEPT,
                ChargingHandshake.ack(true, false, 7L, "skill", 7L, "skill", true, 11L));
        assertEquals(ChargingHandshake.AckAction.IGNORE,
                ChargingHandshake.ack(false, false, 7L, "skill", 7L, "skill", true, 11L));
        assertEquals(ChargingHandshake.AckAction.IGNORE,
                ChargingHandshake.ack(true, false, 8L, "replacement", 7L, "skill", true, 11L));
        assertEquals(ChargingHandshake.AckAction.ACK_AND_CANCEL,
                ChargingHandshake.ack(true, true, 9L, "skill", 9L, "skill", true, 12L));
        assertTrue(ChargingHandshake.serverStartExpired(false, 100L, 201L));
        assertFalse(ChargingHandshake.serverStartExpired(true, 100L, 1000L));
    }
}
