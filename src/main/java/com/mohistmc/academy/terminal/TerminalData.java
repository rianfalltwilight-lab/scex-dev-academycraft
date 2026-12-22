package com.mohistmc.academy.terminal;

import com.mohistmc.academy.utils.TrackedMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Unit;

/** 玩家的数据终端：装没装、装了哪些应用、收录了哪些曲子。 */
public final class TerminalData {
    public static final int MAX_APPS = 256, MAX_MEDIA = 1024;

    private boolean installed;
    private int misakaId = -1;
    private final TrackedMap<Unit> apps = new TrackedMap<>(MAX_APPS);
    private final TrackedMap<Unit> media = new TrackedMap<>(MAX_MEDIA);

    public TerminalData() {
        installApp(AppRegistry.ABOUT.getAppId());
        installApp(AppRegistry.SETTINGS.getAppId());
        installApp(AppRegistry.TUTORIAL.getAppId());
    }

    public boolean isInstalled() { return installed; }
    public void setInstalled(boolean installed) { this.installed = installed; }

    /** 御坂网络编号，还没分配时是 -1。 */
    public int getMisakaId() { return misakaId; }
    public void setMisakaId(int misakaId) { this.misakaId = misakaId; }

    public boolean hasApp(TerminalApp app) { return apps.contains(app.getAppId()); }
    public boolean hasApp(String appId) { return apps.contains(appId); }
    public void installApp(String appId) { apps.put(appId, Unit.INSTANCE); }
    /** 只用来查看和同步，安装请用 {@link #installApp}。 */
    public TrackedMap<Unit> apps() { return apps; }

    public boolean hasMedia(String mediaId) { return media.contains(mediaId); }
    public void addMedia(String mediaId) { media.put(mediaId, Unit.INSTANCE); }
    /** 只用来查看和同步，收录请用 {@link #addMedia}。 */
    public TrackedMap<Unit> media() { return media; }

    public void save(CompoundTag tag) {
        tag.putBoolean("terminal_installed", installed);
        tag.putInt("misaka_id", misakaId);
        tag.put("installed_apps", apps.saveKeys());
        tag.put("loaded_media", media.saveKeys());
    }

    public void load(CompoundTag tag) {
        installed = tag.getBoolean("terminal_installed");
        if (tag.contains("misaka_id")) misakaId = tag.getInt("misaka_id");
        for (Tag app : tag.getList("installed_apps", Tag.TAG_STRING)) installApp(app.getAsString());
        for (Tag song : tag.getList("loaded_media", Tag.TAG_STRING)) addMedia(song.getAsString());
    }
}
