package io.github.thebusybiscuit.slimefun5.implementation.items.electric.machines;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.Material;
import com.cryptomorin.xseries.XMaterial;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import io.github.bakedlibs.dough.items.CustomItemStack;
import io.github.bakedlibs.dough.protection.Interaction;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.attributes.NotHopperable;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.integrations.Protections;
import io.github.thebusybiscuit.slimefun5.implementation.items.multiblocks.Smeltery;
import io.github.thebusybiscuit.slimefun5.utils.ChestMenuUtils;
import io.github.thebusybiscuit.slimefun5.utils.SlimefunUtils;

import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.AContainer;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineRecipe;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;
import me.mrCookieSlime.Slimefun.api.inventory.DirtyChestMenu;
import me.mrCookieSlime.Slimefun.api.item_transport.ItemTransportFlow;

/**
 * The {@link ElectricSmeltery} is an electric version of the standard {@link Smeltery}.
 * <p>
 * It matches each ingredient by its total across the input slots, since cargo stacks equal ingredients into one slot,
 * and it refuses a recipe needing more distinct ingredients than it has input slots.
 *
 * @author TheBusyBiscuit
 *
 */
public class ElectricSmeltery extends AContainer implements NotHopperable {

    private static final int[] border = { 4, 5, 6, 7, 8, 13, 31, 40, 41, 42, 43, 44 };
    private static final int[] inputBorder = { 0, 1, 2, 3, 9, 12, 18, 21, 27, 30, 36, 37, 38, 39 };
    private static final int[] outputBorder = { 14, 15, 16, 17, 23, 26, 32, 33, 34, 35 };

    /**
     * @implNote Filled on a miss, so a recipe an addon added straight to {@link #getMachineRecipes()} is totalled the
     *           first time it is searched, and weakly keyed, so a removed or replaced recipe drops its entry. An entry
     *           is redone when an element of the recipe's input array was replaced; the input stacks themselves are
     *           treated as immutable after registration.
     */
    private final Map<MachineRecipe, IngredientTotals> ingredientTotals = Collections.synchronizedMap(new WeakHashMap<>());

    @ParametersAreNonnullByDefault
    public ElectricSmeltery(ItemGroup itemGroup, SlimefunItemStack item, RecipeType recipeType, ItemStack[] recipe) {
        super(itemGroup, item, recipeType, recipe);

        new BlockMenuPreset(getId(), getItemName()) {

            @Override
            public void init() {
                optOutOfHeaderItem();
                constructMenu(this);
            }

            @Override
            public boolean canOpen(Block b, Player p) {
                return p.hasPermission("slimefun.inventory.bypass") || Protections.hasPermission(p, b.getLocation(), Interaction.INTERACT_BLOCK);
            }

            @Override
            public int[] getSlotsAccessedByItemTransport(ItemTransportFlow flow) {
                return new int[0];
            }

            @Override
            public int[] getSlotsAccessedByItemTransport(DirtyChestMenu menu, ItemTransportFlow flow, ItemStack item) {
                if (flow == ItemTransportFlow.WITHDRAW) {
                    return getOutputSlots();
                }

                int fullSlots = 0;
                List<Integer> slots = new LinkedList<>();

                for (int slot : getInputSlots()) {
                    ItemStack stack = menu.getItemInSlot(slot);
                    if (stack != null && SlimefunUtils.isItemSimilar(stack, item, true, false)) {
                        if (stack.getAmount() >= stack.getMaxStackSize()) {
                            fullSlots++;
                        }

                        slots.add(slot);
                    }
                }

                if (slots.isEmpty()) {
                    return getInputSlots();
                } else if (fullSlots == slots.size()) {
                    // All slots with that item are already full
                    return new int[0];
                } else {
                    Collections.sort(slots, compareSlots(menu));
                    int[] array = new int[slots.size()];

                    for (int i = 0; i < slots.size(); i++) {
                        array[i] = slots.get(i);
                    }

                    return array;
                }
            }
        };
    }

    @Override
    public void registerRecipe(MachineRecipe recipe) {
        if (fitsInputSlots(recipe)) {
            super.registerRecipe(recipe);
        }
    }

    private boolean fitsInputSlots(@Nonnull MachineRecipe recipe) {
        return totalsOf(recipe.getInput()).size() <= getInputSlots().length;
    }

