package com.mohistmc.academy.network;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.handling.IPayloadHandler;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 服务端发给客户端的包，两边都要注册，但只有客户端会处理。公共代码看不到客户端的类，
 * 所以处理方法由客户端入口先登记在这里，注册时再取出来。处理方法都在主线程运行。
 */
public final class ClientPayloads {
    private static final Map<CustomPacketPayload.Type<?>, IPayloadHandler<?>> HANDLERS = new ConcurrentHashMap<>();

    private ClientPayloads() {}

    public static <T extends CustomPacketPayload> void handle(CustomPacketPayload.Type<T> type, IPayloadHandler<T> handler) {
        if (HANDLERS.putIfAbsent(type, handler) != null) throw new IllegalStateException("Second handler for " + type.id());
    }

    /** 客户端漏登记处理方法时，启动就会报错。 */
    @SuppressWarnings("unchecked")
    public static <T extends CustomPacketPayload> void register(PayloadRegistrar registrar, CustomPacketPayload.Type<T> type,
                                                                StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
        IPayloadHandler<T> handler = (IPayloadHandler<T>) HANDLERS.get(type);
        if (handler == null) {
            if (FMLEnvironment.dist.isClient()) throw new IllegalStateException("No client handler for " + type.id());
            handler = (payload, context) -> {};
        }
        registrar.playToClient(type, codec, handler);
    }
}
