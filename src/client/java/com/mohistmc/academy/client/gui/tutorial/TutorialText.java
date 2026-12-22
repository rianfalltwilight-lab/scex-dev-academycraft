package com.mohistmc.academy.client.gui.tutorial;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.tutorial.ACTutorial;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/** 教程的标题和简介，从 assets/academy/tutorials/{lang}/{id}.md 读取，按语言缓存。 */
public final class TutorialText {
    private static final Map<String, String> CACHE = new ConcurrentHashMap<>();

    private TutorialText() {}

    public static void clearCache() { CACHE.clear(); }

    public static String title(ACTutorial tutorial) { return section(tutorial, "![title]", "![brief]", tutorial.id); }

    public static String brief(ACTutorial tutorial) { return section(tutorial, "![brief]", "![content]", ""); }

    private static String section(ACTutorial tutorial, String from, String to, String missing) {
        String raw = raw(tutorial.id);
        int start = raw.indexOf(from), end = raw.indexOf(to);
        return start == -1 || end == -1 || start >= end ? missing : raw.substring(start + from.length(), end).trim();
    }

    private static String raw(String id) {
        String lang = Minecraft.getInstance().getLanguageManager().getSelected();
        return CACHE.computeIfAbsent(lang + "\u0000" + id, key -> load(id, lang));
    }

    private static String load(String id, String lang) {
        String text = read(id, lang);
        // 繁体中文没有单独的页面，先读简体，再退回英文。
        if (text == null && ("zh_tw".equals(lang) || "zh_hk".equals(lang))) text = read(id, "zh_cn");
        if (text == null) text = read(id, "en_us");
        return text != null ? text : "![title]\n" + id + "\n![brief]\nTutorial resource unavailable\n![content]\n"
                + "## Tutorial unavailable\nThe tutorial resource could not be loaded. Try reloading resources or reinstalling the mod.";
    }

    private static String read(String id, String lang) {
        var file = Minecraft.getInstance().getResourceManager().getResource(
                ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "tutorials/" + lang + "/" + id + ".md"));
        if (file.isEmpty()) return null;
        try (InputStream in = file.get().open()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }
}
