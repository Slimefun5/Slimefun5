package me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;

import org.apache.commons.lang.Validate;
import org.bukkit.Location;
import org.bukkit.Material;
import com.cryptomorin.xseries.XMaterial;
import org.bukkit.block.Block;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import me.mrCookieSlime.Slimefun.api.inventory.InventoryFit;
import io.github.bakedlibs.dough.items.CustomItemStack;
import io.github.thebusybiscuit.slimefun5.api.SlimefunAddon;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.ItemState;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.attributes.EnergyNetComponent;
import io.github.thebusybiscuit.slimefun5.core.attributes.MachineProcessHolder;
import io.github.thebusybiscuit.slimefun5.core.handlers.BlockBreakHandler;
import io.github.thebusybiscuit.slimefun5.core.machines.MachineProcessor;
import io.github.thebusybiscuit.slimefun5.core.machines.VersionItemForms;
import io.github.thebusybiscuit.slimefun5.core.networks.energy.EnergyNetComponentType;
import io.github.thebusybiscuit.slimefun5.implementation.handlers.SimpleBlockBreakHandler;
import io.github.thebusybiscuit.slimefun5.implementation.operations.CraftingOperation;
import io.github.thebusybiscuit.slimefun5.utils.ChestMenuUtils;
import io.github.thebusybiscuit.slimefun5.utils.SlimefunUtils;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.MaterialCompat;
import io.github.thebusybiscuit.slimefun5.utils.itemstack.ItemStackWrapper;

import me.mrCookieSlime.CSCoreLibPlugin.Configuration.Config;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.interfaces.InventoryBlock;
import me.mrCookieSlime.Slimefun.Objects.handlers.BlockTicker;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;

// TODO: Replace this with "AbstractContainer" and "AbstractElectricalMachine" classes.
public abstract class AContainer extends SlimefunItem implements InventoryBlock, EnergyNetComponent, MachineProcessHolder<CraftingOperation> {

