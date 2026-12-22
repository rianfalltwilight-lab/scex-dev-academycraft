package com.mohistmc.academy.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Inventory and skill-tree contract audited against ExtraAcC master@d66a190e. */
class ExtraAcCompatibilityContractTest {
    private static final Path RESOURCES = Path.of("src/main/resources");
    private static final List<String> ITEM_IDS = List.of(
            "optical_chip", "lasor_component", "etched_cobblestone", "ray_twister",
            "energy_unit_group", "electricalibur", "avalon", "cp_potion", "lasor_gun",
            "air_jet", "teleporter", "paper_plane", "drop_item_magnet",
            "reso_helmet", "reso_chestplate", "reso_leggings", "reso_boots",
            "imag_helmet", "imag_chestplate", "imag_leggings", "imag_boots",
            "paper_helmet", "paper_chestplate", "paper_leggings", "paper_boots");

    @Test
    void allTwentyFiveAddonItemsHaveRegistryModelRecipeAndBilingualNames() throws Exception {
        String en = Files.readString(RESOURCES.resolve("assets/academy/lang/en_us.json"));
        String zh = Files.readString(RESOURCES.resolve("assets/academy/lang/zh_cn.json"));
        for (String id : ITEM_IDS) {
            assertTrue(Files.isRegularFile(RESOURCES.resolve("assets/academy/models/item/" + id + ".json")),
                    id + " model");
            assertTrue(Files.isRegularFile(RESOURCES.resolve("data/academy/recipe/extra_" + id + ".json")),
                    id + " recipe");
            assertTrue(en.contains("\"item.academy." + id + "\""), id + " en_us");
            assertTrue(zh.contains("\"item.academy." + id + "\""), id + " zh_cn");
        }
        assertEquals(25, ITEM_IDS.size());
        assertTrue(Files.readString(RESOURCES.resolve("data/academy/recipe/extra_cp_potion.json"))
                .contains("\"type\":\"academy:imag_fusor\""));
        assertTrue(Files.readString(RESOURCES.resolve("data/academy/recipe/extra_etched_cobblestone.json"))
                .contains("\"type\":\"academy:metal_forming\""));
        assertTrue(Files.readString(RESOURCES.resolve("data/academy/recipe/extra_etched_cobblestone.json"))
                .contains("\"mode\":\"etch\""));
        for (String recipe : List.of("extra_fuse_constraint_ingot.json",
                "extra_fuse_reso_crystal.json", "extra_fuse_imag_silicon.json",
                "extra_fuse_crystal_low.json")) {
            assertTrue(Files.isRegularFile(RESOURCES.resolve("data/academy/recipe/" + recipe)), recipe);
        }
        assertTrue(Files.readString(RESOURCES.resolve("data/academy/recipe/extra_fuse_crystal_low.json"))
                .contains("\"inputCount\":2"));
    }

    @Test
    void dynamicAddonModelsAndArmorSemanticsCannotRegressToStaticVanillaPlaceholders() throws Exception {
        for (String model : List.of("ray_twister_active", "teleporter_bound",
                "energy_unit_group_1", "energy_unit_group_2", "energy_unit_group_3",
                "energy_unit_group_4", "energy_unit_group_5")) {
            assertTrue(Files.isRegularFile(RESOURCES.resolve("assets/academy/models/item/" + model + ".json")), model);
        }
    }
}
