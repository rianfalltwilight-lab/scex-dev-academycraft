package com.mohistmc.academy.skill;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.Test;

/**
 * 玩家存档的格式：各种旧存档读进来再写回去，和 {@code golden/player_saves.txt} 逐行比较。
 * 键名、类型和取值都不能变，否则玩家升级后会丢进度。
 *
 * <p>确实要改存档格式时，先提高 {@link PlayerAbilityDataCodec#DATA_VERSION} 并写好迁移，再设环境变量
 * {@code ACADEMY_SAVES_OUT=文件} 跑一遍，用输出替换那个文件。
 */
class PlayerAbilitySaveTest {
    @Test
    void savesKeepTheirFormat() throws Exception {
        StringBuilder actual = new StringBuilder();
        for (var save : saves().entrySet()) {
            CompoundTag written = rewrite(save.getValue());
            assertEquals(canonical(written), canonical(rewrite(written)), save.getKey() + ": saving twice changed the data");
            actual.append(save.getKey()).append(' ').append(canonical(written)).append('\n');
        }
        String out = System.getenv("ACADEMY_SAVES_OUT");
        if (out != null) Files.writeString(Path.of(out), actual);
        try (var in = PlayerAbilitySaveTest.class.getResourceAsStream("/golden/player_saves.txt")) {
            assertNotNull(in, "missing golden/player_saves.txt");
            // 按行比较，Windows 上检出成 CRLF 也一样。
            assertEquals(new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList(), actual.toString().lines().toList());
        }
    }

    private static CompoundTag rewrite(CompoundTag tag) {
        return PlayerAbilityDataCodec.INSTANCE.write(PlayerAbilityDataCodec.INSTANCE.read(null, tag, null), null);
    }

    private static Map<String, CompoundTag> saves() throws Exception {
        Map<String, CompoundTag> saves = new LinkedHashMap<>();
        saves.put("empty", new CompoundTag());
        CompoundTag full = TagParser.parseTag("""
                {data_version:4,ability:"electromaster",level:4,level_progress_exp:1.25f,cp:3210.5f,overload:42.0f,
                overload_locked:1b,usage_max_cp:321.0f,usage_max_overload:12.5f,cp_recovery_delay:7,overload_recovery_delay:19,
                learned:["arc_gen","railgun","brain_course","brain_course_advanced","mind_course"],
                proficiency:{arc_gen:1.0f,railgun:0.4375f,mag_manip:0.25f},
                obtained:["minecraft:dirt","academy:phase_gen"],activated_tutorials:["phase_generator"],
                current_preset:2,presets:{preset_0:{slot_0:"arc_gen",slot_3:"railgun"},preset_1:{},preset_2:{slot_1:"railgun"},preset_3:{}},
                ability_active:1b,terminal_installed:1b,installed_apps:["about","settings","tutorial","media_player"],
                loaded_media:["only_my_railgun"],misaka_id:10032,tutorial_item_granted:1b,dev_mode:0b,
                cooldowns:{railgun:137,arc_gen:1},
                teleport_locations:[{name:"家",dimension:"minecraft:overworld",x:100.5d,y:64.0d,z:-30.5d}]}""");
        saves.put("full", full);
        CompoundTag spent = full.copy();
        spent.putBoolean("dev_mode", true);
        spent.putBoolean("overload_locked", false);
        spent.putFloat("cp", 0);
        saves.put("dev_mode", spent);
        saves.put("addon_skills_and_items", TagParser.parseTag("""
                {data_version:4,ability:"telekinesis",level:2,learned:["psycho_slam","other_mod_skill"],
                proficiency:{other_mod_skill:0.5f},obtained:["other_mod:item"],presets:{preset_3:{slot_2:"other_mod_skill"}},
                cooldowns:{other_mod_skill:55},installed_apps:["other_mod_app"],loaded_media:["other_mod_song"]}"""));
        saves.put("unknown_category", TagParser.parseTag("{data_version:4,ability:\"gone\",level:3,cp:100.0f}"));
        saves.put("rebuilt_v3", TagParser.parseTag("""
                {data_version:3,ability:"meltdowner",level:3,cp:500.0f,max_cp:4200.0f,overload:10.0f,max_overload:640.0f,
                learned:["electron_bomb","brain_course","brain_course_advanced"],proficiency:{electron_bomb:0.75f},
                level_progress_exp:0.5f}"""));
        saves.put("rebuilt_v1", TagParser.parseTag("""
                {data_version:1,ability:"vecmanip",level:1,obtained:["academy:tutorial","academy:terminal_installer"]}"""));
        saves.put("original_1.12.2", TagParser.parseTag("""
                {catID:2,level:3,activated:1b,curCP:1234.0f,addMaxCP:77.0f,addMaxOverload:8.0f,expAddedThisLevel:1.5f,presetID:3,
                learnedSkills:[L;73L],skillExps:[0.0f,0.01f,0.02f,0.03f,0.04f,0.05f,0.06f,0.07f,0.08f,0.09f,0.1f,0.11f]}"""));
        saves.put("damaged", damaged());
        return saves;
    }

