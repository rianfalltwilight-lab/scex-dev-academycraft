package com.mohistmc.academy.world.block;

import com.mohistmc.academy.data.DevMachineType;
import com.mohistmc.academy.energy.impl.WirelessSystem;
import com.mohistmc.academy.network.DevLearningSessionManager;
import com.mohistmc.academy.network.DevNetworkReturn;
import com.mohistmc.academy.network.LearnSkillPacket;
import com.mohistmc.academy.network.OpenDevGuiPacket;
import com.mohistmc.academy.utils.LoadedChunks;
import com.mohistmc.academy.utils.SafePayloadSender;
import com.mohistmc.academy.world.AcademyBlocks;
import com.mohistmc.academy.world.block.entity.DevMachineBlockEntity;
import com.mohistmc.academy.world.menu.DevMachineMenu;
import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** 能力开发机的主方块，普通和高级共用。结构由 DevMachineBlockItem 一次放好，这里不负责放置。 */
public class DevMachineBlock extends HorizontalMachineBlock implements IDevMachine {
    public record SubBlockPos(int dx, int dy, int dz) {}

    /** 朝南时子方块相对主方块的位置。 */
    private static final List<SubBlockPos> SUB_BLOCKS = List.of(
            new SubBlockPos(0, 1, 0),
            new SubBlockPos(0, 0, 1), new SubBlockPos(0, 1, 1), new SubBlockPos(0, 2, 1),
            new SubBlockPos(0, 0, 2), new SubBlockPos(0, 1, 2), new SubBlockPos(0, 2, 2));
    private static final Map<Direction, List<SubBlockPos>> ROTATED = new EnumMap<>(Direction.class);

