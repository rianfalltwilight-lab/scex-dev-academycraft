package com.mohistmc.academy.world.block.entity;

import com.mohistmc.academy.data.DevMachineType;
import com.mohistmc.academy.world.AcademyBlockEntities;
import com.mohistmc.academy.world.block.DevMachineSubBlock;
import com.mohistmc.academy.world.block.IDevStructure;
import com.mohistmc.academy.world.block.IDevSubStructure;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** 开发机子方块：记住属于哪台主机。 */
public class DevMachineSubBlockEntity extends BlockEntity implements IDevSubStructure {
    private UUID structureId;
    private BlockPos mainPos;

    public DevMachineSubBlockEntity(BlockPos pos, BlockState state) {
        super(((DevMachineSubBlock) state.getBlock()).type() == DevMachineType.ADVANCED
                ? AcademyBlockEntities.DEV_ADVANCED_SUB.get() : AcademyBlockEntities.DEV_NORMAL_SUB.get(), pos, state);
    }

    @Override
    public UUID getStructureId() {
        return structureId;
    }

    @Override
    public void setStructureId(UUID structureId) {
        this.structureId = structureId;
        invalidateCapabilities();
        setChanged();
    }

    @Override
    public BlockPos getMainPos() {
        return mainPos;
    }

    @Override
    public void setMainPos(BlockPos mainPos) {
        this.mainPos = mainPos;
        invalidateCapabilities();
        setChanged();
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        if (tag.contains("structureId")) {
            this.structureId = IDevStructure.parseStructureId(tag.getString("structureId"));
        }
        if (tag.contains("mainPos")) {
            this.mainPos = BlockPos.of(tag.getLong("mainPos"));
        }
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        if (structureId != null) {
            tag.putString("structureId", structureId.toString());
        }
        if (mainPos != null) {
            tag.putLong("mainPos", mainPos.asLong());
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide()) level.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }
}