    /**
     * The recipe's inputs merged by similarity, each carrying the total amount the recipe needs of it.
     */
    @Override
    @Nonnull
    protected List<ItemStack> getIngredients(@Nonnull MachineRecipe recipe) {
        IngredientTotals totals = ingredientTotals.get(recipe);

        if (totals == null || !totals.isFor(recipe.getInput())) {
            totals = new IngredientTotals(recipe.getInput());
            ingredientTotals.put(recipe, totals);
        }

        return totals.ingredients;
    }

    @Nonnull
    private static List<ItemStack> totalsOf(@Nonnull ItemStack[] inputs) {
        List<ItemStack> ingredients = new ArrayList<>();

        for (ItemStack input : inputs) {
            if (input != null) {
                addToTotals(ingredients, input);
            }
        }

        return Collections.unmodifiableList(ingredients);
    }

    private static void addToTotals(@Nonnull List<ItemStack> ingredients, @Nonnull ItemStack input) {
        for (ItemStack ingredient : ingredients) {
            if (SlimefunUtils.isItemSimilar(ingredient, input, true, false)) {
                ingredient.setAmount(ingredient.getAmount() + input.getAmount());
                return;
            }
        }

        ingredients.add(input.clone());
    }

    private static final class IngredientTotals {

        private final ItemStack[] inputs;
        private final List<ItemStack> ingredients;

        private IngredientTotals(@Nonnull ItemStack[] inputs) {
            this.inputs = inputs.clone();
            this.ingredients = totalsOf(inputs);
        }

        private boolean isFor(@Nonnull ItemStack[] currentInputs) {
            if (currentInputs.length != inputs.length) {
                return false;
            }

            for (int i = 0; i < inputs.length; i++) {
                if (currentInputs[i] != inputs[i]) {
                    return false;
                }
            }

            return true;
        }
    }

    /**
     * @implNote A slot feeds at most one ingredient, so a stack similar to two ingredients is never taken twice.
     */
    @Override
    @Nullable
    protected Map<Integer, Integer> findConsumption(@Nonnull Map<Integer, ItemStack> inventory, @Nonnull MachineRecipe recipe) {
        Map<Integer, Integer> consumption = new HashMap<>();

        for (ItemStack ingredient : getIngredients(recipe)) {
            if (!takeTotal(inventory, ingredient, consumption)) {
                return null;
            }
        }

        return consumption;
    }

    private boolean takeTotal(@Nonnull Map<Integer, ItemStack> inventory, @Nonnull ItemStack ingredient, @Nonnull Map<Integer, Integer> consumption) {
        int missing = ingredient.getAmount();

        for (int slot : getInputSlots()) {
            ItemStack stack = inventory.get(slot);

            if (missing > 0 && stack != null && !consumption.containsKey(slot) && SlimefunUtils.isItemSimilar(stack, ingredient, true, false)) {
                int taken = Math.min(missing, stack.getAmount());
                consumption.put(slot, taken);
                missing -= taken;
            }
        }

        return missing == 0;
    }

    @Nonnull
    private Comparator<Integer> compareSlots(@Nonnull DirtyChestMenu menu) {
        return Comparator.comparingInt(slot -> menu.getItemInSlot(slot).getAmount());
    }

    @Override
    protected void constructMenu(BlockMenuPreset preset) {
        for (int i : border) {
            preset.addItem(i, ChestMenuUtils.getBackground(), ChestMenuUtils.getEmptyClickHandler());
        }

        for (int i : inputBorder) {
            preset.addItem(i, ChestMenuUtils.getInputSlotTexture(), ChestMenuUtils.getEmptyClickHandler());
        }

        for (int i : outputBorder) {
            preset.addItem(i, ChestMenuUtils.getOutputSlotTexture(), ChestMenuUtils.getEmptyClickHandler());
        }

        preset.addItem(22, CustomItemStack.create(XMaterial.BLACK_STAINED_GLASS_PANE.parseMaterial(), " "), ChestMenuUtils.getEmptyClickHandler());

        for (int i : getOutputSlots()) {
            preset.addMenuClickHandler(i, ChestMenuUtils.getDefaultOutputHandler());
        }
    }

    @Override
    public ItemStack getProgressBar() {
        return new ItemStack(Material.FLINT_AND_STEEL);
    }

    @Override
    public int[] getInputSlots() {
        return new int[] { 10, 11, 19, 20, 28, 29 };
    }

    @Override
    public int[] getOutputSlots() {
        return new int[] { 24, 25 };
    }

    @Override
    public String getMachineIdentifier() {
        return "ELECTRIC_SMELTERY";
    }

}

