package com.mohistmc.academy.skill.passive;

import com.mohistmc.academy.skill.cast.SkillCasting;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.entity.LivingEntity;

/** 一次矢量偏移或矢量反射施法的状态。 */
public final class VecDefense {
    public enum Mode { DEVIATION, REFLECTION }

    /** As long as vanilla ignores an equal or weaker hit after an ordinary one. */
    public static final int FULL_REFLECTION_WINDOW_TICKS = 10;

    private record Origin(String type, UUID source) {}
    private record Reflected(float amount, long tick) {}

    private final Mode mode;
    private final Set<UUID> visited = new HashSet<>();
    private final Map<Origin, Reflected> reflected = new HashMap<>();

    public VecDefense(Mode mode) { this.mode = mode; }

    public Mode mode() { return mode; }

    public static boolean active(LivingEntity player, Mode mode) { return of(player, mode) != null; }

    /** 正在进行的这种防御；没有就是 null。 */
    static VecDefense of(LivingEntity player, Mode mode) {
        VecDefense defense = SkillCasting.state(player, VecDefense.class);
        return defense != null && defense.mode == mode ? defense : null;
    }

    /** 每个实体在一次施法里只处理一次。 */
    boolean visit(UUID entity) { return visited.add(entity); }

    /**
     * A fully reflected hit is canceled whole and leaves no hurt cooldown, so lava, fire or contact
     * damage returns every tick. True when this hit repeats one already paid for.
     */
    boolean repeatsFullReflection(String type, UUID source, float amount, long tick) {
        Reflected last = reflected.get(new Origin(type, source));
        return last != null && tick >= last.tick && tick - last.tick < FULL_REFLECTION_WINDOW_TICKS
                && amount <= last.amount;
    }

    void rememberFullReflection(String type, UUID source, float amount, long tick) {
        reflected.values().removeIf(last -> tick - last.tick >= FULL_REFLECTION_WINDOW_TICKS);
        reflected.put(new Origin(type, source), new Reflected(amount, tick));
    }
}
