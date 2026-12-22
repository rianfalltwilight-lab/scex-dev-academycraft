package com.mohistmc.academy.world.block.entity;

import com.mohistmc.academy.capability.EnergyItemHelper;
import com.mohistmc.academy.config.MachineConfig;
import com.mohistmc.academy.crafting.AcademyRecipeTypes;
import com.mohistmc.academy.crafting.ImagFusorRecipe;
import com.mohistmc.academy.crafting.ImagFusorRecipeInput;
import com.mohistmc.academy.world.AcademyBlockEntities;
import com.mohistmc.academy.world.AcademyFluids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * 想象熔炉方块实体 —— 从 IF 能源网络获取能量。
 * @author Mgazul
 */
public class ImagFusorBlockEntity extends ProcessorBlockEntity {

    public static final int INPUT_SLOT = 0;
    public static final int OUTPUT_SLOT = 1;
    public static final int FLUID_INPUT_SLOT = 2;
    public static final int ENERGY_INPUT_SLOT = 3;
    public static final int EMPTY_UNIT_SLOT = 4;

    private static final int MAX_FLUID = 8000;
    // Legacy 1.0.7 values; live numbers come from machines.imagFusor in the server config
    // and from a recipe's optional "time"/"energy" fields.
    public static final int PROCESSING_DURATION = 120;
    public static final double CONSUME_PER_TICK = 12;
    public static final double MAX_ENERGY = 2000;

    private int processingTime = 0;
    private ImagFusorRecipe processingRecipe;
    private final RecipeManager.CachedCheck<ImagFusorRecipeInput, ImagFusorRecipe> recipeCheck =
            RecipeManager.createCheck(AcademyRecipeTypes.IMAG_FUSOR.get());
    private final FluidTank tank = new FluidTank(MAX_FLUID,
            fs -> fs.getFluid() == AcademyFluids.PHASE_LIQUID.get()) {
        @Override protected void onContentsChanged() { markMachineChanged(); }
    };

    /** 上面放原料和相位液，侧面放电池，下面取成品、空容器和电池。 */
    private final SidedItems items = new SidedItems(
            itemView(new int[]{INPUT_SLOT, FLUID_INPUT_SLOT}, false), itemView(new int[]{ENERGY_INPUT_SLOT}, false),
            itemView(new int[]{OUTPUT_SLOT, EMPTY_UNIT_SLOT, ENERGY_INPUT_SLOT}, true),
            itemView(new int[]{INPUT_SLOT, OUTPUT_SLOT, FLUID_INPUT_SLOT, ENERGY_INPUT_SLOT, EMPTY_UNIT_SLOT}, true));

    public ImagFusorBlockEntity(BlockPos pos, BlockState state) {
        super(AcademyBlockEntities.IMAG_FUSOR.get(), pos, state);
    }

    private IItemHandler itemView(int[] slots, boolean extract) {
        return new MachineAutomationItems(this, slots, this::isValidAutomationInput,
                (slot, stack) -> extract, () -> true);
    }

    public IItemHandler getHandlerForSide(Direction side) {
        return items.get(side);
    }

    @Override
    public int getContainerSize() {
        return 5;
    }

    public int getFluidAmount() { return tank.getFluidAmount(); }
    public int getProcessingTime() { return processingTime; }
    public boolean isWorking() { return processingTime > 0; }
    public int getMaxFluid() { return MAX_FLUID; }
    /** Ticks of the job in progress (recipe "time"), else machines.imagFusor.processTime. */
    public int getProcessingDuration() {
        return processingRecipe != null ? processingRecipe.processTime() : MachineConfig.FUSOR_PROCESS_TIME.get();
    }

    /** Phase-liquid requirement displayed by the original top-centre label. */
    public int getCurrentRecipePhaseLiquid() {
        if (level == null) return 0;
        ItemStack input = getItems().get(INPUT_SLOT);
        if (input.isEmpty()) return 0;
        return recipeCheck.getRecipeFor(new ImagFusorRecipeInput(input), level)
                .map(RecipeHolder::value)
                .map(ImagFusorRecipe::phaseLiquid)
                .orElse(0);
    }

    @Override
    public double getMaxEnergy() {
        return MachineConfig.FUSOR_BUFFER.get();
    }

    @Override
    public double getBandwidth() {
        return MachineConfig.FUSOR_BANDWIDTH.get();
    }

