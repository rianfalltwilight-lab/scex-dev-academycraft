package com.mohistmc.academy.skill.ability.electromaster;

import com.mohistmc.academy.config.DynamicSkillRules;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.SkillEffect;
import com.mohistmc.academy.network.MineDetectResultPacket;
import com.mohistmc.academy.network.SafePayloadSender;
import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.LiveSkill;
import com.mohistmc.academy.skill.cast.LiveSkills;
import com.mohistmc.academy.world.AcademySounds;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

import static com.mohistmc.academy.utils.MathUtils.lerpf;

/** 矿物探测 —— 致盲玩家，高亮显示周围矿物位置 */
public class MineDetectEffect implements SkillEffect {

    private static final int BLIND_TIME = 100;
    private static final int SCAN_INTERVAL = 5;

    /** 致盲期间每 5 tick 重扫一次，矿物有变化才重发。 */
    private static final class Scan implements LiveSkill<ServerPlayer> {
        private final float range;
        private final boolean advanced;
        private final long expiresAt;
        private long nextScanAt;
        private List<MineDetectResultPacket.Entry> lastResults;

        private Scan(float range, boolean advanced, long now, List<MineDetectResultPacket.Entry> results) {
            this.range = range;
            this.advanced = advanced;
            this.expiresAt = now + BLIND_TIME;
            this.nextScanAt = now + SCAN_INTERVAL;
            this.lastResults = results;
        }

        @Override
        public boolean tick(ServerPlayer player) {
            long now = player.serverLevel().getGameTime();
            if (now >= expiresAt) return false;
            if (now < nextScanAt) return true;
            List<MineDetectResultPacket.Entry> results = OreScanner.scan(player, range, advanced);
            if (!results.equals(lastResults)) sendSnapshot(player, range, results);
            lastResults = results;
            nextScanAt = now + SCAN_INTERVAL;
            return true;
        }

        @Override
        public void end(ServerPlayer player, EndReason reason) {
            if (reason != EndReason.REPLACED && (!reason.lifecycle() || reason == EndReason.DEATH))
                sendSnapshot(player, 0, List.of());
        }
    }

    @Override
    public String getId() {
        return "mine_detect";
    }

    @Override public boolean appliesBaseResourceCost() { return false; }
    @Override public boolean grantsActivationProficiency() { return false; }

    @Override
    public boolean canActivate(ServerPlayer player, PlayerAbilityData data) {
        float exp = data.getProficiency(getId());
        return DynamicSkillRules.canPay(data, getId(), lerpf(1500, 1000, exp), lerpf(200, 180, exp));
    }

    @Override
    public void execute(ServerPlayer player, PlayerAbilityData data) {
        float proficiency = data.getProficiency(getId());
        float cp = lerpf(1500, 1000, proficiency);
        float overload = lerpf(200, 180, proficiency);
        if (!DynamicSkillRules.tryPay(data,getId(),cp,overload)) return;
        float range = ElectromasterRules.mineDetectRange(proficiency);
        boolean advanced = proficiency > 0.5f && data.getPlayerLevel() >= 4;

        player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, BLIND_TIME, 0));

        ServerLevel level = player.serverLevel();
        AcademySounds.playSound(level, player.getX(), player.getY(), player.getZ(),
                AcademySounds.EM_MINEDETECT, SoundSource.PLAYERS, 0.5f, 1.0f);

        List<MineDetectResultPacket.Entry> results = OreScanner.scan(player, range, advanced);
        sendSnapshot(player, range, results);
        LiveSkills.start(player, new Scan(range, advanced, level.getGameTime(), results));
        if (!data.isDevMode()) DynamicSkillRules.addExp(player,data, getId(), 0.008f);
    }

    private static void sendSnapshot(ServerPlayer player,float range,List<MineDetectResultPacket.Entry> results){
        SafePayloadSender.send(player, new MineDetectResultPacket(results, range));
    }

    @Override
    public int getCooldownTicks(float proficiency) {
        return (int) lerpf(900, 400, proficiency);
    }
}
