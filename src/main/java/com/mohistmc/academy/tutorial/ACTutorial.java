package com.mohistmc.academy.tutorial;

import com.mohistmc.academy.AcademyCraft;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * 教程条目。标题和正文在 assets/academy/tutorials/{lang}/{id}.md，只有客户端会读。
 */
public class ACTutorial {

    public enum Tag {
        CRAFT, SMELT, VIEW;

        public final ResourceLocation icon = ResourceLocation.fromNamespaceAndPath(
                AcademyCraft.MODID, "textures/guis/icons/icon_" + this.name().toLowerCase(Locale.ROOT) + ".png");
    }

    public static final boolean SHOW_ALL = false;

    public final String id;

    private Condition condition = Conditions.alwaysTrue();
    private boolean defaultInstalled = true;

    private final List<ViewGroup> previewHandlers = new ArrayList<>();

    public ACTutorial(String id) {
        this.id = id;
    }

    public ACTutorial addCondition(Condition condition) {
        defaultInstalled = false;
        if (this.condition == Conditions.alwaysTrue()) {
            this.condition = condition;
        } else {
            this.condition = this.condition.or(condition);
        }
        return this;
    }

    public ACTutorial addPreview(ViewGroup... handlers) {
        for (ViewGroup h : handlers) previewHandlers.add(h);
        return this;
    }

    public List<ViewGroup> getPreview() {
        return previewHandlers;
    }

    public boolean isActivated(Player player) {
        if (SHOW_ALL) return true;
        return this.condition.test(player);
    }

    public boolean isDefaultInstalled() {
        return defaultInstalled;
    }
}
