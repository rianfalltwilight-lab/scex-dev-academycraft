package com.mohistmc.academy.world.block.entity;

import com.mohistmc.academy.capability.EnergyItemHelper;
import com.mohistmc.academy.config.MachineConfig;
import com.mohistmc.academy.crafting.AcademyRecipeTypes;
import com.mohistmc.academy.crafting.MetalFormerRecipes.Mode;
import com.mohistmc.academy.crafting.MetalFormingRecipe;
import com.mohistmc.academy.crafting.MetalFormingRecipeInput;
import com.mohistmc.academy.energy.api.block.IWirelessReceiver;
import com.mohistmc.academy.world.AcademyBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * 金属成型机方块实体 —— 实现 IWirelessReceiver 从无线能源网络获取能量,支持 PLATE/INCISE/ETCH/REFINE 四种模式。
 */
public class MetalFomerBlockEntity extends ProcessorBlockEntity {

    public static final int SLOT_IN = 0;
    public static final int SLOT_OUT = 1;
    public static final int SLOT_BATTERY = 2;

    // Legacy 1.0.7 values; live numbers come from machines.metalFormer in the server config
    // and from a recipe's optional "time"/"energy" fields.
    public static final double MAX_ENERGY = 3000;
    public static final double BANDWIDTH = 50;
    public static final int WORK_TICKS = 60;
    public static final double CONSUME_PER_TICK = 13.3;

    private static final int SEARCH_TICKS = 5;

    private Mode mode = Mode.PLATE;
    private MetalFormingRecipe current;
    private final RecipeManager.CachedCheck<MetalFormingRecipeInput, MetalFormingRecipe> recipeCheck =
            RecipeManager.createCheck(AcademyRecipeTypes.METAL_FORMING.get());
    private ResourceLocation currentRecipeId;
    private int workCounter;

    private boolean clientWorking = false;
    private boolean lastWorking = false;

    /** 上面放原料，侧面放电池，下面取成品和电池。 */
    private final SidedItems items = new SidedItems(
            itemView(new int[]{SLOT_IN}, false), itemView(new int[]{SLOT_BATTERY}, false),
            itemView(new int[]{SLOT_OUT, SLOT_BATTERY}, true), itemView(new int[]{SLOT_IN, SLOT_OUT, SLOT_BATTERY}, true));

    public MetalFomerBlockEntity(BlockPos pos, BlockState state) {
        super(AcademyBlockEntities.METAL_FORMER.get(), pos, state);
    }

    private IItemHandler itemView(int[] slots, boolean extract) {
        return new MachineAutomationItems(this, slots, (slot, stack) -> isSlotValid(level, slot, stack),
                (slot, stack) -> extract, () -> true);
    }

    /** 供 RegisterCapabilitiesEvent 按朝向返回物品栏能力 */
    public IItemHandler getHandlerForSide(Direction side) {
        return items.get(side);
    }

    @Override
    public int getContainerSize() {
        return 3;
    }

    public static boolean isSlotValid(Level level, int slot, ItemStack stack) {
        return switch (slot) {
            case SLOT_IN -> isValidInput(level, stack);
            case SLOT_OUT -> false;
            default -> EnergyItemHelper.isEnergyItem(stack);
        };
    }

    /** 遍历数据驱动配方，检查物品是否为任何配方的输入 */
    private static boolean isValidInput(Level level, ItemStack stack) {
        if (level == null || stack.isEmpty()) return false;
        for (RecipeHolder<MetalFormingRecipe> holder : level.getRecipeManager().getAllRecipesFor(AcademyRecipeTypes.METAL_FORMING.get())) {
            if (holder.value().matchesItem(stack)) return true;
        }
        return false;
    }

    public Mode getMode() { return mode; }

    public MetalFormingRecipe getCurrentRecipe() { return current; }

    public boolean isWorkInProgress() {
        return current != null && !isActionBlocked();
    }

    public double getWorkProgress() {
        return isWorkInProgress() ? Math.min(1.0, (double) workCounter / current.processTime()) : 0;
    }

    public boolean isClientWorking() { return clientWorking; }

    @Override
    public double getMaxEnergy() {
        return MachineConfig.FORMER_BUFFER.get();
    }

    @Override
    public double getBandwidth() {
        return MachineConfig.FORMER_BANDWIDTH.get();
    }

    public void cycleMode(int delta) {
        int next = mode.ordinal() + delta;
        if (next >= Mode.values().length) next = 0;
        else if (next < 0) next = Mode.values().length - 1;
        mode = Mode.values()[next];

        current = null;
        workCounter = 0;
        markMachineChanged();
    }

    public void serverTick() {
        if (level == null || level.isClientSide) return;
        clampEnergy();

        // A datapack reload can replace the manager's recipe object while a
        // job is in progress. Re-resolve before debiting or producing output.
        if (current != null && (currentRecipeId == null || level.getRecipeManager().byKey(currentRecipeId)
                .map(RecipeHolder::value).orElse(null) != current)) {
            current = null;
            workCounter = 0;
        }
        if (current != null) {
            double cost = current.energyPerTick();
            if (!isActionBlocked() && pullEnergy(cost) == cost) {
                ++workCounter;
                if (workCounter >= current.processTime()) {
                    finishJob();
                }
            } else {
                current = null;
                workCounter = 0;
            }
        } else {
            if (++workCounter >= SEARCH_TICKS) {
                var selected = recipeCheck.getRecipeFor(
                        new MetalFormingRecipeInput(getItems().get(SLOT_IN), mode), level)
                        .orElse(null);
                current = selected == null ? null : selected.value();
                currentRecipeId = selected == null ? null : selected.id();
                workCounter = 0;
            }
        }

        chargeFromBattery(SLOT_BATTERY);

        boolean w = isWorkInProgress();
        if (w != lastWorking) {
            lastWorking = w;
            clientWorking = w;
            markMachineChanged();
            level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
    }

    private void finishJob() {
        ItemStack in = getItems().get(SLOT_IN);
        ItemStack out = getItems().get(SLOT_OUT);
        ItemStack result = current.getOutput(level.registryAccess());

        in.shrink(current.getInputCount());
        if (in.getCount() == 0) {
            getItems().set(SLOT_IN, ItemStack.EMPTY);
        }
        if (out.isEmpty()) {
            getItems().set(SLOT_OUT, result);
        } else {
            out.grow(result.getCount());
        }
        current = null;
        workCounter = 0;
        markMachineChanged();
    }

    public boolean isActionBlocked() {
        if (current == null) return true;
        ItemStack in = getItems().get(SLOT_IN);
        ItemStack out = getItems().get(SLOT_OUT);
        if (!current.matchesItem(in) || in.getCount() < current.getInputCount()) return true;

        ItemStack result = current.getOutput(level.registryAccess());
        if (result.isEmpty()) return true;
        return !ImagFusorBlockEntity.canAcceptOutput(out, result);
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        if (tag.contains("mode")) mode = Mode.byOrdinal(tag.getInt("mode"));
        if (tag.contains("workCounter")) workCounter = tag.getInt("workCounter");
        if (tag.contains("working")) clientWorking = tag.getBoolean("working");
        // current 配方不持久化，tick 时由 RecipeManager 重新查找
        current = null;
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        tag.putInt("mode", mode.ordinal());
        tag.putInt("workCounter", workCounter);
        tag.putBoolean("working", lastWorking);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        CompoundTag tag = super.getUpdateTag(provider);
        tag.putBoolean("working", lastWorking);
        tag.putInt("mode", mode.ordinal());
        return tag;
    }
}
