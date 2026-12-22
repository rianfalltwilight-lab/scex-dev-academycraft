package com.mohistmc.academy.tutorial;

import com.mohistmc.academy.utils.TrackedMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Unit;

/** 教程进度：得到过哪些物品，因此解锁了哪些教程。 */
public final class TutorialProgress {
    public static final int MAX_ITEMS = 4096, MAX_TUTORIALS = 256;

    /** 教程物品只送一次（1.0.7 generic.giveCloudTerminal）；只有服务端关心，不同步。 */
    private boolean itemGranted;
    /** 拾取、合成或烧炼得到过的物品。 */
    private final TrackedMap<Unit> obtained = new TrackedMap<>(MAX_ITEMS);
    /** 已经弹过更新提示的教程（1.0.7 TutorialData.activatedTuts），不再重复提示。 */
    private final TrackedMap<Unit> activated = new TrackedMap<>(MAX_TUTORIALS);

    public boolean isItemGranted() { return itemGranted; }
    public void setItemGranted(boolean granted) { itemGranted = granted; }

    public boolean hasObtained(String itemId) { return obtained.contains(itemId); }
    /** 返回是不是第一次得到。 */
    public boolean markObtained(String itemId) { return obtained.put(itemId, Unit.INSTANCE); }
    /** 只用来查看和同步，记录请用 {@link #markObtained}。 */
    public TrackedMap<Unit> obtained() { return obtained; }

    public boolean isActivated(String tutorialId) { return activated.contains(tutorialId); }
    /** 返回是不是刚刚解锁。 */
    public boolean activate(String tutorialId) { return activated.put(tutorialId, Unit.INSTANCE); }
    /** 只用来查看和同步，解锁请用 {@link #activate}。 */
    public TrackedMap<Unit> activated() { return activated; }

    public void save(CompoundTag tag) {
        tag.putBoolean("tutorial_item_granted", itemGranted);
        tag.put("obtained", obtained.saveKeys());
        tag.put("activated_tutorials", activated.saveKeys());
    }

    public void load(CompoundTag tag) {
        for (Tag item : tag.getList("obtained", Tag.TAG_STRING)) markObtained(item.getAsString());
        for (Tag tutorial : tag.getList("activated_tutorials", Tag.TAG_STRING)) activate(tutorial.getAsString());
        // 有这个标记之前的存档：捡到过教程物品的就不再送一次。
        itemGranted = tag.contains("tutorial_item_granted")
                ? tag.getBoolean("tutorial_item_granted") : hasObtained("academy:tutorial");
    }
}
