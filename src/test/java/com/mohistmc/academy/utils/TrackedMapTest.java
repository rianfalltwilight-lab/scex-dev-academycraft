package com.mohistmc.academy.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TrackedMapTest {
    private final TrackedMap<Integer> map = new TrackedMap<>(3);

    @Test
    void onlyRealChangesCount() {
        assertTrue(map.put("a", 1));
        int revision = map.revision();
        assertFalse(map.put("a", 1), "same value");
        assertFalse(map.remove("b"), "not there");
        assertFalse(map.put(" ", 1), "blank name");
        assertFalse(map.put(null, 1), "no name");
        assertFalse(map.put("x".repeat(TrackedMap.MAX_KEY_LENGTH + 1), 1), "name too long");
        assertEquals(revision, map.revision());
    }

    @Test
    void newEntriesStopAtTheLimitButOldOnesStillChange() {
        for (String key : List.of("a", "b", "c")) map.put(key, 1);
        assertFalse(map.put("d", 1));
        assertTrue(map.put("a", 2));
        assertEquals(List.of("a", "b", "c"), List.copyOf(map.keys()));
    }

    @Test
    void sinceGivesOnlyWhatChangedAfterwards() {
        map.put("a", 1);
        map.put("b", 1);
        int known = map.revision();
        map.put("b", 2);
        map.put("c", 3);
        assertEquals(new TrackedMap.Delta<>(false, Map.of("b", 2, "c", 3)), map.since(known));
        assertEquals(new TrackedMap.Delta<>(true, Map.of("a", 1, "b", 2, "c", 3)), map.since(TrackedMap.NOTHING));
    }

    @Test
    void removingAnythingResendsTheWholeMap() {
        map.put("a", 1);
        map.put("b", 1);
        int known = map.revision();
        map.remove("a");
        assertEquals(new TrackedMap.Delta<>(true, Map.of("b", 1)), map.since(known));
        assertEquals(new TrackedMap.Delta<>(false, Map.of()), map.since(map.revision()));
        map.clear();
        assertEquals(new TrackedMap.Delta<>(true, Map.of()), map.since(known));
    }

    @Test
    void applyingADeltaGivesTheSameContent() {
        TrackedMap<Integer> copy = new TrackedMap<>(3);
        copy.put("stale", 9);
        map.put("a", 1);
        copy.apply(map.since(TrackedMap.NOTHING));
        int known = map.revision();
        map.put("b", 2);
        copy.apply(map.since(known));
        assertEquals(map.since(TrackedMap.NOTHING), copy.since(TrackedMap.NOTHING));
    }
}
