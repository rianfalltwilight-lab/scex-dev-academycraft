package com.mohistmc.academy.client.effect;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** 传送落点：自己的切片全息、地上的刻度线、八个角的框。 */
public final class BlinkMarker {
    private static BodySlices body;
    private static long drawnAt = Long.MIN_VALUE;

    private BlinkMarker() {}

    /** {@code feet} 是落点脚的位置。 */
    public static void draw(RenderLevelStageEvent event, Minecraft mc, Vec3 feet) {
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        long tick = mc.level.getGameTime();
        // 模型每次瞄准只录一次，不用每帧都让渲染器重画一遍自己。
        if (body == null || tick - drawnAt > 3 || tick < drawnAt) body = BodySlices.capture(mc.player, partial);
        drawnAt = tick;
        var canvas = new EffectCanvas(event.getCamera(), event.getPoseStack().last().pose());
        var shapes = new Shapes(canvas);
        float now = mc.player.tickCount + partial;
        // 每一片往自己中间压薄，从缝里看得到后面；离得越近压得越薄。一道亮带自下而上扫过去。
        int scan = (int) (now * .8F) % (BodySlices.COUNT + 4);
        float thin = .8F - .25F * Shapes.clamp((float) canvas.camera.distanceTo(feet) / 10);
        for (int i = 0; i < BodySlices.COUNT; i++) {
            double middle = body.height * ((i + .5) / BodySlices.COUNT - .5);
            var place = new BodySlices.Placement(feet, new Vec3(0, middle * thin, 0), 1, thin);
            body.flat(shapes, i, place, Shapes.solid(i == scan ? BlinkEffect.PALE : BlinkEffect.VIOLET), 0);
            body.cuts(shapes, i, place, Shapes.solid(i == scan ? BlinkEffect.VIOLET : BlinkEffect.DEEP), 1);
        }
        double half = body.height * .23;
        shapes.brackets(feet, half * (1.15 + .05 * Mth.sin(now * .3F)), body.height, .2, .014, Shapes.solid(BlinkEffect.PALE), 2);
        ruler(shapes, mc.player.getPosition(partial).add(0, .03, 0), feet.add(0, .03, 0));
        canvas.finish();
    }

    /** 从脚下到落点的刻度线，每 2 格一道，每 10 格一道长的；标记每 tick 正好前进 2 格。 */
    private static void ruler(Shapes shapes, Vec3 from, Vec3 to) {
        Vec3 path = to.subtract(from);
        double length = path.length();
        if (length < 1) return;
        Vec3 direction = path.scale(1 / length), flat = new Vec3(-direction.z, 0, direction.x);
        Vec3 side = flat.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : flat.normalize();
        shapes.line(from.add(direction.scale(.8)), to, .008, .014, Shapes.solid(BlinkEffect.VIOLET), 1);
        for (int along = 2; along < length; along += 2) {
            Vec3 at = from.add(direction.scale(along)), reach = side.scale(along % 10 == 0 ? .3 : .14);
            shapes.line(at.subtract(reach), at.add(reach), .012, .012,
                    Shapes.solid(along % 10 == 0 ? BlinkEffect.PALE : BlinkEffect.VIOLET), 1);
        }
    }
}
