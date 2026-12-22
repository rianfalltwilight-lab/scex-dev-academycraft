package com.mohistmc.academy.world;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Cheap source-level guard for the creative-tab crash caused by accepting block items twice. */
class MultiblockPartAssetsTest {
    @Test
    void multiblockImplementationPartsHaveNeitherItemsNorItemModels() throws Exception {
        for (String id : Set.of("matrix_sub", "dev_normal_sub", "dev_advanced_sub", "windgen_fan_block")) {
            assertFalse(Files.exists(Path.of("src/main/resources/assets/academy/models/item", id + ".json")),
                    id + " must not advertise an item model");
            Path loot = Path.of("src/main/resources/data/academy/loot_table/blocks", id + ".json");
            assertTrue(Files.exists(loot), id + " needs an explicit empty loot table");
            assertTrue(Files.readString(loot).contains("\"pools\": []"),
                    id + " loot table must not materialize the proxy block");
        }
    }
}
