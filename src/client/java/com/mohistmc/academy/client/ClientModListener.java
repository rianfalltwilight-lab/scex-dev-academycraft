package com.mohistmc.academy.client;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.client.block.entity.model.CatEngineModel;
import com.mohistmc.academy.client.block.entity.render.CatEngineRender;
import com.mohistmc.academy.client.block.entity.render.MatrixRender;
import com.mohistmc.academy.client.block.entity.render.PhaseLiquidRender;
import com.mohistmc.academy.client.block.entity.render.WindGenFanRender;
import com.mohistmc.academy.client.block.gui.*;
import com.mohistmc.academy.client.block.gui.DevMachineGui;
import com.mohistmc.academy.client.block.gui.NodeGui;
import com.mohistmc.academy.client.entity.CoinRenderer;
import com.mohistmc.academy.client.gui.*;
import com.mohistmc.academy.client.particle.AcademyTextureParticle;
import com.mohistmc.academy.client.particle.SilbarnFragmentParticle;
import com.mohistmc.academy.client.render.MagManipBlockRenderer;
import com.mohistmc.academy.client.renderer.PlasmaOrbRenderer;
import com.mohistmc.academy.client.renderer.SilbarnRenderer;
import com.mohistmc.academy.world.AcademyBlockEntities;
import com.mohistmc.academy.world.AcademyEntities;
import com.mohistmc.academy.world.AcademyItems;
import com.mohistmc.academy.world.AcademyMenus;
import com.mohistmc.academy.world.AcademyParticles;
import com.mohistmc.academy.world.item.EnergyUnitGroup;
import com.mohistmc.academy.world.item.ExtraItemData;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** Client registration events belong to the mod bus, not the runtime game bus. */
@EventBusSubscriber(modid = AcademyCraft.MODID, value = Dist.CLIENT)
public final class ClientModListener {
    private ClientModListener() {}