    static {
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            ROTATED.put(direction, SUB_BLOCKS.stream().map(sub -> rotateSouth(sub, direction)).toList());
        }
    }

    private final DevMachineType type;

    /** @param type {@link DevMachineType#NORMAL} 或 {@link DevMachineType#ADVANCED} */
    public DevMachineBlock(DevMachineType type, Properties properties) {
        super(properties, titleKey(type), (windowId, inventory, opening) -> new DevMachineMenu(type, windowId, inventory, opening));
        this.type = type;
    }

    static String titleKey(DevMachineType type) {
        return type == DevMachineType.ADVANCED ? "block.academy.dev_advanced" : "block.academy.dev_normal";
    }

    public DevMachineType type() {
        return type;
    }

    @Override
    protected MapCodec<DevMachineBlock> codec() {
        return simpleCodec(properties -> new DevMachineBlock(type, properties));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DevMachineBlockEntity(pos, state);
    }

    public List<SubBlockPos> getRotatedSubBlocks(Direction direction) {
        return ROTATED.get(direction);
    }

    private static SubBlockPos rotateSouth(SubBlockPos s, Direction direction) {
        return switch (direction) {
            case NORTH -> new SubBlockPos(-s.dx, s.dy, -s.dz);
            case EAST -> new SubBlockPos(s.dz, s.dy, -s.dx);
            case WEST -> new SubBlockPos(-s.dz, s.dy, s.dx);
            default -> s;
        };
    }

    private List<BlockPos> subPositions(BlockPos pos, BlockState state) {
        List<BlockPos> result = new ArrayList<>(SUB_BLOCKS.size());
        for (SubBlockPos sub : getRotatedSubBlocks(state.getValue(FACING).getOpposite())) {
            result.add(pos.offset(sub.dx, sub.dy, sub.dz));
        }
        return result;
    }

    public final Block getStructureSubBlock() {
        return type == DevMachineType.ADVANCED ? AcademyBlocks.DEV_ADVANCED_SUB.get() : AcademyBlocks.DEV_NORMAL_SUB.get();
    }

    @Override
    protected void open(BlockState state, Level level, BlockPos pos, ServerPlayer player, @Nullable BlockEntity machine) {
        openDeveloper(player, pos, true);
    }

    /** Opens the developer skill tree with a new session, as a right-click does. */
    public static boolean openDeveloper(ServerPlayer player, BlockPos pos, boolean closeContainer) {
        if (!(player.level().getBlockEntity(pos) instanceof DevMachineBlockEntity machine)) return false;
        // Builds made before the 1.0.7 workflow restoration exposed two
        // non-legacy staging slots on the advanced developer. Return those items
        // before the now slotless developer UI opens so upgrading a world never
        // strands or deletes a coil/factor.
        machine.returnLegacyStagingItems(player);

        // AcademyCraft 1.0.7 entered DeveloperUI directly.  The container
        // menus are retained only for the authenticated wireless page;
        // making them the normal entry point produced the duplicate,
        // mostly blank developer screens seen in 0.0.10.
        // Close any previous server container before sending the client-
        // only skill tree. Otherwise a rapid machine transition can send
        // the old menu's close packet after OpenDevGuiPacket and erase the
        // freshly opened developer screen.
        if (closeContainer) {
            // This opening supersedes any pending return from the wireless page.
            DevNetworkReturn.forget(player);
            player.closeContainer();
        }
        LearnSkillPacket.syncToClient(player);
        UUID nonce = DevLearningSessionManager.issue(player, machine.type(), Optional.of(pos));
        var connection = WirelessSystem.getUserConnection(player.serverLevel(), machine);
        String nodeName = connection != null && !connection.isDisposed() && connection.getNode() != null
                ? connection.getNode().getNodeName() : "";
        SafePayloadSender.send(player, new OpenDevGuiPacket(machine.type().ordinal(),
                machine.getEnergyStored(), machine.getMaxEnergyStored(), Optional.of(pos), nonce, nodeName));
        return true;
    }

    public final boolean initializeStructure(Level level, BlockPos pos, List<BlockPos> targets) {
        BlockEntity mainBe = level.getBlockEntity(pos);
        if (!(mainBe instanceof IDevStructure mainStructure)) return false;

        // Validate every participant before publishing the shared UUID.  If a
        // protection/listener removes a proxy block entity during placement,
        // partially assigned UUIDs would make that proxy's onRemove callback
        // treat rollback as a real structure teardown and materialize a main
        // machine item.  The placement snapshots can then roll back safely
        // because no proxy is linked until the whole footprint is valid.
        List<IDevSubStructure> subStructures = new ArrayList<>(targets.size());
        for (BlockPos target : targets) {
            BlockEntity subBe = level.getBlockEntity(target);
            if (!(subBe instanceof IDevSubStructure subStructure)) return false;
            subStructures.add(subStructure);
        }

        UUID id = UUID.randomUUID();
        mainStructure.setStructureId(id);
        for (IDevSubStructure subStructure : subStructures) {
            subStructure.setStructureId(id);
            subStructure.setMainPos(pos);
        }
        return true;
    }

    @Override
    protected void removed(BlockState state, ServerLevel level, BlockPos pos, @Nullable BlockEntity machine) {
        UUID mainId = machine instanceof IDevStructure main ? main.getStructureId() : null;
        for (BlockPos subPos : subPositions(pos, state)) {
            if (LoadedChunks.contains(level, subPos)
                    && level.getBlockEntity(subPos) instanceof IDevSubStructure sub
                    && pos.equals(sub.getMainPos()) && (mainId == null || mainId.equals(sub.getStructureId()))) {
                level.destroyBlock(subPos, false);
            }
        }
    }

    /** 整个结构都放得下才允许放置。 */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        for (BlockPos subPos : subPositions(context.getClickedPos(), state)) {
            if (!LoadedChunks.contains(context.getLevel(), subPos) || !context.getLevel().isEmptyBlock(subPos)) {
                return null;
            }
        }
        return state;
    }

    /** 加载后检查一次结构；缺了子方块就整台拆掉。 */
    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof IDevStructure main) || main.getStructureId() == null) return;
        List<BlockPos> parts = subPositions(pos, state);
        for (BlockPos part : parts) {
            if (!LoadedChunks.contains(level, part)) {
                level.scheduleTick(pos, this, 20);
                return;
            }
        }
        for (BlockPos part : parts) {
            if (!(level.getBlockEntity(part) instanceof IDevSubStructure sub)
                    || DevMachineSubBlock.validatedMainForProxy(level, part, getStructureSubBlock(), sub) != main) {
                level.destroyBlock(pos, true);
                return;
            }
        }
    }
}
