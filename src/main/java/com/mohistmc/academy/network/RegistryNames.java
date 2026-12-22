package com.mohistmc.academy.network;

import com.mohistmc.academy.skill.SkillRegistry;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.function.IntFunction;
import java.util.function.ToIntFunction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

/**
 * 把注册表里的名字写成编号，通常一两个字节。两端的编号由 NeoForge 在进服时对齐。
 * 注册表里没有的名字（例如附属模组卸载后留在存档里的）照写字符串，读回来一字不差。
 */
public final class RegistryNames {
    public static final StreamCodec<ByteBuf, String> SKILL = codec(SkillRegistry::numberOf, SkillRegistry::nameOf);
    public static final StreamCodec<ByteBuf, String> ITEM = codec(RegistryNames::itemNumber,
            number -> BuiltInRegistries.ITEM.getHolder(number).map(item -> item.key().location().toString()).orElse(null));

    private RegistryNames() {}

    /** @param number 没有编号时返回 -1 */
    private static StreamCodec<ByteBuf, String> codec(ToIntFunction<String> number, IntFunction<String> name) {
        return StreamCodec.of((buffer, value) -> {
            int id = number.applyAsInt(value);
            VarInt.write(buffer, id + 1);
            if (id < 0) ByteBufCodecs.STRING_UTF8.encode(buffer, value);
        }, buffer -> {
            int id = VarInt.read(buffer) - 1;
            String value = id < 0 ? ByteBufCodecs.STRING_UTF8.decode(buffer) : name.apply(id);
            if (value == null) throw new DecoderException("Unknown registry number " + id);
            return value;
        });
    }

    private static int itemNumber(String name) {
        ResourceLocation key = ResourceLocation.tryParse(name);
        if (key == null || !BuiltInRegistries.ITEM.containsKey(key)) return -1;
        var item = BuiltInRegistries.ITEM.get(key);
        // 改过名的物品查得到，但名字已经不是原来那个了。
        return BuiltInRegistries.ITEM.getKey(item).toString().equals(name) ? BuiltInRegistries.ITEM.getId(item) : -1;
    }
}
