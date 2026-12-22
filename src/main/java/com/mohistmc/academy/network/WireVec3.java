package com.mohistmc.academy.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.world.phys.Vec3;

/** 特效消息里的坐标：世界坐标用双精度，方向和相对坐标用单精度。 */
final class WireVec3 {
    private WireVec3() {}

    static void writePosition(ByteBuf buffer, Vec3 v) {
        buffer.writeDouble(v.x).writeDouble(v.y).writeDouble(v.z);
    }

    static Vec3 readPosition(ByteBuf buffer) {
        return finite(new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()));
    }

    static void writeOffset(ByteBuf buffer, Vec3 v) {
        buffer.writeFloat((float) v.x).writeFloat((float) v.y).writeFloat((float) v.z);
    }

    static Vec3 readOffset(ByteBuf buffer) {
        return finite(new Vec3(buffer.readFloat(), buffer.readFloat(), buffer.readFloat()));
    }

    static float readFinite(ByteBuf buffer) {
        float value = buffer.readFloat();
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Non-finite effect value");
        return value;
    }

    private static Vec3 finite(Vec3 v) {
        if (!Double.isFinite(v.x) || !Double.isFinite(v.y) || !Double.isFinite(v.z))
            throw new IllegalArgumentException("Non-finite effect position");
        return v;
    }
}
