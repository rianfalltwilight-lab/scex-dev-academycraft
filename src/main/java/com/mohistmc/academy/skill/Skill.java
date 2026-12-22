package com.mohistmc.academy.skill;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.data.SkillTuningData;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;

public class Skill {
    private final String id;
    private final AbilityCategory category;
    private final int level;
    private final SkillType type;
    private final List<Prerequisite> prerequisites;
    private final float baseCpCost;
    private final float baseOverload;
    private final double treeX;
    private final double treeY;
    private final SkillEffect effect;
    private final boolean course;
    private final Damage damage;

    private Skill(Builder builder) {
        this.id = builder.id;
        this.category = builder.category;
        this.level = builder.level;
        this.type = builder.type;
        this.prerequisites = List.copyOf(builder.prerequisites);
        this.baseCpCost = builder.baseCpCost;
        this.baseOverload = builder.baseOverload;
        this.treeX = builder.treeX;
        this.treeY = builder.treeY;
        this.course = builder.course;
        this.damage = builder.damage;
        this.effect = builder.effect == null ? null : builder.effect.get();
        if (type == SkillType.ACTIVE && effect == null)
            throw new IllegalStateException("Active AcademyCraft skill without behavior: " + id);
        if (effect != null && !effect.getId().equals(id))
            throw new IllegalStateException("Skill " + id + " uses the effect of " + effect.getId());
    }

    public String getId() {
        return id;
    }

    public AbilityCategory getCategory() {
        return category;
    }

    /** Unlock level; a datapack {@code level} override (academy_skills) wins. */
    public int getLevel() {
        var o = SkillTuningData.override(id);
        return o != null && o.level() != null ? o.level() : level;
    }

    public SkillType getType() {
        return type;
    }

    /** Prerequisites; a datapack {@code prerequisites} list replaces the built-in one. */
    public List<Prerequisite> getPrerequisites() {
        var o = SkillTuningData.override(id);
        return o != null && o.prerequisites() != null ? o.prerequisites() : prerequisites;
    }

    public float getBaseCpCost() {
        var o = SkillTuningData.override(id);
        return o != null && o.baseCp() != null ? o.baseCp() : baseCpCost;
    }

    public float getBaseOverload() {
        var o = SkillTuningData.override(id);
        return o != null && o.baseOverload() != null ? o.baseOverload() : baseOverload;
    }

    public boolean hasLegacyTreePosition() { return Double.isFinite(getTreeX()) && Double.isFinite(getTreeY()); }
    public double getTreeX() {
        var o = SkillTuningData.override(id);
        return o != null && o.treeX() != null ? o.treeX() : treeX;
    }
    public double getTreeY() {
        var o = SkillTuningData.override(id);
        return o != null && o.treeY() != null ? o.treeY() : treeY;
    }

    public SkillEffect getEffect() {
        return effect;
    }

    public boolean hasEffect() {
        return effect != null;
    }

    /** 每棵树都有的通用课程：id、名字和图标在各树之间共用。 */
    public boolean isCourse() {
        return course;
    }

    private String folder() {
        return course ? "generic" : category.id();
    }

    public String getTranslationKey() {
        return "item.academy.factor_" + folder() + "." + id;
    }

    public String getDescKey() {
        return getTranslationKey() + ".desc";
    }

    public ResourceLocation getIconLocation() {
        return ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "textures/abilities/" + folder() + "/skills/" + id + ".png");
    }

    /** 说明里显示的伤害，没写的技能返回 null。 */
    public Damage getDamage() {
        return damage;
    }

    /** 熟练度从 0 到满时的基础伤害，只用来显示；实际数值以效果类里的公式为准。 */
    public record Damage(float min, float max, boolean perHit) {
        public float at(float proficiency) { return min + (max - min) * Math.clamp(proficiency, 0, 1); }
    }

    public record Prerequisite(String skillId, float proficiencyRequired) {
        /** The requirement after the balance profile's {@code rules.prerequisite_proficiency_cap}. */
        public float effectiveProficiency() {
            return Math.min(proficiencyRequired,
                    com.mohistmc.academy.data.ProgressionData.prerequisiteProficiencyCap());
        }
    }

    public static class Builder {
        private final String id;
        private final AbilityCategory category;
        private final int level;
        private SkillType type = SkillType.ACTIVE;
        private final List<Prerequisite> prerequisites = new ArrayList<>();
        private float baseCpCost = 0;
        private float baseOverload = 0;
        private double treeX = Double.NaN;
        private double treeY = Double.NaN;
        private Supplier<? extends SkillEffect> effect;
        private boolean course;
        private Damage damage;

        public Builder(String id, AbilityCategory category, int level) {
            this.id = id;
            this.category = category;
            this.level = level;
        }

        public String id() { return id; }

        public AbilityCategory category() { return category; }

        /** 主动技能必须有，注册时才创建。 */
        public Builder effect(Supplier<? extends SkillEffect> effect) {
            this.effect = effect;
            return this;
        }

        /** 通用课程：被动，达到所在等级就能学。 */
        Builder course() {
            this.course = true;
            return type(SkillType.PASSIVE).anyLevelPrereq(level);
        }

        public Builder type(SkillType type) {
            this.type = type;
            return this;
        }

        public Builder prereq(String skillId, float proficiency) {
            this.prerequisites.add(new Prerequisite(skillId, proficiency));
            return this;
        }

        public Builder anyLevelPrereq(int level) {
            this.prerequisites.add(new Prerequisite("any_level_" + level, 0));
            return this;
        }

        public Builder cpCost(float cost) {
            this.baseCpCost = cost;
            return this;
        }

        public Builder overload(float overload) {
            this.baseOverload = overload;
            return this;
        }

        public Builder damage(float min, float max) {
            this.damage = new Damage(min, max, false);
            return this;
        }

        public Builder damagePerHit(float min, float max) {
            this.damage = new Damage(min, max, true);
            return this;
        }

        public Builder position(double x, double y) {
            this.treeX = x;
            this.treeY = y;
            return this;
        }

        public Skill build() {
            return new Skill(this);
        }
    }
}
