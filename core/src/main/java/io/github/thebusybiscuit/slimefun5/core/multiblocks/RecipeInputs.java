package io.github.thebusybiscuit.slimefun5.core.multiblocks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;

import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.utils.SlimefunUtils;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.InventoryCompat;

/**
 * Finds and takes the inputs of a recipe whose cells may lie anywhere in the dispenser. An item two cells name is
 * needed twice.
 */
public final class RecipeInputs {

    private RecipeInputs() {}

    /**
     * The inputs of the first recipe the dispenser can feed, or {@code null} when it feeds none.
     *
     * @implNote The dispenser's first stack decides before the recipe list does, so a player picks between two
     *           recipes by the order of the stacks.
     */
    @Nullable
    public static ItemStack[] find(@Nonnull MultiBlockMachine machine, @Nonnull Inventory dispenser) {
        List<ItemStack[]> recipes = RecipeType.getRecipeInputList(machine);

        for (ItemStack stack : dispenser.getContents()) {
            for (ItemStack[] recipe : recipes) {
                if (stack != null && startsWith(recipe, stack) && isHeldBy(dispenser, recipe)) {
                    return recipe;
                }
            }
        }

        return null;
    }

    private static boolean startsWith(ItemStack[] recipe, ItemStack stack) {
        for (ItemStack input : recipe) {
            if (input != null) {
                return isInput(stack, input);
            }
        }

        return false;
    }

    /** Whether a stack is what a recipe asks for and enough of it, the enchantments stored in a book included. */
    public static boolean isInput(@Nullable ItemStack stack, @Nonnull ItemStack input) {
        return SlimefunUtils.isItemSimilar(stack, input, true) && storesEnchantmentsOf(stack, input);
    }

    /**
     * Whether a book stores every enchantment the {@code input} stores, at its level or a higher one. Anything does
     * when the input stores none.
     *
     * @implNote {@link SlimefunUtils#isItemSimilar} leaves these out, and has to: a cargo filter with one enchanted book
     *           has always let every enchanted book through. A Slimefun item is told apart by its id alone.
     */
    public static boolean storesEnchantmentsOf(@Nullable ItemStack stack, @Nullable ItemStack input) {
        if (stack == null || input == null || !input.hasItemMeta() || !(input.getItemMeta() instanceof EnchantmentStorageMeta) || SlimefunItem.getByItem(input) != null) {
            return true;
        }

        ItemMeta stored = stack.getItemMeta();

        for (Map.Entry<Enchantment, Integer> wanted : ((EnchantmentStorageMeta) input.getItemMeta()).getStoredEnchants().entrySet()) {
            if (!(stored instanceof EnchantmentStorageMeta) || ((EnchantmentStorageMeta) stored).getStoredEnchantLevel(wanted.getKey()) < wanted.getValue()) {
                return false;
            }
        }

        return true;
    }

    /** Whether the dispenser holds every input of the recipe at once. */
    public static boolean isHeldBy(@Nonnull Inventory dispenser, @Nonnull ItemStack[] recipe) {
        List<ItemStack> left = copyOfContents(dispenser);

        for (ItemStack input : recipe) {
            if (input != null && !deduct(left, input)) {
                return false;
            }
        }

        return true;
    }

    private static List<ItemStack> copyOfContents(Inventory dispenser) {
        List<ItemStack> copies = new ArrayList<>();

        for (ItemStack stack : dispenser.getContents()) {
            if (stack != null && stack.getType() != Material.AIR) {
                copies.add(stack.clone());
            }
        }

        return copies;
    }

    private static boolean deduct(List<ItemStack> stacks, ItemStack input) {
        for (ItemStack stack : stacks) {
            if (stack.getAmount() > 0 && isInput(stack, input)) {
                stack.setAmount(stack.getAmount() - input.getAmount());
                return true;
            }
        }

        return false;
    }

    /** Takes every input of a recipe {@link #isHeldBy} accepted, leaving the emptied containers. */
    public static void take(@Nonnull Inventory dispenser, @Nonnull ItemStack[] recipe) {
        for (ItemStack input : recipe) {
            if (input != null) {
                InventoryCompat.removeItem(dispenser, input.getAmount(), true, stack -> isInput(stack, input));
            }
        }
    }

    /** A copy of the dispenser after {@link #take}, so an output may use the room its inputs leave. */
    @Nonnull
    public static Inventory contentsAfterTaking(@Nonnull Inventory dispenser, @Nonnull ItemStack[] recipe) {
        Inventory copy = Bukkit.createInventory(null, dispenser.getSize());

        for (int slot = 0; slot < dispenser.getSize(); slot++) {
            ItemStack stack = dispenser.getItem(slot);
            copy.setItem(slot, stack == null ? null : stack.clone());
        }

        take(copy, recipe);
        return copy;
    }

    /** Each different input once, with the amount all its cells name together. */
    @Nonnull
    public static List<ItemStack> totalsOf(@Nonnull ItemStack[] recipe) {
        List<ItemStack> totals = new ArrayList<>();

        for (ItemStack input : recipe) {
            if (input != null) {
                addToTotals(totals, input);
            }
        }

        return Collections.unmodifiableList(totals);
    }

    private static void addToTotals(List<ItemStack> totals, ItemStack input) {
        for (ItemStack total : totals) {
            if (SlimefunUtils.isItemSimilar(total, input, true, false)) {
                total.setAmount(total.getAmount() + input.getAmount());
                return;
            }
        }

        totals.add(input.clone());
    }
}
