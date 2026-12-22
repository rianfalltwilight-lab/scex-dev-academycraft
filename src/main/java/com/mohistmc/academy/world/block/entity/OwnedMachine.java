package com.mohistmc.academy.world.block.entity;

import java.util.UUID;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/** 有主人的机器：只有主人和管理员能改设置。谁能做什么由 {@link MachineOwnership} 统一决定。 */
public interface OwnedMachine {
    /** 没有主人时返回 {@code null}，例如用命令放置的机器或很旧的存档。 */
    @Nullable
    UUID getOwnerUUID();

    /** 放置或认领时记下主人；调用者负责检查权限。 */
    void assignOwner(Player owner);

    default boolean isOwner(@Nullable Player player) {
        return player != null && player.getUUID().equals(getOwnerUUID());
    }

    default boolean canManage(@Nullable Player player) {
        return MachineOwnership.canManage(getOwnerUUID(), player);
    }

    /** 没有主人的机器只能由管理员右键认领，不会随便归第一个访客。 */
    default boolean claimLegacyOwnerIfAbsent(Player player) {
        if (!MachineOwnership.canClaimLegacy(getOwnerUUID(), player)) return false;
        assignOwner(player);
        if (this instanceof BlockEntity machine && machine.getLevel() != null && !machine.getLevel().isClientSide()) {
            machine.getLevel().sendBlockUpdated(machine.getBlockPos(), machine.getBlockState(),
                    machine.getBlockState(), Block.UPDATE_CLIENTS);
        }
        return true;
    }
}