    public void tick() {
        if (level == null || level.isClientSide) return;

        if (PhaseFluidContainers.emptyOne(getItems(), FLUID_INPUT_SLOT, EMPTY_UNIT_SLOT, tank))
            markMachineChanged();

        clampEnergy();
        chargeFromBattery(ENERGY_INPUT_SLOT);

        ItemStack input = getItems().get(INPUT_SLOT);
        ItemStack output = getItems().get(OUTPUT_SLOT);

        if (input.isEmpty()) {
            processingTime = 0;
            processingRecipe = null;
            return;
        }

        ImagFusorRecipe recipe = recipeCheck.getRecipeFor(new ImagFusorRecipeInput(input), level)
                .map(RecipeHolder::value).orElse(null);
        // CachedCheck resolves its last ID in the current RecipeManager and checks
        // matches again. A changed input or datapack replacement starts a new job.
        if (recipe == null && processingRecipe != null && processingRecipe.input().test(input)) {
            // Legacy TileImagFusor.isActionBlocked: the same input item, merely
            // below the recipe count, pauses the job instead of aborting it.
            return;
        }
        if (processingRecipe != null && processingRecipe != recipe) processingTime = 0;
        processingRecipe = recipe;
        if (recipe == null) {
            processingTime = 0;
            return;
        }

        // Legacy updateWork aborted (reset) on missing liquid, missing energy or a
        // different item occupying the output slot.
        if (tank.getFluidAmount() < recipe.phaseLiquid()) {
            processingTime = 0;
            return;
        }

        ItemStack result = recipe.output().copy();
        if (!output.isEmpty() && !output.is(result.getItem())) {
            processingTime = 0;
            return;
        }
        if (!canAcceptOutput(output, result)) {
            // Same output item but no room (or differing components): legacy
            // isActionBlocked kept workProgress paused. Unlike 1.0.7 the paused
            // machine draws no energy.
            return;
        }

        double cost = recipe.energyPerTick();
        if (pullEnergy(cost) != cost) {
            processingTime = 0;
            return;
        }
        processingTime++;
        if (processingTime >= recipe.processTime()) {
            processingTime = 0;
            tank.drain(recipe.phaseLiquid(), IFluidHandler.FluidAction.EXECUTE);
            input.shrink(recipe.inputCount());
            if (output.isEmpty()) {
                getItems().set(OUTPUT_SLOT, result.copy());
            } else {
                output.grow(result.getCount());
            }
            markMachineChanged();
        }
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        if (tag.contains("tank")) {
            tank.readFromNBT(provider, tag.getCompound("tank"));
            FluidStack loaded = tank.getFluid();
            if (!loaded.isEmpty() && !tank.isFluidValid(loaded)) tank.setFluid(FluidStack.EMPTY);
            else if (loaded.getAmount() > MAX_FLUID) tank.setFluid(loaded.copyWithAmount(MAX_FLUID));
        }
        else tank.setFluid(new FluidStack(AcademyFluids.PHASE_LIQUID.get(),
                MachineStateSanitizer.clampAmount(tag.getInt("fluidAmount"), MAX_FLUID)));
        // The recipe (and its "time") is unknown until the first tick; keep any valid progress.
        processingTime = MachineStateSanitizer.clampCounter(tag.getInt("processingTime"), ImagFusorRecipe.MAX_TIME);
        // Keep the legacy saved progress; the first tick binds it to a current
        // matching recipe. Recipe objects are runtime-only and never persisted.
        processingRecipe = null;
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        tag.putInt("fluidAmount", tank.getFluidAmount());
        tag.put("tank", tank.writeToNBT(provider, new CompoundTag()));
        tag.putInt("processingTime", processingTime);
    }

    public FluidTank getFluidTank() { return tank; }

    private boolean isValidAutomationInput(int machineSlot, ItemStack stack) {
        if (stack.isEmpty()) return false;
        return switch (machineSlot) {
            case INPUT_SLOT -> level != null && level.getRecipeManager()
                    .getAllRecipesFor(AcademyRecipeTypes.IMAG_FUSOR.get()).stream()
                    .anyMatch(holder -> holder.value().input().test(stack));
            case FLUID_INPUT_SLOT -> PhaseFluidContainers.isInput(stack);
            case ENERGY_INPUT_SLOT -> EnergyItemHelper.isEnergyItem(stack);
            default -> false;
        };
    }

    public static boolean canAcceptOutput(ItemStack existing, ItemStack result) {
        if (result == null || result.isEmpty() || result.getCount() <= 0
                || result.getCount() > result.getMaxStackSize()) return false;
        if (existing == null || existing.isEmpty()) return true;
        return ItemStack.isSameItemSameComponents(existing, result)
                && existing.getCount() <= existing.getMaxStackSize() - result.getCount();
    }
}
