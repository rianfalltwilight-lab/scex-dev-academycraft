package com.mohistmc.academy.client.effect;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** 光束擦过的方块表面留下的熔痕：一块不规则的焦痕，中间的热芯一档一档冷下来、越缩越小。 */
final class ScorchMarks {
    private static final int[] HEAT = {CannonEffect.PALE, CannonEffect.MID, CannonEffect.MID, CannonEffect.DARK, CannonEffect.DARK};
    private static final int BURNT = 0xB8071A0C;
    private static final int LIMIT = 320, AROUND = 10;
    /** 热芯冷掉、焦痕消失各要多少 tick。 */
    private static final float COOL = 42, FADE = 85;

    /** {@code corners} 是焦痕的四个角，相对 {@code centre}；{@code slowness} 越大冷得越慢。 */
    private record Mark(BlockPos block, BlockState state, Vec3 centre, Vec3[] corners, float slowness) {}

    private final List<Mark> marks = new ArrayList<>();
    private int age;

    ScorchMarks(ClientLevel level, Vec3 from, Vec3 direction, double length, double radius, int seed, float density) {
        int limit = Math.round(LIMIT * density);
        if (limit == 0) return;
        Vec3 level0 = Math.abs(direction.y) < .98 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 right = direction.cross(level0).normalize(), up = right.cross(direction);
        var seen = new HashSet<Long>();
        double reach = radius + 1.6;
        for (double along = 1; along < length && marks.size() < limit; along++) {
            Vec3 centre = from.add(direction.scale(along));
            for (int i = 0; i < AROUND; i++) {
                double angle = (i + Shapes.random(seed, (int) along * AROUND + i)) * Shapes.TAU / AROUND;
                var hit = level.clip(new ClipContext(centre, Shapes.polar(centre, right, up, angle, reach),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
                if (hit.getType() == HitResult.Type.MISS || hit.isInside()
                        || !seen.add(hit.getBlockPos().asLong() * 6 + hit.getDirection().ordinal())) continue;
                // 离光束越远，烧到的越少、冷得越快。
                double far = hit.getLocation().distanceTo(centre) / reach;
                int dice = seed + seen.size();
                if (Shapes.random(dice, 0) < far * .7 - .15) continue;
                marks.add(mark(level, hit.getBlockPos(), hit.getDirection(),
                        (float) (1.3 - .7 * far) * (.7F + .6F * Shapes.random(dice, 1)), dice));
            }
        }
    }

    private static Mark mark(ClientLevel level, BlockPos pos, Direction face, float slowness, int dice) {
        BlockState state = level.getBlockState(pos);
        var shape = state.getCollisionShape(level, pos);
        AABB box = shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos);
        Vec3 out = Vec3.atLowerCornerOf(face.getNormal()), size = new Vec3(box.getXsize(), box.getYsize(), box.getZsize()).scale(.5);
        Vec3 centre = box.getCenter().add(out.multiply(size)).add(out.scale(.006));
        Vec3 a = face.getAxis() == Direction.Axis.X ? new Vec3(0, size.y, 0) : new Vec3(size.x, 0, 0);
        Vec3 b = face.getAxis() == Direction.Axis.Z ? new Vec3(0, size.y, 0) : new Vec3(0, 0, size.z);
        var corners = new Vec3[4];
        // 四个角各自往里收、往旁边歪一点，相邻方块的焦痕才不会拼成整齐的格子。
        for (int i = 0; i < 4; i++) {
            double in = .45 + .5 * Shapes.random(dice, i + 2), skew = .7 * Shapes.random(dice, i + 6) - .35;
            double x = (i == 0 || i == 3 ? -in : in) + (i % 2 == 0 ? skew : 0), y = (i < 2 ? -in : in) + (i % 2 == 0 ? 0 : skew);
            corners[i] = a.scale(Math.clamp(x, -1, 1)).add(b.scale(Math.clamp(y, -1, 1)));
        }
        return new Mark(pos, state, centre, corners, slowness);
    }

    void tick(ClientLevel level) {
        // 方块后来被挖掉或换掉了，熔痕不能悬在空中。
        if (++age % 5 == 0) marks.removeIf(mark -> level.getBlockState(mark.block) != mark.state || age > FADE * mark.slowness);
    }

    boolean cold() { return marks.isEmpty(); }

    void draw(Shapes shapes, float time) {
        for (Mark mark : marks) {
            float own = time / mark.slowness, heat = 1 - own / COOL;
            patch(shapes, mark, Math.min(1, (FADE - own) / 12), BURNT, 1);
            if (heat > 0) patch(shapes, mark, .25 + .65 * heat, Shapes.solid(HEAT[(int) ((1 - heat) * HEAT.length)]), 2);
        }
    }

    private static void patch(Shapes shapes, Mark mark, double scale, int argb, int lift) {
        if (scale <= 0) return;
        Vec3[] c = mark.corners;
        shapes.quad(mark.centre.add(c[0].scale(scale)), mark.centre.add(c[1].scale(scale)),
                mark.centre.add(c[2].scale(scale)), mark.centre.add(c[3].scale(scale)), argb, lift);
    }
}
