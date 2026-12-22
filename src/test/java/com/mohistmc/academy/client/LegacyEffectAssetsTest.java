package com.mohistmc.academy.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 原版的序列帧必须齐全：渲染器按帧号拼路径，缺一张只会在播放到那一帧时变成紫黑格。 */
final class LegacyEffectAssetsTest {
    private static final Path TEXTURES = Path.of("src/main/resources/assets/academy/textures");

    @Test
    void everyFrameSequenceIsComplete() {
        Map.of("effects/tp_mark", 8, "effects/formula", 10, "effects/mdball", 5, "effects/mdball_active", 4,
                "effects/arc_burst", 40, "effects/blood_splash", 10, "effects/blood_spray/grnd", 3,
                "effects/blood_spray/wall", 3).forEach((folder, frames) -> {
            for (int i = 0; i < frames; i++) exists(folder + "/" + i + ".png");
        });
        for (String key : new String[] {"a", "d", "w", "s"}) exists("abilities/teleporter/flashing/" + key + ".png");
        for (String ray : new String[] {"mdray", "mdray_luck", "mdray_expert", "mdray_small", "railgun"})
            exists("effects/" + ray + "/tile.png");
    }

    @Test
    void formulaFramesAreInTheParticleAtlas() throws Exception {
        // 这些帧不在 textures/particle 目录下，必须手动加入粒子图集。
        assertTrue(Files.readString(Path.of("src/main/resources/assets/minecraft/atlases/particles.json"))
                .contains("effects/formula"));
    }

    private static void exists(String texture) {
        assertTrue(Files.isRegularFile(TEXTURES.resolve(texture)), texture);
    }
}
