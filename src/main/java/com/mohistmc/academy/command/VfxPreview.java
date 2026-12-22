package com.mohistmc.academy.command;

import com.mohistmc.academy.network.BloodEffectPacket;
import com.mohistmc.academy.world.effect.ArcEffects;
import com.mohistmc.academy.world.effect.ArcStyle;
import com.mohistmc.academy.world.effect.BeamStyle;
import com.mohistmc.academy.world.effect.EffectHelper;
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

    private VfxPreview() {}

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
