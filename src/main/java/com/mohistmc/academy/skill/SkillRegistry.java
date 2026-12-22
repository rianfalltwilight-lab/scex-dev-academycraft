package com.mohistmc.academy.skill;

import com.mohistmc.academy.AcademyCraft;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * 技能的查询入口。技能本身登记在注册表 {@link #KEY} 里（自带的见 {@link AcademySkills}），
 * 别的模组可以用 {@code DeferredRegister.create(SkillRegistry.KEY, "模组名")} 加自己的技能，
 * 客户端也要装，否则进不了服。
 *
 * <p>存档、命令、网络包和数据包认的都是 {@link Skill#getId()}，不是注册名，所以普通技能的 id 不能重复。
 */
public final class SkillRegistry {
    public static final ResourceKey<Registry<Skill>> KEY = ResourceKey.createRegistryKey(
            ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "skill"));

    /** 注册表冻结时一次建好，之后只读。 */
    private static volatile Index index = new Index(Map.of(), List.of(), Map.of(), Map.of(), Map.of());

    private SkillRegistry() {}

    /**
     * @param byId    三门通用课程各树一份，这里留最后一棵树的
     * @param numbers id 对应的注册表编号；进服时会按服务端的重建，所以两端一致
     */
    private record Index(Map<String, Skill> byId, List<Skill> all, Map<AbilityCategory, List<Skill>> trees,
                         Map<String, Integer> numbers, Map<Integer, String> names) {}

    static void index(Registry<Skill> registry) {
        Map<String, Skill> byId = new LinkedHashMap<>();
        Map<AbilityCategory, List<Skill>> trees = new HashMap<>();
        Map<String, Integer> numbers = new HashMap<>();
        Map<Integer, String> names = new HashMap<>();
        for (Skill skill : registry) {
            Skill other = byId.put(skill.getId(), skill);
            if (other != null && !(other.isCourse() && skill.isCourse()))
                throw new IllegalStateException("Duplicate AcademyCraft skill id: " + skill.getId());
            numbers.put(skill.getId(), registry.getId(skill));
            names.put(registry.getId(skill), skill.getId());
            trees.computeIfAbsent(skill.getCategory(), key -> new ArrayList<>()).add(skill);
        }
        trees.replaceAll((category, skills) -> List.copyOf(skills));
        index = new Index(byId, List.copyOf(byId.values()), trees, numbers, names);
    }

    /**
     * 只适合 id 唯一的技能。通用课程在每棵树里都有，凡是和学习、权限有关的判断都要用
     * {@link #getSkill(AbilityCategory, String)}。
     */
    public static Skill getSkill(String id) {
        return index.byId.get(id);
    }

    public static Skill getSkill(AbilityCategory category, String id) {
        Skill skill = getSkill(id);
        if (skill == null || skill.getCategory().equals(category)) return skill;
        for (Skill node : getSkillsByCategory(category)) if (node.getId().equals(id)) return node;
        return null;
    }

    public static SkillEffect getEffect(String id) {
        Skill skill = getSkill(id);
        return skill == null ? null : skill.getEffect();
    }

    /** 技能在注册表里的编号，网络包用；没有这个技能时是 -1。 */
    public static int numberOf(String id) {
        return index.numbers.getOrDefault(id, -1);
    }

    public static @Nullable String nameOf(int number) {
        return index.names.get(number);
    }

    /** 一棵树的全部节点，按注册顺序，只读。 */
    public static List<Skill> getSkillsByCategory(AbilityCategory category) {
        return index.trees.getOrDefault(category, List.of());
    }

    /** 每个 id 一个，通用课程不重复，只读。 */
    public static List<Skill> getAllSkills() {
        return index.all;
    }

    public static List<Skill> getSkillsByLevel(AbilityCategory category, int level) {
        List<Skill> found = new ArrayList<>();
        for (Skill skill : getSkillsByCategory(category)) if (skill.getLevel() == level) found.add(skill);
        return found;
    }
}
