package com.mohistmc.academy.skill;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

final class PlayerAbilityDataMigrationTest {
    @Test
    void importsRawFinal112Data() {
        CompoundTag old = new CompoundTag();
        old.putInt("catID", 2);
        old.putBoolean("activated", true);
        old.putFloat("curCP", 1234);
        old.putFloat("addMaxCP", 77);
        old.putFloat("addMaxOverload", 8);
        old.putFloat("expAddedThisLevel", 1.5f);
        old.putInt("presetID", 3);
        // 第 0、3、6 位：传送系的 threatening_teleport、mark_teleport、shift_tp。
        old.putLongArray("learnedSkills", new long[] {0b1001001});
        ListTag proficiency = new ListTag();
        for (int i = 0; i < 12; i++) proficiency.add(FloatTag.valueOf(i / 100f));
        old.put("skillExps", proficiency);
        CompoundTag before = old.copy();

        CompoundTag now = PlayerAbilityDataMigration.migrate(old);

        assertEquals(before, old, "the input tag must stay untouched");
        assertEquals("teleporter", now.getString("ability"));
        assertTrue(now.getBoolean("ability_active"));
        assertEquals(1234, now.getFloat("cp"));
        assertEquals(77, now.getFloat("usage_max_cp"));
        assertEquals(8, now.getFloat("usage_max_overload"));
        assertEquals(1.5f, now.getFloat("level_progress_exp"));
        assertEquals(3, now.getInt("current_preset"));
        assertEquals(List.of("threatening_teleport", "mark_teleport", "shift_tp"), strings(now, "learned"));
        assertEquals(.06f, now.getCompound("proficiency").getFloat("shift_tp"));
        assertEquals(now, PlayerAbilityDataMigration.migrate(now), "migrating twice changes nothing");
    }

    @Test
    void anUnknownCategoryIsNotGuessed() {
        CompoundTag old = new CompoundTag();
        old.putInt("catID", 9);
        old.putLongArray("learnedSkills", new long[] {-1});
        CompoundTag now = PlayerAbilityDataMigration.migrate(old);
        assertFalse(now.contains("ability"));
        assertFalse(now.contains("learned"));
    }

    @Test
    void versionOneSavesKeepTheTutorialsTheyAlreadyUnlocked() {
        CompoundTag old = new CompoundTag();
        old.putInt("data_version", 1);
        ListTag obtained = new ListTag();
        obtained.add(StringTag.valueOf("academy:terminal_installer"));
        obtained.add(StringTag.valueOf("minecraft:dirt"));
        old.put("obtained", obtained);
        assertEquals(List.of("terminal"), strings(PlayerAbilityDataMigration.migrate(old), "activated_tutorials"));
    }

    private static List<String> strings(CompoundTag tag, String key) {
        return tag.getList(key, Tag.TAG_STRING).stream().map(Tag::getAsString).toList();
    }
}
