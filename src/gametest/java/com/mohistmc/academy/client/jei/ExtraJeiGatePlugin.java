package com.mohistmc.academy.client.jei;

import com.mohistmc.academy.AcademyCraft;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.NeoForge;

/** 设置 {@code -Dacademy.extraJeiGate=true} 时启动 {@link ExtraJeiVisualGate}。 */
@JeiPlugin
public final class ExtraJeiGatePlugin implements IModPlugin {
    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "extra_jei_gate");
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        if (Boolean.getBoolean("academy.extraJeiGate"))
            NeoForge.EVENT_BUS.addListener(new ExtraJeiVisualGate(runtime)::tick);
    }
}
