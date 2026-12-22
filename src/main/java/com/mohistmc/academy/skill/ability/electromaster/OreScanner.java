package com.mohistmc.academy.skill.ability.electromaster;

import com.mohistmc.academy.AcademyCraft;
import com.mohistmc.academy.network.MineDetectResultPacket;
import com.mohistmc.academy.skill.ability.LoadedRaycast;
import com.mohistmc.academy.world.AcademyBlocks;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.neoforged.neoforge.common.Tags;

/**
 * 为 {@link MineDetectEffect} 查找玩家周围的矿物，技能持续期间每秒扫描四次。
 * 判断一个方块是不是矿物要查十几个标签，因此每次扫描中每种方块状态只判断一次，
 * 调色板里没有矿物的区段直接跳过。
 */
public final class OreScanner {
    /** 1.12.2 最终提交 22b5be7b 把 WorldUtils 的结果上限提高到 8400。 */
    static final int MAX_ORES = 8400;
    public static final TagKey<Block> MINE_DETECTABLE = tag("mine_detectable");
    public static final TagKey<Block> MINE_DETECT_EXCLUDED = tag("mine_detect_excluded");
    private static final int UNSEEN = -2, NOT_ORE = -1;

    private final boolean advanced;
    /** 本次扫描遇到的每种状态对应的标记颜色，不是矿物则为 {@link #NOT_ORE}。 */
    private final Reference2IntOpenHashMap<BlockState> colours = new Reference2IntOpenHashMap<>();

    private OreScanner(boolean advanced) {
        this.advanced = advanced;
        colours.defaultReturnValue(UNSEEN);
    }

    private static TagKey<Block> tag(String path) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(AcademyCraft.MODID, path));
    }

    /**
     * 返回玩家精确位置 {@code range} 格内的矿物，顺序与 WorldUtils 相同（x、y、z），最多
     * {@link #MAX_ORES} 个。未加载的区块直接跳过，绝不触发加载。
     */
    public static List<MineDetectResultPacket.Entry> scan(ServerPlayer player, float range, boolean advanced) {
        return new OreScanner(advanced).scan(player.serverLevel(), player.getX(), player.getY(), player.getZ(), range);
    }

    private List<MineDetectResultPacket.Entry> scan(ServerLevel level, double centerX, double centerY,
                                                    double centerZ, float range) {
        int minX = Mth.floor(centerX - range), maxX = Mth.ceil(centerX + range);
        int minY = Math.max(Mth.floor(centerY - range), level.getMinBuildHeight());
        int maxY = Math.min(Mth.ceil(centerY + range), level.getMaxBuildHeight() - 1);
        int minZ = Mth.floor(centerZ - range), maxZ = Mth.ceil(centerZ + range);
        if (minY > maxY) return List.of();
        int chunkX = minX >> 4, sectionY = minY >> 4, chunkZ = minZ >> 4;
        LevelChunkSection[][][] sections = oreSections(level, chunkX, maxX >> 4, sectionY, maxY >> 4, chunkZ, maxZ >> 4);
        List<MineDetectResultPacket.Entry> found = new ArrayList<>();
        double rangeSq = range * range;
        BlockState lastState = null;
        int lastColour = NOT_ORE;
        for (int x = minX; x <= maxX; x++) {
            double dx = x - centerX, dxSq = dx * dx;
            if (dxSq > rangeSq) continue;
            LevelChunkSection[][] slice = sections[(x >> 4) - chunkX];
            for (int y = minY; y <= maxY; y++) {
                double dy = y - centerY, dxySq = dxSq + dy * dy;
                if (dxySq > rangeSq) continue;
                LevelChunkSection[] row = slice[(y >> 4) - sectionY];
                for (int z = minZ; z <= maxZ; z++) {
                    LevelChunkSection section = row[(z >> 4) - chunkZ];
                    if (section == null) {
                        z |= 15;
                        continue;
                    }
                    double dz = z - centerZ;
                    if (dxySq + dz * dz > rangeSq) continue;
                    BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
                    if (state != lastState) {
                        lastState = state;
                        lastColour = colour(state);
                    }
                    if (lastColour == NOT_ORE) continue;
                    found.add(new MineDetectResultPacket.Entry(new BlockPos(x, y, z), lastColour));
                    if (found.size() == MAX_ORES) return List.copyOf(found);
                }
            }
        }
        return List.copyOf(found);
    }

    /** 按 x、y、z 索引的区段；调色板里没有矿物的为 null。 */
    private LevelChunkSection[][][] oreSections(ServerLevel level, int minX, int maxX, int minY, int maxY,
                                                int minZ, int maxZ) {
        LevelChunkSection[][][] sections =
                new LevelChunkSection[maxX - minX + 1][maxY - minY + 1][maxZ - minZ + 1];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (!LoadedRaycast.isLoaded(level, pos.set(x << 4, minY << 4, z << 4))) continue;
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (int y = minY; y <= maxY; y++) {
                    LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(y));
                    if (!section.hasOnlyAir() && section.maybeHas(state -> colour(state) != NOT_ORE))
                        sections[x - minX][y - minY][z - minZ] = section;
                }
            }
        }
        return sections;
    }

    private int colour(BlockState state) {
        int colour = colours.getInt(state);
        if (colour == UNSEEN) {
            colour = !isOre(state) ? NOT_ORE : !advanced ? 0 : ElectromasterRules.mineDetectColorLevel(
                    state.is(BlockTags.INCORRECT_FOR_WOODEN_TOOL), state.is(BlockTags.INCORRECT_FOR_STONE_TOOL));
            colours.put(state, colour);
        }
        return colour;
    }

    /**
     * 旧版 isOreBlock：BlockOre、红石矿石或矿物词典里的 "ore*" 条目，即所有原版和模组矿物。
     * 现代对应的是 c:ores 标签。
     */
    public static boolean isOre(BlockState state) {
        if (state.isAir() || state.is(MINE_DETECT_EXCLUDED)) return false;
        return state.is(MINE_DETECTABLE)
                || state.is(Tags.Blocks.ORES)
                || state.is(BlockTags.COAL_ORES)
                || state.is(BlockTags.IRON_ORES)
                || state.is(BlockTags.COPPER_ORES)
                || state.is(BlockTags.GOLD_ORES)
                || state.is(BlockTags.REDSTONE_ORES)
                || state.is(BlockTags.LAPIS_ORES)
                || state.is(BlockTags.DIAMOND_ORES)
                || state.is(BlockTags.EMERALD_ORES)
                || state.is(AcademyBlocks.CRYSTAL_ORE.get())
                || state.is(AcademyBlocks.IMAGSIL_ORE.get())
                || state.is(AcademyBlocks.RESO_ORE.get());
    }
}
