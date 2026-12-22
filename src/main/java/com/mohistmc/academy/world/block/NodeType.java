package com.mohistmc.academy.world.block;

import com.mohistmc.academy.config.MachineConfig;
import com.mohistmc.academy.world.AcademyBlockEntities;
import com.mohistmc.academy.world.AcademyMenus;
import com.mohistmc.academy.world.block.entity.NodeBlockEntity;
import com.mohistmc.academy.world.menu.NodeMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** 三种无线节点。它们的行为完全一样，只有数值和登记的类型不同。 */
public enum NodeType {
    BASIC("block.academy.node_basic"),
    STANDARD("block.academy.node_standard"),
    ADVANCED("block.academy.node_advanced");

    public final String titleKey;

    NodeType(String titleKey) {
        this.titleKey = titleKey;
    }

    /** 服务端配置 {@code machines.node.<等级>}。 */
    public MachineConfig.NodeTier config() {
        return switch (this) {
            case BASIC -> MachineConfig.NODE_BASIC;
            case STANDARD -> MachineConfig.NODE_STANDARD;
            case ADVANCED -> MachineConfig.NODE_ADVANCED;
        };
    }

    public BlockEntityType<NodeBlockEntity> blockEntityType() {
        return switch (this) {
            case BASIC -> AcademyBlockEntities.NODE_BASIC.get();
            case STANDARD -> AcademyBlockEntities.NODE_STANDARD.get();
            case ADVANCED -> AcademyBlockEntities.NODE_ADVANCED.get();
        };
    }

    public MenuType<NodeMenu> menuType() {
        return switch (this) {
            case BASIC -> AcademyMenus.NODE_BASIC.get();
            case STANDARD -> AcademyMenus.NODE_STANDARD_MENU.get();
            case ADVANCED -> AcademyMenus.NODE_ADVANCED_MENU.get();
        };
    }
}
