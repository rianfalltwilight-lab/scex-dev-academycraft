package com.mohistmc.academy.client.effect;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.client.render.ShaderPacks;
import com.mohistmc.academy.config.ACConfig;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** 技能对玩家自己镜头的影响：震动、视野、冲击定格、传送转场。只改画面，不碰玩家的朝向。 */
@EventBusSubscriber(modid = AcademyCraft.MODID, value = Dist.CLIENT)
public final class ScreenImpact {
    /** 两次定格至少隔这么久；光敏安全的底线是一秒三次。 */
    private static final int FRAME_GAP = 20;
    private static final int CUT_TICKS = 5, CUT_BANDS = 9;
    /** 定格着色器认得的标记色，画面里不会自然出现。 */
    private static final int INK = 0xFF00FF, WHITE = 0xFFFFFF;

    private static ShaderInstance shader;
    private static RenderTarget scene;

    private static int ticks, lastFrame = -FRAME_GAP, cutAt = -CUT_TICKS;
    private static float shake, shakeBefore, zoom, zoomBefore, zoomGoal;
    /** 这一帧要不要定格；速度线朝哪一点收拢，null 是画面中心。 */
    private static boolean frozen;
    private static Vec3 focus;

    private ScreenImpact() {}

    public static void useShader(ShaderInstance loaded) { shader = loaded; }

    static void tick() {
        if (Minecraft.getInstance().isPaused()) return;
        ticks++;
        shakeBefore = shake;
        shake = Math.max(0, shake - .1F);
        zoomBefore = zoom;
        zoom = Math.abs(zoomGoal - zoom) < .001F ? zoomGoal : Mth.lerp(.4F, zoom, zoomGoal);
        zoomGoal = 0;
    }

    /** {@code strength} 为 1 时晃半秒；离 {@code at} 越远越弱，超过 {@code range} 格就没有。 */
    static void shake(float strength, Vec3 at, double range) {
        double distance = Math.sqrt(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(at));
        shake = Math.max(shake, strength * (float) Math.max(0, 1 - distance / range));
    }

    /** 视野猛地撑开（正）或收紧（负）{@code amount} 倍，再弹回来。 */
    static void kick(float amount) { zoom = zoomBefore = amount; }

    /** 视野慢慢靠向 {@code amount}；要一直收紧就每 tick 都调用。 */
    static void holdZoom(float amount) { zoomGoal = amount; }

    /** 能不能放一次定格；返回 true 就算用掉了。 */
    static boolean claimFrame() {
        if (!ACConfig.Client.impactFrames() || Minecraft.getInstance().options.hideLightningFlash().get()
                || ticks - lastFrame < FRAME_GAP) return false;
        lastFrame = ticks;
        return true;
    }

    /** 定格画面里要涂黑的东西用这个颜色画。 */
    static int ink() { return stylised() ? INK : WHITE; }

    /** 这一帧定格。 */
    static void freeze(Vec3 towards) {
        frozen = true;
        focus = towards;
    }

    /** 自己被传送：画面切成横条再抽开，盖住位置突变的那一下。 */
    static void cut() { cutAt = ticks; }

    private static boolean stylised() { return shader != null && !ShaderPacks.active(); }

    @SubscribeEvent
    public static void angles(ViewportEvent.ComputeCameraAngles event) {
        float strength = Mth.lerp((float) event.getPartialTick(), shakeBefore, shake) * ACConfig.Client.screenShake();
        if (strength <= 0) return;
        strength *= strength;
        double now = ticks + event.getPartialTick();
        event.setYaw(event.getYaw() + strength * 1.5F * wobble(now, 0));
        event.setPitch(event.getPitch() + strength * 1.7F * wobble(now, 2));
        event.setRoll(event.getRoll() + strength * 2.2F * wobble(now, 4));
    }

