package com.mohistmc.academy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class KeyEdgeTest {
    private static final KeyEdge NOTHING = new KeyEdge(false, false, false);

    @Test
    void holdingAKeyIsNotANewPressEvenWhileTheSystemAutoRepeatsIt() {
        assertEquals(NOTHING, KeyEdge.of(true, true, false, false));
        assertEquals(NOTHING, KeyEdge.of(true, true, true, false));
    }

    @Test
    void pressesWithinOneTickAreNotLost() {
        assertEquals(new KeyEdge(false, true, false), KeyEdge.of(false, true, true, false));
        assertEquals(new KeyEdge(false, true, true), KeyEdge.of(false, false, true, true));
        assertEquals(new KeyEdge(true, true, false), KeyEdge.of(true, true, true, true));
    }

    @Test
    void lettingGoIsNotAPress() {
        assertEquals(NOTHING, KeyEdge.of(true, false, false, true));
        assertEquals(NOTHING, KeyEdge.of(false, false, false, false));
    }
}
