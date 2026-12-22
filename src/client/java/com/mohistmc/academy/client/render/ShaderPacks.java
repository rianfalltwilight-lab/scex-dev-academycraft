package com.mohistmc.academy.client.render;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** 玩家有没有开着光影包。Iris 会忽略模组自带的着色器，画面要退回只用原版的画法。 */
public final class ShaderPacks {
    private static final MethodHandle IN_USE = find();

    private ShaderPacks() {}

    private static MethodHandle find() {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            var lookup = MethodHandles.publicLookup();
            Object instance = lookup.findStatic(api, "getInstance", MethodType.methodType(api)).invoke();
            return lookup.findVirtual(api, "isShaderPackInUse", MethodType.methodType(boolean.class)).bindTo(instance);
        } catch (Throwable absent) {
            return null;
        }
    }

    public static boolean active() {
        if (IN_USE == null) return false;
        try {
            return (boolean) IN_USE.invoke();
        } catch (Throwable broken) {
            return true;
        }
    }
}
