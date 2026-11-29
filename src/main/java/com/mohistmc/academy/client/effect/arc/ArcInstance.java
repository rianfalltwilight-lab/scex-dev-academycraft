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

    /** One spark of a surround effect ({@code SubArc}). */
    static final class Spark {
        final Vec3 offset;
        final float rotationX, rotationY, rotationZ;
        int template, age;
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
        if (style.surround()) scatter();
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
        if (style.surround()) {
            for (Spark spark : sparks) {
                if (random.nextDouble() < 0.5 * 0.6)
                    spark.template = random.nextInt(ArcPatterns.templates(style).size());
                if (random.nextDouble() < 0.9) spark.age++;
                spark.visible = spark.visible ? random.nextDouble() >= 0.4 * 0.7 : random.nextDouble() < 0.3 * 0.7;
            }
            sparks.removeIf(spark -> spark.age >= SPARK_LIFE);
            if (sparks.isEmpty()) scatter();
        } else {
            if (random.nextDouble() < style.textureWiggle())
                template = random.nextInt(ArcPatterns.templates(style).size());
            if (visible) visible = random.nextDouble() >= style.showWiggle();
            else visible = random.nextDouble() < style.hideWiggle();
        }
        return true;
    }

    private void scatter() {
        Vec3 size = packet.to();
        int templates = ArcPatterns.templates(packet.style()).size();
        for (int i = ArcPatterns.sparkCount(packet.style()); i > 0; i--)
            sparks.add(new Spark(new Vec3((random.nextDouble() - .5) * size.x, (random.nextDouble() - .5) * size.y,
                    (random.nextDouble() - .5) * size.z), templates, random));
    }
}
