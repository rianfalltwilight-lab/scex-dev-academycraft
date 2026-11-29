package com.mohistmc.academy.client.effect.arc;

import com.mohistmc.academy.network.ArcEffectPacket;
import com.mohistmc.academy.world.effect.ArcStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.world.phys.Vec3;

/** Client state of one running arc: which templates show, and the 1.0.7 per-tick flicker. */
final class ArcInstance {
    private static final int SPARK_LIFE = 30;
    private static final double SPARK_SCALE = 0.3;
    /** Height above the feet of each ring of Body Intensify, and the tick it appears. */
    private static final double[] INTENSIFY_HEIGHTS = {2, 1.8, 1.5, 1, .5, 0, -.1};
    private static final int[] INTENSIFY_TICKS = {0, 1, 3, 4, 6, 7, 8};
    private static final int INTENSIFY_SPARK_LIFE = 3;

    /** One spark of a surround effect ({@code SubArc}). */
    static final class Spark {
        final Vec3 offset;
        final float rotationX, rotationY, rotationZ;
        int template, age;
        int life = SPARK_LIFE;
        boolean visible;

        private Spark(Vec3 offset, int templates, Random random) {
            this.offset = offset;
            this.template = random.nextInt(templates);
            this.rotationX = random.nextFloat() * 360;
            this.rotationY = random.nextFloat() * 360;
            this.rotationZ = random.nextFloat() * 360;
        }

        double scale() { return SPARK_SCALE; }
    }

    private final Random random;
    private ArcEffectPacket packet;
    private int age;
    int template;
    boolean visible = true;
    final List<Spark> sparks = new ArrayList<>();

    ArcInstance(ArcEffectPacket packet, Random random) {
        this.packet = packet;
        this.random = random;
        ArcStyle style = packet.style();
        if (style == ArcStyle.INTENSIFY) ring(0);
        else if (style.surround()) scatter();
        else template = random.nextInt(ArcPatterns.templates(style).size());
    }

    ArcEffectPacket packet() { return packet; }

    /** Whether {@code update} is the next report of this same held effect. */
    boolean continuedBy(ArcEffectPacket update) {
        return update.style().sustained() && update.ownerId() != ArcEffectPacket.NO_OWNER
                && update.ownerId() == packet.ownerId() && update.style() == packet.style();
    }

    void refresh(ArcEffectPacket update) {
        packet = update;
        age = 0;
    }

    /** False once the effect is over. */
    boolean tick() {
        if (++age >= packet.life()) return false;
        ArcStyle style = packet.style();
        if (style == ArcStyle.INTENSIFY) {
            // 1.0.7 also flickered these, which hid most of a three-tick spark; they stay lit here.
            sparks.forEach(spark -> spark.age++);
            sparks.removeIf(spark -> spark.age >= spark.life);
            ring(age);
        } else if (style.surround()) {
            for (Spark spark : sparks) {
                if (random.nextDouble() < 0.5 * 0.6)
                    spark.template = random.nextInt(ArcPatterns.templates(style).size());
                if (random.nextDouble() < 0.9) spark.age++;
                spark.visible = spark.visible ? random.nextDouble() >= 0.4 * 0.7 : random.nextDouble() < 0.3 * 0.7;
            }
            sparks.removeIf(spark -> spark.age >= spark.life);
            if (sparks.isEmpty()) scatter();
        } else {
            if (random.nextDouble() < style.textureWiggle())
                template = random.nextInt(ArcPatterns.templates(style).size());
            if (visible) visible = random.nextDouble() >= style.showWiggle();
            else visible = random.nextDouble() < style.hideWiggle();
        }
        return true;
    }

    /** Adds the Body Intensify ring due at {@code tick}, if any. */
    private void ring(int tick) {
        int templates = ArcPatterns.templates(ArcStyle.INTENSIFY).size();
        for (int layer = 0; layer < INTENSIFY_TICKS.length; layer++) {
            if (INTENSIFY_TICKS[layer] != tick) continue;
            for (int count = 3 + random.nextInt(2); count > 0; count--) {
                double radius = 0.5 + random.nextDouble() * 0.1;
                double theta = random.nextDouble() * Math.PI * 2;
                Spark spark = new Spark(new Vec3(radius * Math.sin(theta), INTENSIFY_HEIGHTS[layer],
                        radius * Math.cos(theta)), templates, random);
                spark.life = INTENSIFY_SPARK_LIFE;
                spark.visible = true;
                sparks.add(spark);
            }
        }
    }

    private void scatter() {
        Vec3 size = packet.to();
        int templates = ArcPatterns.templates(packet.style()).size();
        for (int i = ArcPatterns.sparkCount(packet.style()); i > 0; i--)
            sparks.add(new Spark(new Vec3((random.nextDouble() - .5) * size.x, (random.nextDouble() - .5) * size.y,
                    (random.nextDouble() - .5) * size.z), templates, random));
    }
}