    private static float wobble(double now, int phase) {
        return (float) (Math.sin(now * 2.7 + phase) * .6 + Math.sin(now * 4.3 + phase * 1.7) * .4);
    }

    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov event) {
        float amount = Mth.lerp((float) event.getPartialTick(), zoomBefore, zoom) * ACConfig.Client.screenShake()
                * Minecraft.getInstance().options.fovEffectScale().get().floatValue();
        if (amount != 0 && event.usedConfiguredFov()) event.setFOV(Math.min(event.getFOV() * (1 + amount), 170));
    }

    /** 光影包的后处理也已经结束，这里画的东西不经过它。 */
    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        float cut = (ticks - cutAt + event.getPartialTick().getGameTimeDeltaPartialTick(true)) / CUT_TICKS;
        if (!frozen && cut >= 1) return;
        Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.ORTHOGRAPHIC_Z);
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix().identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (cut < 1) drawCut(cut);
        if (frozen) {
            float[] centre = project(event);
            drawSpeedLines(centre[0], centre[1]);
            if (stylised()) drawInked();
            else drawNegative();
            frozen = false;
        }
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
    }

    /** 焦点在屏幕上的位置，-1 到 1。 */
    private static float[] project(RenderLevelStageEvent event) {
        if (focus == null) return new float[2];
        Vec3 at = focus.subtract(event.getCamera().getPosition());
        Vector4f clip = new Vector4f((float) at.x, (float) at.y, (float) at.z, 1)
                .mul(event.getModelViewMatrix()).mul(event.getProjectionMatrix());
        if (clip.w <= 0) return new float[2];
        return new float[] {Mth.clamp(clip.x / clip.w, -.8F, .8F), Mth.clamp(clip.y / clip.w, -.8F, .8F)};
    }

    private static BufferBuilder begin() {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
    }

    /** 可能一个图形都没有，例如转场的横条刚好全部抽走。 */
    private static void end(BufferBuilder out) {
        MeshData mesh = out.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    private static void drawSpeedLines(float x, float y) {
        var window = Minecraft.getInstance().getWindow();
        float squeeze = (float) window.getHeight() / window.getWidth();
        int color = Shapes.solid(ink()), lines = 46;
        BufferBuilder out = begin();
        for (int i = 0; i < lines; i++) {
            double angle = (i + Shapes.random(lastFrame, i) * .8) * Shapes.TAU / lines;
            double near = .62 + .5 * Shapes.random(lastFrame, i + 100), half = .008 + .02 * Shapes.random(lastFrame, i + 200);
            out.addVertex(x + (float) (Math.cos(angle) * near) * squeeze, y + (float) (Math.sin(angle) * near), 0).setColor(color);
            for (int side : new int[] {-1, 1, 1})
                out.addVertex(x + (float) (Math.cos(angle + side * half) * 5) * squeeze,
                        y + (float) (Math.sin(angle + side * half) * 5), 0).setColor(color);
        }
        end(out);
    }

    /** 整个画面反色，只靠混合方式，光影包下也能用。 */
    private static void drawNegative() {
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE_MINUS_DST_COLOR, GlStateManager.DestFactor.ZERO,
                GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
        BufferBuilder out = begin();
        rectangle(out, -1, -1, 1, 1, 0xFFFFFFFF);
        end(out);
        // 夜里反过来是一整屏纯白，压暗一档。
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.SRC_COLOR);
        out = begin();
        rectangle(out, -1, -1, 1, 1, 0xFFCFD4CE);
        end(out);
    }

    private static void drawInked() {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (scene == null) scene = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
        else if (scene.width != main.width || scene.height != main.height) scene.resize(main.width, main.height, Minecraft.ON_OSX);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, scene.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        main.bindWrite(false);
        RenderSystem.disableBlend();
        RenderSystem.setShader(() -> shader);
        RenderSystem.setShaderTexture(0, scene.getColorTextureId());
        BufferBuilder out = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        out.addVertex(-1, -1, 0).setUv(0, 0);
        out.addVertex(1, -1, 0).setUv(1, 0);
        out.addVertex(1, 1, 0).setUv(1, 1);
        out.addVertex(-1, 1, 0).setUv(0, 1);
        end(out);
        RenderSystem.enableBlend();
    }

    /** 每条先盖住整行，再轮流往左右抽走，边上留一道亮线。 */
    private static void drawCut(float progress) {
        boolean calm = ACConfig.Client.reduceFlashing();
        BufferBuilder out = begin();
        for (int band = 0; band < CUT_BANDS; band++) {
            float gone = Shapes.ease(progress * 1.5F - Shapes.random(cutAt, band) * .4F);
            if (gone >= 1) continue;
            float low = -1 + 2F * band / CUT_BANDS, high = low + 2F / CUT_BANDS, edge = 1 - 2 * gone;
            boolean left = (band & 1) == 0;
            if (!calm) rectangle(out, left ? -1 : -edge, low, left ? edge : 1, high,
                    Shapes.solid(band % 3 == 0 ? BlinkEffect.VIOLET : BlinkEffect.DEEP));
            float line = .012F * (1 - gone);
            rectangle(out, left ? -1 : -edge, low - line, left ? edge : 1, low + line, Shapes.solid(BlinkEffect.PALE));
        }
        end(out);
    }

    private static void rectangle(BufferBuilder out, float left, float low, float right, float high, int argb) {
        out.addVertex(left, low, 0).setColor(argb);
        out.addVertex(right, low, 0).setColor(argb);
        out.addVertex(right, high, 0).setColor(argb);
        out.addVertex(left, high, 0).setColor(argb);
    }
}
