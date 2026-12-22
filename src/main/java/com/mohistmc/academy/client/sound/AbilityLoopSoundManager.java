package com.mohistmc.academy.client.sound;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.client.ChargingHudOverlay;
import com.mohistmc.academy.config.ACConfig;
import com.mohistmc.academy.entity.StormWingVisualEntity;
import com.mohistmc.academy.skill.ChargeSound;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.SkillRegistry;
import com.mohistmc.academy.world.AcademySounds;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Owns legacy follow-player loops so cancellation never leaves stacked sounds behind. */
@EventBusSubscriber(modid = AcademyCraft.MODID, value = Dist.CLIENT)
public final class AbilityLoopSoundManager {
    /** 正在播放的施法音效；同一时间只有一次施法。 */
    private static FollowPlayerLoop casting;
    private static ChargeSound castingSound;
    private static final Map<Integer, FollowEntityLoop> STORM_WING = new HashMap<>();
    private AbilityLoopSoundManager() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        syncCasting(mc);
        syncStormWingEntities(mc);
    }

    public static void resetClientSession() {
        stopCasting(Minecraft.getInstance());
        STORM_WING.values().forEach(sound -> Minecraft.getInstance().getSoundManager().stop(sound));
        STORM_WING.clear();
    }

    /** 播放当前技能声明的 {@link ChargeSound}；施法结束、换技能、死亡或关闭音效时停掉。 */
    private static void syncCasting(Minecraft mc) {
        String skill = ChargingHudOverlay.currentSkill();
        ChargeSound wanted = ACConfig.Client.enableSkillSounds() && mc.player != null && mc.player.isAlive()
                && SkillRegistry.getEffect(skill) instanceof ChargingSkillEffect effect ? effect.chargeSound() : null;
        if (!java.util.Objects.equals(wanted, castingSound)) stopCasting(mc);
        if (wanted == null) return;
        // 循环音效中途被停掉要补上；只播一遍的放完就算了。
        if (casting != null && !(wanted.looping() && casting.isStopped())) return;
        castingSound = wanted;
        casting = new FollowPlayerLoop(wanted.sound().value(), mc.player, wanted.volume(), 1f, wanted.looping(),
                () -> wanted == castingSound && !ChargingHudOverlay.currentSkill().isEmpty());
        mc.getSoundManager().play(casting);
    }

    private static void stopCasting(Minecraft mc) {
        if (casting != null) mc.getSoundManager().stop(casting);
        casting = null;
        castingSound = null;
    }

    private static void syncStormWingEntities(Minecraft mc) {
        if (!ACConfig.Client.enableSkillSounds() || mc.player == null || mc.level == null) {
            STORM_WING.values().forEach(sound -> mc.getSoundManager().stop(sound));
            STORM_WING.clear();
            return;
        }
        // Avoid scanning a 128x128x128 entity volume every single tick when no Storm Wing is active nearby.
        if (STORM_WING.isEmpty() && (mc.player.tickCount & 3) != 0) return;
        Set<Integer> seen = new HashSet<>();
        for (StormWingVisualEntity entity : mc.level.getEntitiesOfClass(StormWingVisualEntity.class,
                mc.player.getBoundingBox().inflate(64), candidate -> !candidate.isTerminating())) {
            seen.add(entity.getId());
            FollowEntityLoop current = STORM_WING.get(entity.getId());
            if (current == null || current.isStopped()) {
                current = new FollowEntityLoop(AcademySounds.VM_STORM_WING.value(), entity, 1f);
                STORM_WING.put(entity.getId(), current);
                mc.getSoundManager().play(current);
            }
        }
        STORM_WING.entrySet().removeIf(entry -> {
            if (seen.contains(entry.getKey())) return false;
            mc.getSoundManager().stop(entry.getValue());
            return true;
        });
    }

    private static final class FollowPlayerLoop extends AbstractTickableSoundInstance {
        private final LocalPlayer player;
        private final java.util.function.BooleanSupplier alive;

        FollowPlayerLoop(SoundEvent sound, LocalPlayer player, float volume, float pitch,
                         boolean looping, java.util.function.BooleanSupplier alive) {
            super(sound, SoundSource.PLAYERS, RandomSource.create());
            this.player = player;
            this.alive = alive;
            this.volume = volume;
            this.pitch = pitch;
            this.looping = looping;
            this.delay = 0;
            this.attenuation = Attenuation.LINEAR;
            updatePosition();
        }

        @Override public void tick() {
            if (!player.isAlive() || player.isRemoved() || !alive.getAsBoolean()) { stop(); return; }
            updatePosition();
        }

        private void updatePosition() { x = player.getX(); y = player.getY(); z = player.getZ(); }
    }

    private static final class FollowEntityLoop extends AbstractTickableSoundInstance {
        private final StormWingVisualEntity entity;

        FollowEntityLoop(SoundEvent sound, StormWingVisualEntity entity, float volume) {
            super(sound, SoundSource.PLAYERS, RandomSource.create());
            this.entity = entity;
            this.volume = volume;
            pitch = 1;
            looping = true;
            delay = 0;
            attenuation = Attenuation.LINEAR;
            updatePosition();
        }

        @Override public void tick() {
            if (entity.isRemoved() || entity.isTerminating()) { stop(); return; }
            updatePosition();
        }

        private void updatePosition() { x = entity.getX(); y = entity.getY(); z = entity.getZ(); }
    }
}
