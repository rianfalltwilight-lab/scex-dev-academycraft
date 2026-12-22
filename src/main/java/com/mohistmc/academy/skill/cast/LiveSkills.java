package com.mohistmc.academy.skill.cast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * 服务端所有正在生效的技能。整个模组只有这一张按使用者存的表，所以下线、死亡、换维度、重生、停服、
 * 过载、干扰只要在这里结束一次。每个使用者同一种（同一个类）最多一份。只在服务端线程使用。
 */
public final class LiveSkills {
    private static final class Owner {
        /** 从末地回来时玩家对象会换掉，每 tick 更新。 */
        LivingEntity entity;
        /** 增删时换成新数组，遍历中途改动是安全的，平时每 tick 也不产生垃圾。 */
        LiveSkill<?>[] skills;

        Owner(LivingEntity entity, LiveSkill<?> first) {
            this.entity = entity;
            this.skills = new LiveSkill<?>[]{first};
        }

        int indexOf(LiveSkill<?> skill) {
            for (int i = 0; i < skills.length; i++) if (skills[i] == skill) return i;
            return -1;
        }
    }

    private static final Map<UUID, Owner> OWNERS = new HashMap<>();

    private LiveSkills() {}

    /** 这个使用者身上某一种正在生效的技能；没有就是 null。 */
    public static <T extends LiveSkill<?>> T get(UUID owner, Class<T> type) {
        Owner entry = OWNERS.get(owner);
        if (entry != null) for (LiveSkill<?> skill : entry.skills) if (skill.getClass() == type) return type.cast(skill);
        return null;
    }

    public static <T extends LiveSkill<?>> T get(LivingEntity owner, Class<T> type) {
        return owner.level().isClientSide() ? null : get(owner.getUUID(), type);
    }

    /** 同一种技能已经在生效时，旧的先以 {@link EndReason#REPLACED} 结束。 */
    public static <E extends LivingEntity> void start(E owner, LiveSkill<? super E> skill) {
        LiveSkill<?> previous = get(owner.getUUID(), skill.getClass());
        if (previous != null) end(owner, previous, EndReason.REPLACED);
        Owner entry = OWNERS.get(owner.getUUID());
        if (entry == null) {
            OWNERS.put(owner.getUUID(), new Owner(owner, skill));
            return;
        }
        entry.entity = owner;
        entry.skills = Arrays.copyOf(entry.skills, entry.skills.length + 1);
        entry.skills[entry.skills.length - 1] = skill;
    }

    /** 还在生效吗。伤害之类的回调可能已经把它结束了。 */
    public static boolean contains(LivingEntity owner, LiveSkill<?> skill) {
        Owner entry = OWNERS.get(owner.getUUID());
        return entry != null && entry.indexOf(skill) >= 0;
    }

    /** 只移出，不收尾；技能要自己走完最后一步时用。 */
    public static boolean remove(LivingEntity owner, LiveSkill<?> skill) {
        Owner entry = OWNERS.get(owner.getUUID());
        int index = entry == null ? -1 : entry.indexOf(skill);
        if (index < 0) return false;
        if (entry.skills.length == 1) {
            OWNERS.remove(owner.getUUID());
            entry.skills = new LiveSkill<?>[0];
            return true;
        }
        var rest = new LiveSkill<?>[entry.skills.length - 1];
        System.arraycopy(entry.skills, 0, rest, 0, index);
        System.arraycopy(entry.skills, index + 1, rest, index, rest.length - index);
        entry.skills = rest;
        return true;
    }

    /** 先移出再收尾，保证收尾只跑一次。 */
    @SuppressWarnings("unchecked")
    public static boolean end(LivingEntity owner, LiveSkill<?> skill, EndReason reason) {
        if (!remove(owner, skill)) return false;
        ((LiveSkill<LivingEntity>) skill).end(owner, reason);
        return true;
    }

    /** 结束这一种技能；没在生效时返回 false。 */
    public static boolean end(LivingEntity owner, Class<? extends LiveSkill<?>> type, EndReason reason) {
        LiveSkill<?> skill = get(owner.getUUID(), type);
        return skill != null && end(owner, skill, reason);
    }

    /** 结束所有会因为这个原因停下的技能；返回有没有结束任何一个。 */
    public static boolean endAll(LivingEntity owner, EndReason reason) {
        Owner entry = OWNERS.get(owner.getUUID());
        if (entry == null) return false;
        boolean ended = false;
        for (LiveSkill<?> skill : entry.skills) if (skill.endsOn(reason)) ended |= end(owner, skill, reason);
        return ended;
    }

    @SuppressWarnings("unchecked")
    public static void tick(LivingEntity owner) {
        Owner entry = OWNERS.get(owner.getUUID());
        if (entry == null) return;
        entry.entity = owner;
        for (LiveSkill<?> skill : entry.skills)
            if (entry.indexOf(skill) >= 0 && !((LiveSkill<LivingEntity>) skill).tick(owner))
                end(owner, skill, EndReason.FINISHED);
    }

    /** 玩家由自己的 tick 事件推动，这里只管其余生物。 */
    static void tickMobs() {
        if (OWNERS.isEmpty()) return;
        for (LivingEntity owner : owners()) if (!(owner instanceof ServerPlayer)) tick(owner);
    }

    /** 怪物离开世界。过传送门时新旧两个实体共用 UUID，所以要认准是哪一个。 */
    static void left(LivingEntity owner) {
        Owner entry = OWNERS.get(owner.getUUID());
        if (entry != null && entry.entity == owner) endAll(owner, EndReason.LEFT);
    }

    /** 停服：趁玩家和世界还在，把所有技能收尾。 */
    static void stopAll() {
        for (LivingEntity owner : owners()) endAll(owner, EndReason.SERVER_STOP);
        OWNERS.clear();
    }

    private static List<LivingEntity> owners() {
        var owners = new ArrayList<LivingEntity>(OWNERS.size());
        for (Owner entry : OWNERS.values()) owners.add(entry.entity);
        return owners;
    }
}
