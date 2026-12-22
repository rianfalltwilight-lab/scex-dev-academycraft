package com.mohistmc.academy.skill;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** 玩家存下的一个传送点。 */
public record TeleportLocation(String name, String dimension, double x, double y, double z) {
    /** 去掉名字两端的空格；名字、维度或坐标不合法时返回 null。 */
    public static @Nullable TeleportLocation sanitize(@Nullable TeleportLocation location) {
        if (location == null || location.name == null || location.dimension == null) return null;
        String name = location.name.strip();
        if (name.isEmpty() || name.length() > 32 || ResourceLocation.tryParse(location.dimension) == null) return null;
        // 写成“在范围内”的样子，NaN 和无穷大也会被挡掉。
        if (!(Math.abs(location.x) <= 29_999_984 && Math.abs(location.z) <= 29_999_984
                && Math.abs(location.y) <= 2048)) return null;
        return new TeleportLocation(name, location.dimension, location.x, location.y, location.z);
    }
}