    public static final ResourceLocation HUD_VECTOR_WAVE = ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "vector_wave");
    public static final ResourceLocation HUD_SCREEN_MASK = ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "screen_mask");
    public static final ResourceLocation HUD_CP_BAR = ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "cp_bar");
    public static final ResourceLocation HUD_SKILL_HINTS = ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "skill_hints");
    public static final ResourceLocation HUD_MEDIA_PLAYER = ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "media_player");
    public static final ResourceLocation HUD_NOTIFICATIONS = ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "notifications");
    public static final ResourceLocation HUD_CHARGING = ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "charging");
    public static final ResourceLocation HUD_TERMINAL_INSTALL = ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "terminal_install");

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerBelow(VanillaGuiLayers.CAMERA_OVERLAYS, HUD_VECTOR_WAVE, LegacyVectorWaveOverlay::render);
        // Full-screen tint stays beneath our readable resource and notification overlays.
        event.registerAbove(VanillaGuiLayers.HOTBAR, HUD_SCREEN_MASK, ScreenMaskOverlay::render);
        event.registerAbove(HUD_SCREEN_MASK, HUD_CP_BAR, CPBarOverlay::render);
        event.registerAbove(HUD_CP_BAR, HUD_SKILL_HINTS, AbilityHudOverlay::render);
        event.registerAbove(HUD_SKILL_HINTS, HUD_MEDIA_PLAYER, MediaPlayerHudOverlay::render);
        event.registerAbove(HUD_MEDIA_PLAYER, HUD_NOTIFICATIONS, NotifyOverlay::render);
        event.registerAbove(VanillaGuiLayers.SAVING_INDICATOR, HUD_CHARGING, ChargingHudOverlay::render);
        event.registerAbove(HUD_CHARGING, HUD_TERMINAL_INSTALL, TerminalInstallProgress::render);
    }

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ItemProperties.register(AcademyItems.RAY_TWISTER.get(),
                    ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "active"),
                    (stack, level, entity, seed) -> ExtraItemData.isActive(stack) ? 1.0F : 0.0F);
            ItemProperties.register(AcademyItems.TELEPORTER_DEVICE.get(),
                    ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "bound"),
                    (stack, level, entity, seed) -> ExtraItemData.teleport(stack) == null ? 0.0F : 1.0F);
            ItemProperties.register(AcademyItems.ENERGY_UNIT_GROUP.get(),
                    ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "charge"),
                    (stack, level, entity, seed) -> stack.getItem() instanceof EnergyUnitGroup unit
                            ? Math.max(0, Math.min(5,
                                    (unit.getEnergyStored(stack) + 5_000) / 10_000))
                            : 0.0F);
        });
    }

    @SubscribeEvent
    public static void registerShaders(net.neoforged.neoforge.client.event.RegisterShadersEvent event) throws java.io.IOException {
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, "impact_frame"),
                com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX), com.mohistmc.academy.client.effect.ScreenImpact::useShader);
    }

    @SubscribeEvent
    public static void registerFluidLooks(net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent event) {
        event.registerFluidType(new com.mohistmc.academy.client.render.PhaseLiquidLook(),
                com.mohistmc.academy.world.AcademyFluids.PHASE_LIQUID_TYPE.get());
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        KeyInputHandler.register(event);
    }

    @SubscribeEvent
    public static void registerParticles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(AcademyParticles.TELEPORT.get(),
                sprites -> new AcademyTextureParticle.Provider(sprites, 0xffffff,
                        .1f, .2f, 40, 40, .6f, .8f, 0, 20));
        event.registerSpriteSet(AcademyParticles.FORMULA.get(),
                sprites -> new AcademyTextureParticle.Provider(sprites, 0xdcdcdc,
                        1f, 1.7f, 30, 35, .6f, 1f, 2, 20));
        event.registerSpriteSet(AcademyParticles.MELTDOWN.get(),
                sprites -> new AcademyTextureParticle.Provider(sprites, 0xffffff,
                        .05f, .07f, 45, 75, .3f, .6f, 0, 20));
        event.registerSpriteSet(AcademyParticles.MELTDOWN_LUCK.get(),
                sprites -> new AcademyTextureParticle.Provider(sprites, 0xf1e5f7,
                        .05f, .07f, 45, 75, .3f, .6f, 0, 20));
        event.registerSpriteSet(AcademyParticles.SILBARN_FRAGMENT.get(), SilbarnFragmentParticle.Provider::new);
    }

    @SubscribeEvent
    public static void onRegisterClientReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> {
            com.mohistmc.academy.client.gui.TutorialMdParser.clearCache();
            com.mohistmc.academy.client.gui.tutorial.TutorialText.clearCache();
            com.mohistmc.academy.client.render.RenderUtils.clearTextureSizeCache();
            com.mohistmc.academy.client.media.ExternalMediaManager.invalidateForResourceReload();
        });
    }

    @SubscribeEvent
    public static void registerAdditionalModels(ModelEvent.RegisterAdditional event) {
        event.register(MatrixRender.SHIELD_MODEL);
    }

    @SubscribeEvent
    public static void registerMenuScreens(RegisterMenuScreensEvent event) {
        event.register(AcademyMenus.ABILITY_INTERFERER_MENU.get(), AbilityInterfererGui::new);
        event.register(AcademyMenus.WIND_BASE_MENU.get(), WindBaseGui::new);
        event.register(AcademyMenus.WIND_MAIN_MENU.get(), WindMainGui::new);
        event.register(AcademyMenus.NODE_BASIC.get(), NodeGui::new);
        event.register(AcademyMenus.NODE_STANDARD_MENU.get(), NodeGui::new);
        event.register(AcademyMenus.NODE_ADVANCED_MENU.get(), NodeGui::new);
        event.register(AcademyMenus.IMAG_FUSOR_MENU.get(), ImagFusorGui::new);
        event.register(AcademyMenus.SOLAR_GEN_MENU.get(), SolarGenGui::new);
        event.register(AcademyMenus.ENERGY_BRIDGE_MENU.get(), EnergyBridgeGui::new);
        event.register(AcademyMenus.PHASE_GEN_MENU.get(), PhaseGenGui::new);
        event.register(AcademyMenus.MATRIX_MENU.get(), MatrixGui::new);
        event.register(AcademyMenus.METAL_FORMER_MENU.get(), MetalFomerGui::new);
        event.register(AcademyMenus.DEV_NORMAL_MENU.get(), DevMachineGui::new);
        event.register(AcademyMenus.DEV_ADVANCED_MENU.get(), DevMachineGui::new);
    }

    @SubscribeEvent
    public static void onRegisterLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(CatEngineModel.LAYER_LOCATION, CatEngineModel::createBodyLayer);
    }

    @SubscribeEvent
    public static void onRegisterRenderer(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(AcademyBlockEntities.CAT_ENGINE.get(), CatEngineRender::new);
        event.registerBlockEntityRenderer(AcademyBlockEntities.MATRIX.get(), MatrixRender::new);
        event.registerBlockEntityRenderer(AcademyBlockEntities.PHASE_LIQUID.get(), PhaseLiquidRender::new);
        event.registerBlockEntityRenderer(AcademyBlockEntities.WINDGEN_FAN.get(), WindGenFanRender::new);
        event.registerEntityRenderer(AcademyEntities.COIN_ENTITY.get(), CoinRenderer::new);
        event.registerEntityRenderer(AcademyEntities.SILBARN.get(), SilbarnRenderer::new);
        event.registerEntityRenderer(AcademyEntities.MAG_HOOK.get(),
                context -> new ThrownItemRenderer<>(context, 1.0F, true));
        event.registerEntityRenderer(AcademyEntities.PSYCHO_STONE.get(), com.mohistmc.academy.client.render.PsychoProjectileRenderer::new);
        event.registerEntityRenderer(AcademyEntities.PSYCHO_NEEDLE.get(), com.mohistmc.academy.client.render.PsychoProjectileRenderer::new);
        event.registerEntityRenderer(AcademyEntities.AERO_VOLCANIC_BALL.get(), com.mohistmc.academy.client.renderer.AeroProjectileRenderer::new);
        event.registerEntityRenderer(AcademyEntities.AERO_AIR_BLADE.get(), com.mohistmc.academy.client.renderer.AeroProjectileRenderer::new);
        event.registerEntityRenderer(AcademyEntities.AERO_BOMBER_LANCE.get(), com.mohistmc.academy.client.renderer.AeroProjectileRenderer::new);
        event.registerEntityRenderer(AcademyEntities.CRUISE_BOMB.get(), com.mohistmc.academy.client.renderer.CruiseBombRenderer::new);
        event.registerEntityRenderer(AcademyEntities.LIQUID_SHADOW.get(), com.mohistmc.academy.client.renderer.LiquidShadowRenderer::new);
        event.registerEntityRenderer(AcademyEntities.PAPER_PLANE.get(),
                context -> new ThrownItemRenderer<>(context, 1.0F, true));
        event.registerEntityRenderer(AcademyEntities.MAG_MANIP_BLOCK.get(), MagManipBlockRenderer::new);
        event.registerEntityRenderer(AcademyEntities.PLASMA_ORB.get(), PlasmaOrbRenderer::new);
    }
}
