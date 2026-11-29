package com.mohistmc.academy.client.effect;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.client.renderer.LegacyFieldEffectRenderer;
import com.mohistmc.academy.network.FieldEffectPacket;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Draws field effects as camera-facing glowing ribbons that fade out. */
@EventBusSubscriber(modid = AcademyCraft.MODID, value = Dist.CLIENT)
public final class FieldEffectRenderer {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            AcademyCraft.MODID, "textures/effects/glow_line.png");
    /** Unlit and fog-free, for the same reasons as the arcs. */
    private static final RenderType TYPE = RenderType.create("academy_field_ribbon",
            DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP, VertexFormat.Mode.QUADS, 1 << 16, false, true,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.POSITION_COLOR_TEX_LIGHTMAP_SHADER)
                    // Linear filtering: the bright core is a few texels wide and shimmers away when point-sampled.
                    .setTextureState(new RenderStateShard.TextureStateShard(TEXTURE, true, false))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    // Writes depth, as particles do: clouds are drawn later and would otherwise wash over it.
                    .setWriteMaskState(RenderStateShard.COLOR_DEPTH_WRITE)
                    .createCompositeState(false));
    private static final int MAX_ACTIVE = 192;

    private static final class Active {
        final FieldEffectPacket packet;
        final int seed;
        int age;
        Active(FieldEffectPacket packet, int seed) { this.packet = packet; this.seed = seed; }
    }

    private static final List<Active> ACTIVE = new ArrayList<>();
    private static final Random RANDOM = new Random();
    private static Object level;

    private FieldEffectRenderer() {}

    public static void accept(FieldEffectPacket packet) {
        if (Minecraft.getInstance().level == null) return;
        if (ACTIVE.size() >= MAX_ACTIVE) ACTIVE.removeFirst();
        ACTIVE.add(new Active(packet, RANDOM.nextInt(1 << 20)));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level) {
            level = mc.level;
            ACTIVE.clear();
        }
        if (mc.level == null || mc.isPaused()) return;
        ACTIVE.removeIf(effect -> ++effect.age >= effect.packet.life());
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        Vec3 camera = event.getCamera().getPosition();
        Matrix4f matrix = event.getPoseStack().last().pose();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer out = buffers.getBuffer(TYPE);
        for (Active effect : ACTIVE) {
            FieldEffectPacket packet = effect.packet;
            float alpha = Math.max(0, 1 - (effect.age + partial) / packet.life());
            if (alpha <= .01F) continue;
            Vec3 origin = packet.position().subtract(camera);
            float r = (packet.color() >> 16 & 255) / 255F, g = (packet.color() >> 8 & 255) / 255F,
                    b = (packet.color() & 255) / 255F;
            double width = LegacyFieldEffectRenderer.width(packet.kind());
            LegacyFieldEffectRenderer.shape(packet.kind(), packet.size(), packet.direction(), effect.seed,
                    (from, to) -> ribbon(out, matrix, origin.add(from), origin.add(to), width, r, g, b, alpha));
        }
        buffers.endBatch(TYPE);
    }

    /** {@code from} and {@code to} are camera-relative, so the side vector faces the viewer. */
    private static void ribbon(VertexConsumer out, Matrix4f matrix, Vec3 from, Vec3 to, double width,
                               float r, float g, float b, float alpha) {
        Vec3 side = to.subtract(from).cross(from.add(to).scale(.5));
        if (side.lengthSqr() < 1.0e-10) return;
        side = side.normalize().scale(width / 2);
        vertex(out, matrix, from.add(side), 0, 0, r, g, b, alpha);
        vertex(out, matrix, from.subtract(side), 0, 1, r, g, b, alpha);
        vertex(out, matrix, to.subtract(side), 1, 1, r, g, b, alpha);
        vertex(out, matrix, to.add(side), 1, 0, r, g, b, alpha);
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, Vec3 p, float u, float v,
                               float r, float g, float b, float a) {
        out.addVertex(matrix, (float) p.x, (float) p.y, (float) p.z).setColor(r, g, b, a).setUv(u, v)
                .setLight(LightTexture.FULL_BRIGHT);
    }
}
