package com.mohistmc.academy.client;

import com.mohistmc.academy.client.skill.ClientSkills;
import com.mohistmc.academy.client.sound.ClientSoundUtils;
import com.mohistmc.academy.network.ChargingAckPacket;
import com.mohistmc.academy.network.ChargingCancelPacket;
import com.mohistmc.academy.network.ChargingHandshake;
import com.mohistmc.academy.network.SkillKeyDownPacket;
import com.mohistmc.academy.network.SkillKeyUpPacket;
import com.mohistmc.academy.network.UseSkillPacket;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.ScrollRange;
import com.mohistmc.academy.skill.Skill;
import com.mohistmc.academy.skill.SkillEffect;
import com.mohistmc.academy.skill.SkillInput;
import com.mohistmc.academy.world.AcademySounds;
import java.util.ArrayDeque;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.network.PacketDistributor;

/** 一个技能键位：按键边沿，以及从这个键位发起、还没结束的那次施法的握手状态。 */
final class SkillKeySlot {
    private static final int MAX_FORGOTTEN = 16;

    /** 已经请求、还没结束的一次施法。技能的授权始终在服务端，这里只决定发什么包。 */
    private static final class Cast {
        final String skillId;
        final ChargingSkillEffect effect;
        final long generation;
        /** 服务端的会话编号；收到确认之前是 0。 */
        long epoch;
        int requestTicks;
        /** 确认之前就松了键，等确认到了再发松键包。 */
        boolean releasePending;
        /** 确认迟迟不来；如果后来又到了，立刻取消。 */
        boolean tombstone;
        boolean cancelPending;
        /** 滚轮选中的数值；技能不用滚轮时是 NaN。 */
        float scroll;

        Cast(String skillId, ChargingSkillEffect effect, long generation, float scroll) {
            this.skillId = skillId;
            this.effect = effect;
            this.generation = generation;
            this.scroll = scroll;
        }

        boolean toggled() { return effect.input() == SkillInput.TOGGLE; }
    }

    private record Forgotten(long generation, String skillId) {}

    final int index;
    final KeyMapping key;
    private boolean wasDown;
    // Set by a real release event since the last tick. A click while the key stays down is only a
    // new press when one happened: holding a keyboard key also yields clicks through OS auto-repeat.
    private boolean releasedSinceTick;
    private Cast cast;
    /** 不等了的请求；服务端晚到的确认要马上回一个取消，否则那边会一直蓄着。 */
    private final ArrayDeque<Forgotten> forgotten = new ArrayDeque<>();

    SkillKeySlot(int index, KeyMapping key) {
        this.index = index;
        this.key = key;
    }

    boolean held() { return cast != null; }

    /** 正在施法，且没有在等超时。 */
    boolean busy() { return cast != null && !cast.tombstone; }

    boolean holding() { return busy() && !cast.toggled(); }

    void keyReleased() { releasedSinceTick = true; }

    /** 只清本地状态，不发包：连接可能已经关闭。 */
    void resetSession() {
        cast = null;
        forgotten.clear();
        syncKey();
    }

    private void syncKey() {
        wasDown = key.isDown();
        releasedSinceTick = false;
    }

    /** 开着界面或窗口失去焦点：丢掉排队的点击。 */
    void ignoreInput() {
        while (key.consumeClick()) { /* drain */ }
        syncKey();
    }

    void cancelForScreen() {
        // Preserve active toggle defenses/flight (e.g. Vector Deviation/Reflection, Storm Wing, Paper Drill)
        // when opening a screen, matching 1.12.2 behavior.
        if (cast == null || cast.toggled()) return;
        if (cast.epoch == 0) { forget(); return; }
        cast.cancelPending = true;
        cast.releasePending = false;
        cast.tombstone = true;
        PacketDistributor.sendToServer(new ChargingCancelPacket(index, cast.skillId, cast.epoch));
    }

    void tick(Minecraft mc, PlayerAbilityData data) {
        boolean down = key.isDown(), clicked = false;
        while (key.consumeClick()) clicked = true;
        KeyEdge edge = KeyEdge.of(wasDown, down, clicked, releasedSinceTick);
        releasedSinceTick = false;
        if (edge.rePressed()) releaseHeld();
        if (edge.pressed()) press(mc, data, edge.tapped());
        if (!down && wasDown) releaseHeld();
        wasDown = down;

        // A dropped ack/NACK must not latch a slot forever. Two seconds is well above normal
        // packet latency while still giving deterministic recovery after disconnect/race loss.
        if (cast == null || cast.epoch != 0) return;
        cast.requestTicks++;
        if (!cast.tombstone && ChargingHandshake.shouldTombstone(true, 0, cast.requestTicks)) {
            // Do not forget request identity: an accepted ACK may have crossed this timeout.
            // It will be answered immediately with the server epoch, closing the session.
            cast.tombstone = true;
            cast.releasePending = true;
        } else if (ChargingHandshake.shouldExpireTombstone(true, cast.tombstone, 0, cast.requestTicks)) {
            forget();
        }
    }

