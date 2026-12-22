package com.mohistmc.academy.client.effect;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.network.FieldEffectPacket;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.phys.AABB;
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
        final FieldEffectShape shape;
        final AABB bounds;
        int age;
        Active(FieldEffectPacket packet, int seed) {
            this.packet = packet;
            shape = FieldEffectShape.of(packet.kind(), packet.size(), packet.direction(), seed);
            bounds = AABB.ofSize(packet.position(), 0, 0, 0).inflate(shape.radius() + shape.width());
        }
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
            if (!event.getFrustum().isVisible(effect.bounds)) continue;
            FieldEffectPacket packet = effect.packet;
            float alpha = Math.max(0, 1 - (effect.age + partial) / packet.life());
            if (alpha <= .01F) continue;
            effect.shape.draw(out, matrix, packet.position().x - camera.x, packet.position().y - camera.y,
                    packet.position().z - camera.z, FastColor.ARGB32.color((int) (alpha * 255), packet.color()));
        }
        buffers.endBatch(TYPE);
    }
}
