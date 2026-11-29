package com.mohistmc.academy.client.effect.arc;

import com.mohistmc.academy.world.effect.ArcStyle;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;

/** The template sets of 1.0.7 {@code ArcPatterns} and {@code EntitySurroundArc}, with their settings. */
final class ArcPatterns {
    private static final Map<ArcStyle, List<ArcShape>> TEMPLATES = new EnumMap<>(ArcStyle.class);

    private ArcPatterns() {}

    static List<ArcShape> templates(ArcStyle style) {
        ArcStyle shared = style == ArcStyle.INTENSIFY ? ArcStyle.SURROUND_THIN : style;
        return TEMPLATES.computeIfAbsent(shared, ArcPatterns::generate);
    }

    static int sparkCount(ArcStyle style) {
        return switch (style) {
            case SURROUND_THIN -> 4;
            case INTENSIFY -> 0;
            case SURROUND_NORMAL -> 6;
            case SURROUND_BOLD -> 5;
            default -> 0;
        };
    }

    private static List<ArcShape> generate(ArcStyle style) {
        Random random = new Random(style.ordinal() * 7919L + 1);
        return switch (style) {
            case WEAK -> set(ArcShape.Settings.of(.1, 1.1, 6, .15), 20, 20, 20, random);
            case CONTINUOUS -> set(ArcShape.Settings.of(.08, 1.2, 5, .2), 20, 20, 20, random);
            case CHARGING -> set(ArcShape.Settings.of(.1, 1.2, 5, .3), 20, 20, 20, random);
            case STRONG -> set(ArcShape.Settings.of(.3, 1.4, 5, .3), 20, 20, 20, random);
            case AOE -> set(ArcShape.Settings.of(.13, 1.2, 5, .28), 20, 20, 20, random);
            case INTENSIFY -> throw new IllegalStateException("shares the thin surround templates");
            case SURROUND_THIN -> set(ArcShape.Settings.of(.2, .8, 3, .7).withWidthShrink(.9), 10, 1.5, 2, random);
            case SURROUND_NORMAL -> set(ArcShape.Settings.of(.3, .8, 3, .7).withWidthShrink(.9), 10, 3, 4, random);
            case SURROUND_BOLD -> set(ArcShape.Settings.of(.35, 1.2, 3, .45).withWidthShrink(.9), 10, 3.5, 4.5, random);
        };
    }

    private static List<ArcShape> set(ArcShape.Settings settings, int count, double from, double to, Random random) {
        return IntStream.range(0, count)
                .mapToObj(i -> ArcShape.generate(settings, from + random.nextDouble() * (to - from), random))
                .toList();
    }
}
