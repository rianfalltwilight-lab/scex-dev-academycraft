package com.mohistmc.academy.skill;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

/** Regression contracts and behavioral checks for the performance overhaul (P-01 through P-11). */
class AbilityFingerprintTest {
    @Test
    void abilityFingerprintsDetectRuntimeAndProfileChangesWithoutAllocation() {
        PlayerAbilityData data = new PlayerAbilityData();
        long baseProfile = data.profileFingerprint();
        long baseRuntime = data.runtimeFingerprint();
        assertEquals(baseProfile, data.profileFingerprint());
        assertEquals(baseRuntime, data.runtimeFingerprint());

        data.setCurrentCp(data.getCurrentCp() - 5f);
        assertEquals(baseProfile, data.profileFingerprint(), "runtime CP change must not dirty profile fingerprint");
        assertNotEquals(baseRuntime, data.runtimeFingerprint(), "runtime CP change must change runtime fingerprint");

        data.markObtained("minecraft:iron_ingot");
        assertNotEquals(baseProfile, data.profileFingerprint(), "profile change must change profile fingerprint");
    }
}
