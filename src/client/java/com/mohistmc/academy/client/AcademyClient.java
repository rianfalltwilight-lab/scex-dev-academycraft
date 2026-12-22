package com.mohistmc.academy.client;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.client.sound.MachineLoopSoundManager;
import com.mohistmc.academy.world.block.MachineClientTick;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** 客户端入口。公共代码需要客户端做的事都在这里接上，它自己不引用客户端的类。 */
@Mod(value = AcademyCraft.MODID, dist = Dist.CLIENT)
public final class AcademyClient {
    public AcademyClient(ModContainer container) {
        ClientPacketBridge.register();
        MachineClientTick.install(MachineLoopSoundManager::tick);
        // 模组列表里的“配置”按钮打开 NeoForge 自带的配置界面。
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
}
