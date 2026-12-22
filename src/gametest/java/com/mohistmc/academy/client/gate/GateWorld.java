package com.mohistmc.academy.client.gate;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** 新建并进入一个平坦世界，客户端自动检查就不需要事先准备存档。 */
public final class GateWorld {
    private static boolean requested;

    private GateWorld() {}

    /** 每刻调用；玩家进入世界后返回 true。 */
    public static boolean ready(Minecraft mc) {
        if (mc.getOverlay() != null) return false;
        if (mc.level != null && mc.player != null && mc.getSingleplayerServer() != null) return true;
        if (requested) return false;
        requested = true;
        LevelSettings settings = new LevelSettings("Gate", GameType.SPECTATOR, false, Difficulty.PEACEFUL,
                true, new GameRules(), WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel("gate-" + System.currentTimeMillis(), settings,
                new WorldOptions(0, false, false), registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                        .getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
        return false;
    }
}
