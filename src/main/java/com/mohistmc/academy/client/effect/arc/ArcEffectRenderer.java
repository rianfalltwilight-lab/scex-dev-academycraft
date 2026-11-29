package com.mohistmc.academy.client.effect.arc;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.network.ArcEffectPacket;
import com.mohistmc.academy.world.effect.ArcEffects;
import com.mohistmc.academy.world.effect.ArcStyle;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Simulates and draws the arcs the server reports. */
@EventBusSubscriber(modid = AcademyCraft.MODID, value = Dist.CLIENT)
public final class ArcEffectRenderer {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            AcademyCraft.MODID, "textures/effects/arc/line_segment.png");
    /**
     * 1.0.7 drew arcs with lighting off.  The entity shaders shade by normal, which greys out any
     * arc turned away from the sun, so this uses the unlit textured shader.
     */
    private static final RenderType TYPE = RenderType.create("academy_arc",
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
    /** Oldest effects are dropped beyond this, so a busy fight cannot grow without bound. */
    private static final int MAX_ACTIVE = 192;
    private static final List<ArcInstance> ACTIVE = new ArrayList<>();
    private static final Random RANDOM = new Random();
    private static Object level;

    private ArcEffectRenderer() {}

    public static void accept(ArcEffectPacket packet) {
        if (Minecraft.getInstance().level == null) return;
        for (ArcInstance running : ACTIVE) {
            if (running.continuedBy(packet)) {
                running.refresh(packet);
                return;
            }
        }
        if (ACTIVE.size() >= MAX_ACTIVE) ACTIVE.removeFirst();
        ACTIVE.add(new ArcInstance(packet, new Random(RANDOM.nextLong())));
    }

    public static void clear() {
        ACTIVE.clear();
    }

    public static int activeCount() {
        return ACTIVE.size();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level) {
            level = mc.level;
            ACTIVE.clear();
        }
        if (mc.level == null || mc.isPaused()) return;
        ACTIVE.removeIf(arc -> !arc.tick());
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer out = buffers.getBuffer(TYPE);
        for (ArcInstance arc : ACTIVE) {
            ArcEffectPacket packet = arc.packet();
            Entity owner = packet.follow() ? mc.level.getEntity(packet.ownerId()) : null;
            if (packet.style().surround()) {
                Vec3 centre = owner == null ? packet.from()
                        : owner.getPosition(partial).add(0,
                        packet.style() == ArcStyle.INTENSIFY ? 0 : owner.getBbHeight() / 2, 0);
                for (ArcInstance.Spark spark : arc.sparks) {
                    if (!spark.visible) continue;
                    ArcShape shape = ArcPatterns.templates(packet.style()).get(spark.template);
                    Vec3 at = centre.add(spark.offset).subtract(camera);
                    pose.pushPose();
                    pose.translate(at.x, at.y, at.z);
                    pose.mulPose(Axis.ZP.rotationDegrees(spark.rotationZ));
                    pose.mulPose(Axis.YP.rotationDegrees(spark.rotationY));
                    pose.mulPose(Axis.XP.rotationDegrees(spark.rotationX));
                    pose.scale((float) spark.scale(), (float) spark.scale(), (float) spark.scale());
                    pose.translate(-shape.length() / 2, 0, 0);
                    draw(out, pose.last(), shape, Double.MAX_VALUE);
                    pose.popPose();
                }
            } else if (arc.visible) {
                Vec3 from = owner == null ? packet.from() : ArcEffects.handOrigin(owner.getEyePosition(partial),
                        owner.getViewVector(partial), owner.getViewYRot(partial));
                Vec3 delta = packet.to().subtract(from);
                double length = delta.length();
                if (length < 1.0e-3) continue;
                Vec3 at = from.subtract(camera);
                pose.pushPose();
                pose.translate(at.x, at.y, at.z);
                pose.mulPose(Axis.YP.rotation((float) Math.atan2(-delta.z, delta.x)));
                pose.mulPose(Axis.ZP.rotation((float) Math.atan2(delta.y, Math.hypot(delta.x, delta.z))));
                draw(out, pose.last(), ArcPatterns.templates(packet.style()).get(arc.template), length);
                pose.popPose();
            }
        }
        buffers.endBatch(TYPE);
    }

    /** Templates are cut, not stretched, at {@code length}: the jags keep their size at any range. */
    private static void draw(VertexConsumer out, PoseStack.Pose pose, ArcShape shape, double length) {
        for (ArcShape.Quad quad : shape.quads()) {
            if (quad.startX() > length) continue;
            vertex(out, pose, quad.a(), 0, 0, quad.alpha());
            vertex(out, pose, quad.b(), 0, 1, quad.alpha());
            vertex(out, pose, quad.c(), 1, 1, quad.alpha());
            vertex(out, pose, quad.d(), 1, 0, quad.alpha());
        }
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 p, float u, float v, float alpha) {
        out.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(1F, 1F, 1F, alpha).setUv(u, v)
                .setLight(LightTexture.FULL_BRIGHT);
    }
}
