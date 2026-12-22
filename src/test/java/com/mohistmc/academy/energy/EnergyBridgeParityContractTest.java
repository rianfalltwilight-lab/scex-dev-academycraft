package com.mohistmc.academy.energy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

class EnergyBridgeParityContractTest {
    private static final Path ROOT = Path.of("src/main");

    @Test
    void shipsExactLegacyTexturesRecipesLootAndTutorial() throws Exception {
        Path inputTexture = ROOT.resolve("resources/assets/academy/textures/block/rf_input.png");
        Path outputTexture = ROOT.resolve("resources/assets/academy/textures/block/rf_output.png");
        assertEquals("b5e86bc7cb6b54a3383d9a2b55c73794e5347deeb03d667107dafca6afe7881a",
                sha256(inputTexture));
        assertEquals("ea900ec425d9851b7c9418dafd4efbeec24eb03d065ae6e381649e54da86c71f",
                sha256(outputTexture));
        for (String id : List.of("rf_input", "rf_output")) {
            assertTrue(Files.isRegularFile(ROOT.resolve("resources/assets/academy/blockstates/" + id + ".json")));
            assertTrue(Files.isRegularFile(ROOT.resolve("resources/assets/academy/models/block/" + id + ".json")));
            assertTrue(Files.isRegularFile(ROOT.resolve("resources/assets/academy/models/item/" + id + ".json")));
            assertTrue(Files.isRegularFile(ROOT.resolve("resources/data/academy/loot_table/blocks/" + id + ".json")));
            String recipe = Files.readString(ROOT.resolve("resources/data/academy/recipe/official_" + id + ".json"));
            assertTrue(recipe.contains("\"ABC\""));
            assertTrue(recipe.contains("\" D \""));
        }
        assertTrue(Files.readString(ROOT.resolve("resources/data/academy/recipe/official_rf_input.json"))
                .contains("academy:constraint_plate"));
        assertTrue(Files.readString(ROOT.resolve("resources/data/academy/recipe/official_rf_output.json"))
                .contains("academy:reso_crystal"));
        assertTrue(Files.isRegularFile(ROOT.resolve("resources/assets/academy/tutorials/en_us/energy_bridge.md")));
        assertTrue(Files.isRegularFile(ROOT.resolve("resources/assets/academy/tutorials/zh_cn/energy_bridge.md")));
    }

    private static String sha256(Path path) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(Files.readAllBytes(path)));
    }
}