    private static final int[] BORDER = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 13, 31, 36, 37, 38, 39, 40, 41, 42, 43, 44 };
    private static final int[] BORDER_IN = { 9, 10, 11, 12, 18, 21, 27, 28, 29, 30 };
    private static final int[] BORDER_OUT = { 14, 15, 16, 17, 23, 26, 32, 33, 34, 35 };

    /**
     * @implNote Copy-on-write because the async machine ticker iterates it while an addon may still register a recipe
     *           on the main thread; registering is rare and the per-tick search then iterates without a lock.
     */
    protected final List<MachineRecipe> recipes = new CopyOnWriteArrayList<>();
    private final MachineProcessor<CraftingOperation> processor = new MachineProcessor<>(this);

    private int energyConsumedPerTick = -1;
    private int energyCapacity = -1;
    private int processingSpeed = -1;

    @ParametersAreNonnullByDefault
    protected AContainer(ItemGroup itemGroup, SlimefunItemStack item, RecipeType recipeType, ItemStack[] recipe) {
        super(itemGroup, item, recipeType, recipe);

        processor.setProgressBar(getProgressBar());
        createHeaderlessPreset(this, getInventoryTitle(), this::constructMenu);

        addItemHandler(onBlockBreak());
    }

    @Nonnull
    protected BlockBreakHandler onBlockBreak() {
        return new SimpleBlockBreakHandler() {

            @Override
            public void onBlockBreak(Block b) {
                BlockMenu inv = BlockStorage.getInventory(b);

                if (inv != null) {
                    inv.dropItems(b.getLocation(), getInputSlots());
                    inv.dropItems(b.getLocation(), getOutputSlots());
                }

                processor.endOperation(b);
            }

        };
    }

    @ParametersAreNonnullByDefault
    protected AContainer(ItemGroup itemGroup, SlimefunItemStack item, RecipeType recipeType, ItemStack[] recipe, ItemStack recipeOutput) {
        this(itemGroup, item, recipeType, recipe);
        this.recipeOutput = recipeOutput;
    }

    @Override
    public MachineProcessor<CraftingOperation> getMachineProcessor() {
        return processor;
    }

    protected void constructMenu(BlockMenuPreset preset) {
        for (int i : BORDER) {
            preset.addItem(i, ChestMenuUtils.getBackground(), ChestMenuUtils.getEmptyClickHandler());
        }

        for (int i : BORDER_IN) {
            preset.addItem(i, ChestMenuUtils.getInputSlotTexture(), ChestMenuUtils.getEmptyClickHandler());
        }

        for (int i : BORDER_OUT) {
            preset.addItem(i, ChestMenuUtils.getOutputSlotTexture(), ChestMenuUtils.getEmptyClickHandler());
        }

        preset.addItem(22, CustomItemStack.create(XMaterial.BLACK_STAINED_GLASS_PANE.parseMaterial(), " "), ChestMenuUtils.getEmptyClickHandler());

        for (int i : getOutputSlots()) {
            preset.addMenuClickHandler(i, ChestMenuUtils.getDefaultOutputHandler());
        }
    }

    /**
     * This method returns the title that is used for the {@link Inventory} of an
     * {@link AContainer} that has been opened by a Player.
     *
     * Override this method to set the title.
     *
     * @return The title of the {@link Inventory} of this {@link AContainer}
     */
    @Nonnull
    public String getInventoryTitle() {
        return getItemName();
    }

    /**
     * This method returns the {@link ItemStack} that this {@link AContainer} will
     * use as a progress bar.
     *
     * Override this method to set the progress bar.
     *
     * @return The {@link ItemStack} to use as the progress bar
     */
    public abstract ItemStack getProgressBar();

    /**
     * This method returns the max amount of electricity this machine can hold.
     *
     * @return The max amount of electricity this Block can store.
     */
    @Override
    public int getCapacity() {
        return energyCapacity;
    }

    /**
     * This method returns the amount of energy that is consumed per operation.
     *
     * @return The rate of energy consumption
     */
    public int getEnergyConsumption() {
        return energyConsumedPerTick;
    }

    /**
     * This method returns the speed at which this machine will operate.
     * This can be implemented on an instantiation-level to create different tiers
     * of machines.
     *
     * @return The speed of this machine
     */
    public int getSpeed() {
        return processingSpeed;
    }

    /**
     * This sets the energy capacity for this machine.
     * This method <strong>must</strong> be called before registering the item
     * and only before registering.
     *
     * @param capacity
     *            The amount of energy this machine can store
     *
     * @return This method will return the current instance of {@link AContainer}, so that can be chained.
     */
    public final AContainer setCapacity(int capacity) {
        Validate.isTrue(capacity > 0, "The capacity must be greater than zero!");

        if (getState() == ItemState.UNREGISTERED) {
            this.energyCapacity = capacity;
            return this;
        } else {
            throw new IllegalStateException("You cannot modify the capacity after the Item was registered.");
        }
    }

    /**
     * This sets the speed of this machine.
     *
     * @param speed
     *            The speed multiplier for this machine, must be above zero
     *
     * @return This method will return the current instance of {@link AContainer}, so that can be chained.
     */
    public final AContainer setProcessingSpeed(int speed) {
        Validate.isTrue(speed > 0, "The speed must be greater than zero!");

        this.processingSpeed = speed;
        return this;
    }

    /**
     * This method sets the energy consumed by this machine per tick.
     *
     * @param energyConsumption
     *            The energy consumed per tick
     *
     * @return This method will return the current instance of {@link AContainer}, so that can be chained.
     */
    public final AContainer setEnergyConsumption(int energyConsumption) {
        Validate.isTrue(energyConsumption > 0, "The energy consumption must be greater than zero!");
        Validate.isTrue(energyCapacity > 0, "You must specify the capacity before you can set the consumption amount.");
        Validate.isTrue(energyConsumption <= energyCapacity, "The energy consumption cannot be higher than the capacity (" + energyCapacity + ')');

        this.energyConsumedPerTick = energyConsumption;
        return this;
    }

    @Override
    public void register(@Nonnull SlimefunAddon addon) {
        this.addon = addon;

        if (getCapacity() <= 0) {
            warn("The capacity has not been configured correctly. The Item was disabled.");
            warn("Make sure to call '" + getClass().getSimpleName() + "#setEnergyCapacity(...)' before registering!");
        }

        if (getEnergyConsumption() <= 0) {
            warn("The energy consumption has not been configured correctly. The Item was disabled.");
            warn("Make sure to call '" + getClass().getSimpleName() + "#setEnergyConsumption(...)' before registering!");
        }

        if (getSpeed() <= 0) {
            warn("The processing speed has not been configured correctly. The Item was disabled.");
            warn("Make sure to call '" + getClass().getSimpleName() + "#setProcessingSpeed(...)' before registering!");
        }

        if (getCapacity() > 0 && getEnergyConsumption() > 0 && getSpeed() > 0) {
            super.register(addon);
        }

        // Fixes #3429 - Initialize Item Settings before recipes
        registerDefaultRecipes();
    }

    /**
     * This method returns an internal identifier that is used to identify this {@link AContainer}
     * and its recipes.
     *
     * When adding recipes to an {@link AContainer} we will use this identifier to
     * identify all instances of the same {@link AContainer}.
     * This way we can add the recipes to all instances of the same machine.
     *
     * <strong>This method will be deprecated and replaced in the future</strong>
     *
     * @return The identifier of this machine
     */
    @Nonnull
    public abstract String getMachineIdentifier();

    /**
     * This method registers all default recipes for this machine.
     */
    protected void registerDefaultRecipes() {
        // Override this method to register your machine recipes
    }

    public List<MachineRecipe> getMachineRecipes() {
        return recipes;
    }

    public List<ItemStack> getDisplayRecipes() {
        List<ItemStack> displayRecipes = new ArrayList<>(recipes.size() * 2);

        for (MachineRecipe recipe : recipes) {
            if (recipe.getInput().length != 1) {
                continue;
            }

            displayRecipes.add(recipe.getInput()[0]);
            displayRecipes.add(recipe.getOutput()[0]);
        }

        return displayRecipes;
    }

    @Override
    public int[] getInputSlots() {
        return new int[] { 19, 20 };
    }

    @Override
    public int[] getOutputSlots() {
        return new int[] { 24, 25 };
    }

    @Override
    public EnergyNetComponentType getEnergyComponentType() {
        return EnergyNetComponentType.CONSUMER;
    }

    public void registerRecipe(MachineRecipe recipe) {
        if (VersionItemForms.resolve(recipe)) {
            recipe.setTicks(recipe.getTicks() / getSpeed());
            recipes.add(recipe);
        }
    }

    public void registerRecipe(int seconds, ItemStack[] input, ItemStack[] output) {
        registerRecipe(new MachineRecipe(seconds, input, output));
    }

    public void registerRecipe(int seconds, ItemStack input, ItemStack output) {
        registerRecipe(new MachineRecipe(seconds, new ItemStack[] { input }, new ItemStack[] { output }));
    }

    public void registerRecipe(int seconds, SlimefunItemStack input, SlimefunItemStack output) {
        registerRecipe(seconds, input.item(), output.item());
    }

    public void registerRecipe(int seconds, SlimefunItemStack[] input, SlimefunItemStack[] output) {
        ItemStack[] inputAsItemStack = Arrays.stream(input)
                .map(SlimefunItemStack::item)
                .toArray(ItemStack[]::new);

        ItemStack[] outputAsItemStack = Arrays.stream(output)
                .map(SlimefunItemStack::item)
                .toArray(ItemStack[]::new);

        registerRecipe(seconds, inputAsItemStack, outputAsItemStack);
    }

    @Override
    public void preRegister() {
        addItemHandler(new BlockTicker() {

            @Override
            public void tick(Block b, SlimefunItem sf, Config data) {
                AContainer.this.tick(b);
            }

            @Override
            public boolean isSynchronized() {
                return false;
            }
        });
    }

    protected void tick(Block b) {
        BlockMenu inv = BlockStorage.getInventory(b);
        CraftingOperation currentOperation = processor.getOperation(b);

        if (currentOperation != null) {
            if (takeCharge(b.getLocation())) {

                if (!currentOperation.isFinished()) {
                    processor.updateProgressBar(inv, 22, currentOperation);
                    currentOperation.addProgress(1);
                } else {
                    inv.replaceExistingItem(22, CustomItemStack.create(XMaterial.BLACK_STAINED_GLASS_PANE.parseMaterial(), " "));

                    for (ItemStack output : currentOperation.getResults()) {
                        inv.pushItem(output.clone(), getOutputSlots());
                    }

                    processor.endOperation(b);
                }
            }
        } else {
            MachineRecipe next = findNextRecipe(inv);

            if (next != null) {
                currentOperation = new CraftingOperation(next);
                processor.startOperation(b, currentOperation);

                // Fixes #3534 - Update indicator immediately
                processor.updateProgressBar(inv, 22, currentOperation);
            }
        }
    }

    /**
     * This method will remove charge from a location if it is chargeable.
     *
     * @param l
     *            location to try to remove charge from
     * @return Whether charge was taken if its chargeable
     */
    protected boolean takeCharge(@Nonnull Location l) {
        Validate.notNull(l, "Can't attempt to take charge from a null location!");

        if (isChargeable()) {
            int charge = getCharge(l);

            if (charge < getEnergyConsumption()) {
                return false;
            }

            setCharge(l, charge - getEnergyConsumption());
            return true;
        } else {
            return true;
        }
    }

    protected MachineRecipe findNextRecipe(BlockMenu inv) {
        Map<Integer, ItemStack> inventory = wrapInputSlots(inv);

        if (inventory.isEmpty()) {
            return null;
        }

        RecipeMatch match = preferLargerSharedInput(inventory, firstMatch(inventory));

        if (match == null || !InventoryFit.fitAll(inv.toInventory(), match.recipe.getOutput(), getOutputSlots())) {
            return null;
        }

        for (Map.Entry<Integer, Integer> entry : match.consumption.entrySet()) {
            inv.consumeItem(entry.getKey(), entry.getValue());
        }

        return match.recipe;
    }

    private Map<Integer, ItemStack> wrapInputSlots(BlockMenu inv) {
        Map<Integer, ItemStack> inventory = new HashMap<>();

        for (int slot : getInputSlots()) {
            ItemStack item = inv.getItemInSlot(slot);

            if (item != null && !MaterialCompat.isAir(item.getType())) {
                inventory.put(slot, ItemStackWrapper.wrap(item));
            }
        }

        return inventory;
    }

    @Nullable
    private RecipeMatch firstMatch(Map<Integer, ItemStack> inventory) {
        for (MachineRecipe recipe : recipes) {
            RecipeMatch match = match(inventory, recipe);

            if (match != null) {
                return match;
            }
        }

        return null;
    }

    /**
     * @implNote Moving only to a recipe that shares an input with the current choice keeps registration order
     *           deciding between recipes without a shared input, which a sorted recipe list cannot do. The visited
     *           set ends the walk when amounts compare in a cycle across different inputs.
     */
    @Nullable
    private RecipeMatch preferLargerSharedInput(Map<Integer, ItemStack> inventory, @Nullable RecipeMatch match) {
        if (match == null) {
            return null;
        }

        Set<MachineRecipe> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        visited.add(match.recipe);
        RecipeMatch larger = nextLargerMatch(inventory, match.recipe, visited);

        while (larger != null) {
            match = larger;
            visited.add(match.recipe);
            larger = nextLargerMatch(inventory, match.recipe, visited);
        }

        return match;
    }

    @Nullable
    private RecipeMatch nextLargerMatch(Map<Integer, ItemStack> inventory, MachineRecipe current, Set<MachineRecipe> visited) {
        for (MachineRecipe recipe : recipes) {
            if (!visited.contains(recipe) && needsMoreOfASharedInput(recipe, current)) {
                RecipeMatch match = match(inventory, recipe);

                if (match != null) {
                    return match;
                }
            }
        }

        return null;
    }

    private boolean needsMoreOfASharedInput(MachineRecipe candidate, MachineRecipe current) {
        List<ItemStack> currentIngredients = getIngredients(current);

        for (ItemStack candidateInput : getIngredients(candidate)) {
            for (ItemStack currentInput : currentIngredients) {
                if (candidateInput.getAmount() > currentInput.getAmount() && SlimefunUtils.isItemSimilar(candidateInput, currentInput, true, false)) {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * The inputs a recipe is compared by when deciding which of two recipes needs more of a shared input.
     */
    @Nonnull
    protected List<ItemStack> getIngredients(@Nonnull MachineRecipe recipe) {
        return Arrays.asList(recipe.getInput());
    }

    @Nullable
    private RecipeMatch match(Map<Integer, ItemStack> inventory, MachineRecipe recipe) {
        Map<Integer, Integer> consumption = findConsumption(inventory, recipe);
        return consumption == null ? null : new RecipeMatch(recipe, consumption);
    }

    /**
     * How much to take from each input slot to run the recipe, or null when the slots cannot feed it.
     *
     * @param inventory
     *            the occupied input slots and their stacks
     */
    @Nullable
    protected Map<Integer, Integer> findConsumption(@Nonnull Map<Integer, ItemStack> inventory, @Nonnull MachineRecipe recipe) {
        Map<Integer, Integer> consumption = new HashMap<>();

        for (ItemStack input : recipe.getInput()) {
            for (int slot : getInputSlots()) {
                if (SlimefunUtils.isItemSimilar(inventory.get(slot), input, true)) {
                    consumption.put(slot, input.getAmount());
                    break;
                }
            }
        }

        return consumption.size() == recipe.getInput().length ? consumption : null;
    }

    private static final class RecipeMatch {

        private final MachineRecipe recipe;
        private final Map<Integer, Integer> consumption;

        private RecipeMatch(MachineRecipe recipe, Map<Integer, Integer> consumption) {
            this.recipe = recipe;
            this.consumption = consumption;
        }
    }
}

