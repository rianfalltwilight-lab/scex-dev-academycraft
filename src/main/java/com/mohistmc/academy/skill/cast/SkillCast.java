package com.mohistmc.academy.skill.cast;

import com.mohistmc.academy.advancement.LegacyAdvancementBridge;
import com.mohistmc.academy.network.ChargingHandshake;
import com.mohistmc.academy.network.SafePayloadSender;
import com.mohistmc.academy.network.SyncChargingStatePacket;
import com.mohistmc.academy.skill.AbilityMutationService;
import com.mohistmc.academy.skill.AcademyAttachments;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.ChargingSkillEffect.TickResult;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.Skill;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.server.level.ServerPlayer;

/**
 * 玩家的一次施法，从按下键到结束。技能需要记的东西放在 {@link #state}，随这个对象一起消失，
 * 所以技能类本身没有状态，也不用自己清理。
 */
public final class SkillCast<S> implements LiveSkill<ServerPlayer> {
    private static final int SYNC_INTERVAL_TICKS = 5;

    private ServerPlayer player;
    private final Skill skill;
    private final ChargingSkillEffect<S> effect;
    private final int slot;
    private final long epoch;
    private final long generation;
    private final long startedAt;
    private boolean acknowledged;
    private int ticks;
    private float releaseValue = Float.NaN;
    private float overloadFloor;
    private S state;

    private SkillCast(ServerPlayer player, Skill skill, ChargingSkillEffect<S> effect, int slot, long generation) {
        this.player = player;
        this.skill = skill;
        this.effect = effect;
        this.slot = slot;
        this.generation = generation;
        this.startedAt = player.serverLevel().getGameTime();
        long id;
        do id = ThreadLocalRandom.current().nextLong(); while (id == 0);
        this.epoch = id;
    }

    static <S> SkillCast<S> of(ServerPlayer player, Skill skill, ChargingSkillEffect<S> effect, int slot, long generation) {
        return new SkillCast<>(player, skill, effect, slot, generation);
    }

    public ServerPlayer player() { return player; }
    public PlayerAbilityData data() { return player.getData(AcademyAttachments.PLAYER_ABILITY); }
    public Skill skill() { return skill; }
    public String skillId() { return skill.getId(); }
    public ChargingSkillEffect<S> effect() { return effect; }
    public float proficiency() { return data().getProficiency(skill.getId()); }
    public int slot() { return slot; }
    /** 服务端给这次施法的编号；客户端发来的松键、取消都要对上它。 */
    public long epoch() { return epoch; }
    /** 客户端按键的序号。 */
    public long generation() { return generation; }
    public boolean acknowledged() { return acknowledged; }
    /** 客户端确认之后才开始计时。 */
    public int ticks() { return ticks; }
    /** 松键时客户端带来的数值（滚轮），没有就是 NaN；技能要自己限制范围。 */
    public float releaseValue() { return releaseValue; }

    /** 技能自己存的东西。 */
    public S state() { return state; }
    public void state(S state) { this.state = state; }

    /** 从现在起，施法期间过载不会低于当前值（1.0.7 的 overloadKeep）。 */
    public void holdOverload() { overloadFloor = data().getCurrentOverload(); }

    void acknowledge() { acknowledged = true; }
    void ticks(int ticks) { this.ticks = ticks; }
    void releaseValue(float value) { this.releaseValue = value; }

    /** 能力、等级和键位还和开始时一样。 */
    boolean allowed(PlayerAbilityData data) {
        Skill current = data.getSlotSkill(data.getCurrentPresetIndex(), slot);
        return current != null && current.getId().equals(skill.getId()) && data.isAbilityActive()
                && data.hasLearnedSkill(skill.getId()) && (data.isDevMode() || data.getPlayerLevel() >= skill.getLevel());
    }

    boolean start() { return effect.start(this); }

    TickResult step() {
        PlayerAbilityData data = data();
        if (!data.isDevMode() && data.getCurrentOverload() < overloadFloor) data.setCurrentOverload(overloadFloor);
        return effect.tick(this);
    }

    @Override
    public boolean tick(ServerPlayer player) {
        this.player = player;
        PlayerAbilityData data = data();
        if (ChargingHandshake.serverStartExpired(acknowledged, startedAt, player.serverLevel().getGameTime())
                || !allowed(data)) {
            LiveSkills.end(player, this, EndReason.CANCELLED);
            return true;
        }
        if (!acknowledged) return true;
        ticks++;
        if (ticks % SYNC_INTERVAL_TICKS == 0) sync(ticks, effect.getMaxChargeTicks(data));

        TickResult result = step();
        if (result == TickResult.CONTINUE && ticks >= Math.max(1, effect.getSessionTimeoutTicks(data)))
            result = effect.getSessionTimeoutResult();
        // 这一步里的伤害可能已经让玩家死亡或换了维度，施法早就结束了。
        if (result == TickResult.CONTINUE || !LiveSkills.contains(player, this)) return true;
        if (result == TickResult.RELEASE) {
            settle();
            notifyEnded();
        } else {
            LiveSkills.end(player, this, EndReason.RESOURCE);
        }
        data.syncTo(player);
        return true;
    }

    /**
     * 放出技能，没放出来就当作取消。先从表里拿掉，所以释放过程中的死亡、换维度不会再中断它一次。
     * 动态消耗由技能自己结算，注册表里的占位数值不能否决一次已经付过钱的施法。
     */
    void settle() {
        LiveSkills.remove(player, this);
        PlayerAbilityData data = data();
        float proficiency = data.getProficiency(skill.getId());
        if (ticks < effect.getMinChargeTicks(data) || !effect.canRelease(this) || !effect.release(this)) {
            effect.abort(this, EndReason.CANCELLED);
            return;
        }
        LegacyAdvancementBridge.used(player, skill);
        if (effect.grantsActivationProficiency())
            AbilityMutationService.addSkillExp(player, data, skill.getId(), .002f);
        if (!data.isDevMode() && effect.shouldApplyCooldownAfterRelease(this))
            data.setCooldown(skill.getId(), effect.getCooldownTicks(proficiency, ticks));
    }

    @Override
    public void end(ServerPlayer player, EndReason reason) {
        this.player = player;
        effect.abort(this, reason);
        if (reason != EndReason.LOGOUT && reason != EndReason.SERVER_STOP) notifyEnded();
    }

    @Override public boolean endsOn(EndReason reason) { return true; }

    void notifyEnded() { sync(-1, 0); }

    void sync(int ticks, int maxTicks) {
        SafePayloadSender.send(player, new SyncChargingStatePacket(ticks, maxTicks, slot, skill.getId(), epoch, generation, true));
    }
}
