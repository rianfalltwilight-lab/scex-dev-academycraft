package com.mohistmc.academy.command;

import com.mohistmc.academy.network.BloodEffectPacket;
import com.mohistmc.academy.world.effect.ArcEffects;
import com.mohistmc.academy.world.effect.ArcStyle;
import com.mohistmc.academy.world.effect.BeamStyle;
import com.mohistmc.academy.world.effect.EffectHelper;
import com.mohistmc.academy.world.effect.SkillEffect;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Plays one effect side-on in front of a player, for looking at presentation without casting.
 * The {@code field_} entries are the wind, mind-force, ring, jet and intensify effects.
 * Effects that follow a caster until told to stop are not here; cast the skill instead.
 */
public final class VfxPreview {
    public static final int LIFE = 60;

    private interface Effect { void play(ServerPlayer viewer, Vec3 centre, Vec3 from, Vec3 to); }

    private static final Map<String, Effect> EFFECTS = new LinkedHashMap<>();

    static {
        for (ArcStyle style : ArcStyle.values()) {
            if (style == ArcStyle.INTENSIFY) continue;
            String name = style.surround() ? style.name().toLowerCase(java.util.Locale.ROOT)
                    : "arc_" + style.name().toLowerCase(java.util.Locale.ROOT);
            EFFECTS.put(name, style.surround()
                    ? (viewer, centre, from, to) -> ArcEffects.surround(viewer.serverLevel(), style, centre,
                            1.2, 2.2, null, LIFE)
                    : (viewer, centre, from, to) -> ArcEffects.beam(viewer.serverLevel(), style, from, to, LIFE));
        }
        // Horizontal rings are placed below eye level, or they would be seen edge-on.
        EFFECTS.put("field_shockwave", (viewer, centre, from, to) ->
                EffectHelper.shockwaveRing(viewer.serverLevel(), centre.x, centre.y - 1.5, centre.z, 2, 1.8));
        EFFECTS.put("field_wind", (viewer, centre, from, to) ->
                EffectHelper.windBurst(viewer.serverLevel(), centre.x, centre.y - 1, centre.z, 20, 1.4));
        EFFECTS.put("field_psycho", (viewer, centre, from, to) ->
                EffectHelper.psychoBurst(viewer.serverLevel(), centre.x, centre.y - 1, centre.z, 20, 1.2));
        EFFECTS.put("field_tether", (viewer, centre, from, to) ->
                EffectHelper.electricTether(viewer.serverLevel(), from, to, LIFE));
        EFFECTS.put("field_jet", (viewer, centre, from, to) ->
                EffectHelper.jetMesh(viewer.serverLevel(), centre, to));
        EFFECTS.put("field_intensify", (viewer, centre, from, to) ->
                ArcEffects.intensify(viewer.serverLevel(), centre.subtract(0, 1, 0), null));
        for (BeamStyle style : BeamStyle.values())
            EFFECTS.put("beam_" + style.name().toLowerCase(java.util.Locale.ROOT), (viewer, centre, from, to) ->
                    EffectHelper.beam(viewer.serverLevel(), style, from, to, BeamStyle.LIFE));
        EFFECTS.put("beam_barrage", (viewer, centre, from, to) ->
                EffectHelper.barrageFan(viewer.serverLevel(), centre.subtract(0, 1, 0), 0, 0));
        EFFECTS.put("blood_splash", (viewer, centre, from, to) -> EffectHelper.blood(viewer.serverLevel(), centre,
                List.of(new BloodEffectPacket.Splash(Vec3.ZERO, 1.5F)), List.of()));
        EFFECTS.put("blood_spray", (viewer, centre, from, to) -> EffectHelper.blood(viewer.serverLevel(), centre, List.of(),
                List.of(new BloodEffectPacket.Stain(Vec3.ZERO, viewer.getDirection().getOpposite(), 0))));
        EFFECTS.put("wave_rings", (viewer, centre, from, to) ->
                EffectHelper.waveRings(viewer.serverLevel(), centre, viewer.getLookAngle(), 3, 1.5));
    }

    static {
        // 新一批特效：_cast 是自己放出来的样子，_side 是旁观的样子。
        EFFECTS.put("cannon_cast", (viewer, centre, from, to) -> cannon(viewer, viewer.getEyePosition(), viewer.getLookAngle()));
        EFFECTS.put("cannon_side", (viewer, centre, from, to) -> SkillEffect.play(viewer.serverLevel(), new SkillEffect.Cannon(
                SkillEffect.NOBODY - 1, away(viewer, from, 5), away(viewer, from, 5).add(to.subtract(from).normalize().scale(50)), 2.5F, 1)));
        EFFECTS.put("reflect_cast", (viewer, centre, from, to) -> {
            Vec3 at = viewer.getEyePosition().add(viewer.getLookAngle().scale(1.3)).subtract(0, .5, 0);
            Vec3 foe = away(viewer, centre, 5).subtract(to.subtract(from).scale(.3));
            SkillEffect.play(viewer.serverLevel(), new SkillEffect.Reflection(at, at.subtract(foe), foe.subtract(at), true));
        });
        EFFECTS.put("reflect_side", (viewer, centre, from, to) -> SkillEffect.play(viewer.serverLevel(), new SkillEffect.Reflection(
                centre, new Vec3(0, -1, 0).add(centre.subtract(from).normalize()), new Vec3(0, 3, 0).add(to.subtract(centre)), false)));
        EFFECTS.put("blink_cast", (viewer, centre, from, to) -> SkillEffect.play(viewer.serverLevel(),
                new SkillEffect.Blink(viewer.getId(), viewer.position().subtract(viewer.getLookAngle().scale(8)), viewer.position())));
        EFFECTS.put("blink_side", (viewer, centre, from, to) -> SkillEffect.play(viewer.serverLevel(), new SkillEffect.Blink(viewer.getId(),
                away(viewer, from, 1).subtract(0, 1.6, 0), away(viewer, to, 1).subtract(0, 1.6, 0))));
    }

    private VfxPreview() {}

    private static Vec3 away(ServerPlayer viewer, Vec3 at, double further) { return at.add(viewer.getLookAngle().scale(further)); }

    private static void cannon(ServerPlayer viewer, Vec3 eye, Vec3 look) {
        SkillEffect.play(viewer.serverLevel(), new SkillEffect.Cannon(viewer.getId(), eye.add(look.scale(.1)), eye.add(look.scale(50)), 2.5F, 1));
    }

    public static List<String> names() {
        return List.copyOf(EFFECTS.keySet());
    }

    /** False for an unknown name. */
    public static boolean play(ServerPlayer viewer, String name) {
        Effect effect = EFFECTS.get(name);
        if (effect == null) return false;
        Vec3 look = viewer.getLookAngle();
        Vec3 right = Vec3.directionFromRotation(0, viewer.getYRot() + 90);
        Vec3 centre = viewer.getEyePosition().add(look.scale(5));
        effect.play(viewer, centre, centre.subtract(right.scale(3.5)), centre.add(right.scale(3.5)));
        return true;
    }
}
