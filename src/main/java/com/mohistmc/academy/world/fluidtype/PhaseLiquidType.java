package com.mohistmc.academy.world.fluidtype;

import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.common.SoundActions;
import net.neoforged.neoforge.fluids.FluidType;

public class PhaseLiquidType extends FluidType {
    public PhaseLiquidType() {
        super(FluidType.Properties.create()
                // Keep the fluid and its world block on the same stable
                // translation key.  The old key (block.academy.phase) was
                // never present in the shipped language tables, so Jade/JEI
                // exposed the raw registry key instead of a name.
                .descriptionId("block.academy.phase_liquid")
                .lightLevel(8)
                .viscosity(6000)
                .temperature(0)
                .supportsBoating(false)
                .sound(SoundActions.BUCKET_FILL, SoundEvents.BUCKET_FILL)
                .sound(SoundActions.BUCKET_EMPTY, SoundEvents.BUCKET_EMPTY)
                .sound(SoundActions.FLUID_VAPORIZE, SoundEvents.FIRE_EXTINGUISH)
                .density(1)
        );
    }
}
