package com.mohistmc.academy.skill;

import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;

/** 施法期间跟着自己播放的声音。{@code looping} 为 false 时只播一遍，但提前结束施法会停掉它。 */
public record ChargeSound(Holder<SoundEvent> sound, float volume, boolean looping) {
    public static ChargeSound loop(Holder<SoundEvent> sound, float volume) {
        return new ChargeSound(sound, volume, true);
    }
}