    private void press(Minecraft mc, PlayerAbilityData data, boolean tapped) {
        if (cast != null && cast.tombstone && cast.epoch == 0) forget();
        // Inactive ability delegates do not own the key in 1.0.7; mouse 1/2 must remain
        // ordinary mining/use without chat spam.
        if (!data.isAbilityActive()) return;
        String skillId = data.getCurrentPreset().getSlot(index);
        if (skillId == null) {
            mc.player.displayClientMessage(Component.translatable("message.academy.skill.slot_empty", index + 1)
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        Skill skill = data.getSlotSkill(data.getCurrentPresetIndex(), index);
        if (skill == null || !SkillInputClientState.ready()) {
            mc.player.displayClientMessage(Component.translatable("message.academy.skill.unavailable")
                    .withStyle(ChatFormatting.RED), true);
            deny(.4f);
            return;
        }
        // The server owns CP, overload, cooldown and contextual preflight. Rejecting on the client
        // made a briefly stale sync snapshot swallow a valid key press without the server ever seeing
        // it. Only route here and let UseSkill/SkillKeyDown return the verdict.
        SkillEffect effect = skill.getEffect();
        switch (effect == null ? SkillInput.PRESS : effect.input()) {
            case PRESS -> PacketDistributor.sendToServer(new UseSkillPacket(index, SkillInputClientState.next()));
            case CLIENT -> ClientSkills.get(skillId).press(mc);
            case HOLD, TOGGLE -> {
                if (cast != null) {
                    // Releasing the first press of a toggle does nothing; pressing it again ends the cast.
                    if (cast.toggled()) release();
                } else if (KeyInputHandler.isCasting()) {
                    deny(.35f);
                } else {
                    begin(data, skillId, (ChargingSkillEffect) effect, tapped);
                }
            }
        }
    }

    private void begin(PlayerAbilityData data, String skillId, ChargingSkillEffect effect, boolean tapped) {
        var token = SkillInputClientState.next();
        ScrollRange scroll = effect.scrollRange(data);
        cast = new Cast(skillId, effect, token.sequence(), scroll == null ? Float.NaN : scroll.maximum());
        cast.releasePending = tapped && !cast.toggled();
        PacketDistributor.sendToServer(new SkillKeyDownPacket(index, token));
    }

    private void releaseHeld() {
        if (cast != null && !cast.toggled()) release();
    }

    private void release() {
        if (cast.epoch == 0) cast.releasePending = true;
        else PacketDistributor.sendToServer(new SkillKeyUpPacket(index, cast.skillId, cast.epoch, cast.scroll));
    }

    /** 放弃一个还没得到确认的请求，但记住它。 */
    private void forget() {
        while (forgotten.size() >= MAX_FORGOTTEN) forgotten.pollFirst();
        forgotten.addLast(new Forgotten(cast.generation, cast.skillId));
        cast = null;
    }

    /**
     * Accepts only the server-created session identity; delayed acks can safely flush an early key release.
     *
     * @return 这次同步属于当前施法，蓄力条应该跟着更新
     */
    boolean accept(String skillId, long epoch, long generation, boolean accepted, int ticks) {
        var action = cast == null ? ChargingHandshake.AckAction.IGNORE : ChargingHandshake.ack(true, cast.tombstone,
                cast.generation, cast.skillId, generation, skillId, accepted, epoch);
        if (action == ChargingHandshake.AckAction.IGNORE) {
            if (accepted && epoch != 0 && forgotten.remove(new Forgotten(generation, skillId))) {
                PacketDistributor.sendToServer(new ChargingAckPacket(epoch, generation));
                PacketDistributor.sendToServer(new ChargingCancelPacket(index, skillId, epoch));
            }
            return false;
        }
        if (action == ChargingHandshake.AckAction.CLEAR) { cast = null; return true; }
        if (cast.epoch != 0 && cast.epoch != epoch) return false;
        if (ticks < 0) { cast = null; return true; }

        boolean cancel = cast.cancelPending || action == ChargingHandshake.AckAction.ACK_AND_CANCEL;
        if (cast.epoch == 0 || cancel) PacketDistributor.sendToServer(new ChargingAckPacket(epoch, generation));
        cast.epoch = epoch;
        cast.requestTicks = 0;
        // Keep the cast until the server's terminal state packet arrives.
        boolean release = cast.releasePending;
        cast.releasePending = false;
        if (cancel) {
            cast.cancelPending = false;
            PacketDistributor.sendToServer(new ChargingCancelPacket(index, skillId, epoch));
            return false;
        }
        if (release) release();
        return true;
    }

    /** 能力数据同步后，施法和预设、已学技能对不上就放弃。返回放弃的技能 id，没有就是 null。 */
    String reconcile(PlayerAbilityData data, boolean abilityActive) {
        if (cast == null) return null;
        String skillId = cast.skillId;
        if (abilityActive && skillId.equals(data.getCurrentPreset().getSlot(index)) && data.hasLearnedSkill(skillId))
            return null;
        if (cast.epoch == 0) forget();
        else cast = null;
        return skillId;
    }

    /** 当前施法能用滚轮调的范围；没有就是 null。 */
    ScrollRange scrollRange(PlayerAbilityData data) { return cast == null ? null : cast.effect.scrollRange(data); }

    float scroll() { return cast == null ? Float.NaN : cast.scroll; }

    /** The legacy UI changes only if the complete wheel step remains in range. */
    void scrollBy(float step, ScrollRange range) {
        float next = cast.scroll + step;
        if (next >= range.minimum() && next <= range.maximum()) cast.scroll = next;
    }

    private static void deny(float volume) {
        ClientSoundUtils.playClient(AcademySounds.ABILITY_DENY, SoundSource.MASTER, volume, 1.0f);
    }
}
