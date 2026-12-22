package com.mohistmc.academy.skill;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import org.jetbrains.annotations.NotNull;

/** 玩家数据的存档格式。各部分把自己的键直接写在同一层，键名见各自的 save 和 load。 */
public class PlayerAbilityDataCodec implements IAttachmentSerializer<CompoundTag, PlayerAbilityData> {

    public static final PlayerAbilityDataCodec INSTANCE = new PlayerAbilityDataCodec();
    public static final int DATA_VERSION = 4;

    @Override
    public @NotNull PlayerAbilityData read(@NotNull IAttachmentHolder holder, CompoundTag tag, HolderLookup.@NotNull Provider provider) {
        PlayerAbilityData data = new PlayerAbilityData();
        data.load(PlayerAbilityDataMigration.migrate(tag));
        return data;
    }

    @Override
    public CompoundTag write(PlayerAbilityData data, HolderLookup.@NotNull Provider provider) {
        return save(data);
    }

    public static CompoundTag save(PlayerAbilityData data) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("data_version", DATA_VERSION);
        data.save(tag);
        return tag;
    }
}
