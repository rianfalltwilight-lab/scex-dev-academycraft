package com.mohistmc.academy.skill.cast;

import com.mohistmc.academy.skill.AbilityInterferenceService;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.Skill;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** 玩家施法的入口：网络包只做解析和准入检查，剩下的都交给这里。一个玩家同一时间只有一次施法。 */
public final class SkillCasting {
    private SkillCasting() {}

    public static SkillCast<?> current(UUID player) { return LiveSkills.get(player, SkillCast.class); }

    public static boolean isCasting(UUID player) { return current(player) != null; }

    /** 正在进行的施法里，技能存的这种状态；没有就是 null。 */
    public static <S> S state(LivingEntity player, Class<S> type) {
        SkillCast<?> cast = player.level().isClientSide() ? null : current(player.getUUID());
        return cast != null && type.isInstance(cast.state()) ? type.cast(cast.state()) : null;
    }

    /** 准入检查都过了之后开始施法；技能自己拒绝时返回 false，什么都不会留下。 */
    public static boolean begin(ServerPlayer player, int slot, Skill skill, long generation) {
        SkillCast<?> cast = SkillCast.of(player, skill, (ChargingSkillEffect<?>) skill.getEffect(), slot, generation);
        LiveSkills.start(player, cast);
        if (!cast.start()) {
            LiveSkills.remove(player, cast);
            return false;
        }
        PlayerAbilityData data = cast.data();
        cast.sync(0, cast.effect().getMaxChargeTicks(data));
        data.syncTo(player);
        return true;
    }

    /** 客户端收到了开始的确认。 */
    public static void acknowledge(ServerPlayer player, long epoch, long generation) {
        SkillCast<?> cast = current(player.getUUID());
        if (cast != null && cast.epoch() == epoch && cast.generation() == generation) cast.acknowledge();
    }

    /** 松键，或者开关类技能再按一次。 */
    public static void keyUp(ServerPlayer player, int slot, String skillId, long epoch, float releaseValue) {
        SkillCast<?> cast = find(player, slot, skillId, epoch);
        if (cast == null) return;
        PlayerAbilityData data = player.getData(AcademyAttachments.PLAYER_ABILITY);
        if (AbilityInterferenceService.isInterfered(player)) {
            LiveSkills.end(player, cast, EndReason.INTERFERED);
            data.syncTo(player);
            AbilityInterferenceService.notifyBlocked(player);
            return;
        }
        if (!cast.allowed(data)) {
            LiveSkills.end(player, cast, EndReason.CANCELLED);
            return;
        }
        if (!cast.effect().releasesOnKeyUp()) {
            // ThunderClap's 1.0.7 key-up listener terminated the context. Only its
            // server tick (full charge or the 40-tick resource edge) invoked MSG_END.
            LiveSkills.end(player, cast, EndReason.CANCELLED);
        } else {
            // 先让客户端收起蓄力条，再放技能。
            cast.notifyEnded();
            cast.releaseValue(releaseValue);
            cast.settle();
        }
        data.syncTo(player);
    }

    /** 客户端主动取消，例如打开了界面；不会放出技能。 */
    public static void cancel(ServerPlayer player, int slot, String skillId, long epoch) {
        SkillCast<?> cast = find(player, slot, skillId, epoch);
        if (cast == null) return;
        LiveSkills.end(player, cast, EndReason.CANCELLED);
        cast.data().syncTo(player);
    }

    private static SkillCast<?> find(ServerPlayer player, int slot, String skillId, long epoch) {
        SkillCast<?> cast = current(player.getUUID());
        return cast != null && cast.slot() == slot && cast.epoch() == epoch && cast.skillId().equals(skillId) ? cast : null;
    }
}
