package com.mohistmc.academy.client.effect;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

/** 由客户端自己推进和绘制的一个特效；服务端只发过一条消息。 */
abstract class WorldEffect {
    /** 已经播放的 tick 数。 */
    int age;

    /** 推进一 tick；返回 false 表示播完了。 */
    abstract boolean tick(ClientLevel level);

    abstract boolean visible(Frustum frustum, float partial);

    abstract void draw(EffectCanvas canvas, float partial);

    /** 固定在世界里、到时间就消失的特效。 */
    abstract static class Fixed extends WorldEffect {
        final int life;
        private final AABB bounds;
        private float born = Float.NaN;

        Fixed(int life, AABB bounds) {
            this.life = life;
            this.bounds = bounds;
        }

        @Override
        boolean tick(ClientLevel level) { return ++age < life; }

        @Override
        final boolean visible(Frustum frustum, float partial) { return frustum.isVisible(bounds); }

        /**
         * 从第一次画出来那一帧算起的时间。消息可能在一 tick 里的任何时候到，直接用 {@code age} 会吃掉最多一 tick，
         * 而定格总共不到两 tick。一开始不在画面里的按正常时间走。
         */
        final float clock(float partial) {
            float now = age + partial;
            if (Float.isNaN(born)) born = Math.min(now, 1);
            return now - born;
        }
    }

    /** 跟着一个实体的特效；主人死了或离开视野就结束，再看见时服务端会重新发来。 */
    abstract static class Attached extends WorldEffect {
        final int id;
        final Entity owner;
        private final double radius;

        Attached(int id, Entity owner, int age, double radius) {
            this.id = id;
            this.owner = owner;
            this.age = age;
            this.radius = radius;
        }

        @Override
        boolean tick(ClientLevel level) {
            age++;
            return owner.isAlive();
        }

        /** 服务端叫停；返回 true 表示还要淡出一会儿。 */
        boolean stop() { return false; }

        @Override
        final boolean visible(Frustum frustum, float partial) {
            return frustum.isVisible(AABB.ofSize(owner.getPosition(partial), 0, 0, 0).inflate(radius));
        }
    }
}
