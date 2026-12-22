package com.mohistmc.academy.skill;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Guards the registry/category/localization wiring that drives developer induction. */
class InductionFactorCategoryContractTest {
    private static final Path LANG = Path.of("src/main/resources/assets/academy/lang");

    @Test
    void everyBundledLanguageNamesBothPostLegacyFactors() throws Exception {
        try (var languages = Files.list(LANG)) {
            for (Path language : languages.filter(path -> path.toString().endsWith(".json")).toList()) {
                String json = Files.readString(language);
                assertTrue(json.contains("\"item.academy.factor_aerohand\""), language::toString);
                assertTrue(json.contains("\"item.academy.factor_telekinesis\""), language::toString);
                assertFalse(json.contains("\"item.academy.factor_aerohand\": \"item.academy.factor_aerohand\""),
                        language::toString);
                assertFalse(json.contains("\"item.academy.factor_telekinesis\": \"item.academy.factor_telekinesis\""),
                        language::toString);
            }
        }
    }
}
