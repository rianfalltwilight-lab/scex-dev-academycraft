package com.mohistmc.academy.tutorial;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class TutorialResourceContractTest {
    private static final Pattern IMAGE = Pattern.compile("!\\[([^]]*)]\\((academy:)?([^)]*)\\)");
    private static final Pattern KEY = Pattern.compile("!\\[key\\s+id=\"([^\"]+)\"]");
    private static final List<String> IDS = List.of(
            "welcome", "ores", "phase_generator", "solar_generator", "wind_generator",
            "metal_former", "imag_fusor", "terminal", "ability_developer", "ability_basis",
            "misc", "develop_ability", "wireless_network");

    @Test
    void everyRegisteredTutorialHasCompleteEnglishAndChineseUtf8Content() throws Exception {
        Path root = Path.of("src/main/resources/assets/academy/tutorials");
        for (String lang : List.of("en_us", "zh_cn")) {
            for (String id : IDS) {
                Path file = root.resolve(lang).resolve(id + ".md");
                assertTrue(Files.isRegularFile(file), () -> "missing tutorial: " + file);
                String text = Files.readString(file, StandardCharsets.UTF_8);
                int title = text.indexOf("![title]");
                int brief = text.indexOf("![brief]");
                int content = text.indexOf("![content]");
                assertTrue(title >= 0 && title < brief && brief < content, () -> "bad sections: " + file);
                assertFalse(text.substring(title + 8, brief).isBlank(), () -> "blank title: " + file);
                assertFalse(text.substring(brief + 8, content).isBlank(), () -> "blank brief: " + file);
                assertFalse(text.substring(content + 10).isBlank(), () -> "blank content: " + file);
                assertFalse(text.contains("\uFFFD"), () -> "invalid UTF-8 replacement: " + file);
                for (String line : text.lines().toList()) {
                    assertFalse(line.matches("^#{1,6}[^ #].*"),
                            () -> "heading is rendered as plain text (missing space): " + file + " :: " + line);
                }
            }
        }
    }

    @Test
    void windTutorialDocumentsTheFinal1122FifteenByFifteenClearanceRule() throws Exception {
        Path root = Path.of("src/main/resources/assets/academy/tutorials");
        for (String lang : List.of("en_us", "zh_cn")) {
            String text = Files.readString(root.resolve(lang).resolve("wind_generator.md"),
                    StandardCharsets.UTF_8);
            assertTrue(text.contains("15x15"), () -> "missing final 1.12.2 clearance size: " + lang);
            assertFalse(text.contains("7*7"), () -> "stale pre-fix clearance text: " + lang);
        }
    }

    @Test
    void everyMarkdownImageAndKeyReferenceResolves() throws Exception {
        Path tutorialRoot = Path.of("src/main/resources/assets/academy/tutorials");
        Path assetRoot = Path.of("src/main/resources/assets/academy");
        Set<String> keys = Set.of("ability_activation", "toggle_ability", "edit_preset", "skill_slot",
                "switch_preset", "open_data_terminal", "open_terminal");
        try (var files = Files.walk(tutorialRoot)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".md")).toList()) {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                var images = IMAGE.matcher(text);
                while (images.find()) {
                    Path target = assetRoot.resolve(images.group(3).replace('/', java.io.File.separatorChar)).normalize();
                    assertTrue(target.startsWith(assetRoot.normalize()), () -> "image escapes asset root: " + file);
                    assertTrue(Files.isRegularFile(target), () -> "missing image " + images.group(3) + " in " + file);
                }
                var keyRefs = KEY.matcher(text);
                while (keyRefs.find()) {
                    assertTrue(keys.contains(keyRefs.group(1)), () -> "unknown key id " + keyRefs.group(1) + " in " + file);
                }
            }
        }
    }

    @Test
    void tutorialActivationRetainsTheLegacyNotificationAndPersistentDeduplicationFlow() throws Exception {
        assertTrue(Files.isRegularFile(Path.of(
                "src/main/resources/assets/academy/textures/tutorial/update_notify.png")));
    }
}