    /** 数值越界、NaN、空名字、超长名字和过多的条目。 */
    private static CompoundTag damaged() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("data_version", 4);
        tag.putString("ability", "aerohand");
        tag.putInt("level", 99);
        tag.putFloat("level_progress_exp", Float.NaN);
        tag.putFloat("cp", Float.POSITIVE_INFINITY);
        tag.putFloat("overload", 1e30f);
        tag.putFloat("usage_max_cp", -5);
        tag.putFloat("usage_max_overload", 1e30f);
        tag.putInt("cp_recovery_delay", -3);
        tag.putInt("overload_recovery_delay", 999_999);
        tag.putInt("current_preset", 50);
        tag.putInt("misaka_id", -77);
        tag.put("learned", strings("", " ", "x".repeat(129), "air_jet"));
        tag.put("obtained", strings("", "minecraft:stone", "minecraft:stone"));
        tag.put("installed_apps", strings("", "y".repeat(200)));
        tag.put("loaded_media", strings(" "));
        CompoundTag proficiency = new CompoundTag();
        proficiency.putFloat("air_jet", Float.NaN);
        proficiency.putFloat("air_wall", 7);
        proficiency.putFloat("storm_core", -7);
        proficiency.putFloat("", 1);
        tag.put("proficiency", proficiency);
        CompoundTag cooldowns = new CompoundTag();
        cooldowns.putInt("air_jet", -1);
        cooldowns.putInt("air_wall", Integer.MAX_VALUE);
        tag.put("cooldowns", cooldowns);
        ListTag locations = new ListTag();
        for (int i = 0; i < 40; i++) locations.add(location("p" + i, i % 7 == 0 ? Double.NaN : 64));
        locations.addFirst(location("  ", 64));
        tag.put("teleport_locations", locations);
        return tag;
    }

    private static CompoundTag location(String name, double y) {
        CompoundTag tag = new CompoundTag();
        tag.putString("name", name);
        tag.putString("dimension", "minecraft:overworld");
        tag.putDouble("x", 1);
        tag.putDouble("y", y);
        tag.putDouble("z", -1);
        return tag;
    }

    private static ListTag strings(String... values) {
        ListTag list = new ListTag();
        for (String value : values) list.add(StringTag.valueOf(value));
        return list;
    }

    /** 键按字母排序，字符串列表也排序：它们在代码里是集合，写出的先后没有意义。 */
    private static String canonical(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            List<String> entries = new ArrayList<>();
            for (String key : new TreeSet<>(compound.getAllKeys())) entries.add(StringTag.quoteAndEscape(key) + ":" + canonical(compound.get(key)));
            return "{" + String.join(",", entries) + "}";
        }
        if (tag instanceof ListTag list) {
            List<String> items = new ArrayList<>();
            for (Tag item : list) items.add(canonical(item));
            if (list.getElementType() == Tag.TAG_STRING) Collections.sort(items);
            return "[" + String.join(",", items) + "]";
        }
        return tag.toString();
    }
}
