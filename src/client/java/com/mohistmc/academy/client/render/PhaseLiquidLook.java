package com.mohistmc.academy.client.render;

import com.mohistmc.academy.AcademyCraft;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;

/** 虚相液体的贴图：全黑，表面的动画由 PhaseLiquidRender 另外画。 */
public final class PhaseLiquidLook implements IClientFluidTypeExtensions {
    private static final ResourceLocation SPRITE = ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "block/black");
    private static final ResourceLocation UNDERWATER =
            ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "textures/block/black.png");

    @Override public ResourceLocation getStillTexture() { return SPRITE; }

    @Override public ResourceLocation getFlowingTexture() { return SPRITE; }

    @Override public ResourceLocation getRenderOverlayTexture(Minecraft minecraft) { return UNDERWATER; }

    @Override public int getTintColor() { return 0xFF000000; }
}
