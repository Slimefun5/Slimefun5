package io.github.thebusybiscuit.slimefun5.core.checks.sandbox;

import java.lang.reflect.Method;

import javax.annotation.Nonnull;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;

/**
 * A crafting table's inventory, numbered as vanilla numbers a workbench (0 the result, 1 to 9 the matrix) and
 * stored in one of the server's own inventories, so every item is a real server item. Its recipe is the one
 * the table was opened for.
 */
final class SandboxCraftingInventory {

    private static final int RESULT = 0;
    private static final int MATRIX = 9;

    private SandboxCraftingInventory() {}

    @Nonnull
    static CraftingInventory create(@Nonnull InventoryHolder holder, @Nonnull Recipe recipe, @Nonnull CheckGap gaps) {
        Inventory slots = Bukkit.createInventory(holder, InventoryType.WORKBENCH);
        return ProxyFacade.create(CraftingInventory.class, new Backing(slots, recipe), gaps);
    }

    private static ItemStack orNull(ItemStack item) {
        return item == null || item.getType() == Material.AIR ? null : item;
    }

    static final class Backing implements ProxyFacade.Delegating {

        private final Inventory slots;
        private final Recipe recipe;

        Backing(Inventory slots, Recipe recipe) {
            this.slots = slots;
            this.recipe = recipe;
        }

        @Override
        public Object delegateFor(Method method) {
            return method.getDeclaringClass() == Inventory.class ? slots : null;
        }

        ItemStack getResult() {
            return orNull(slots.getItem(RESULT));
        }

        void setResult(ItemStack result) {
            slots.setItem(RESULT, result);
        }

        ItemStack[] getMatrix() {
            ItemStack[] matrix = new ItemStack[MATRIX];
            for (int i = 0; i < MATRIX; i++) {
                matrix[i] = orNull(slots.getItem(RESULT + 1 + i));
            }
            return matrix;
        }

        void setMatrix(ItemStack[] contents) {
            if (contents.length > MATRIX) {
                throw new IllegalArgumentException("A crafting matrix has " + MATRIX + " slots, not " + contents.length);
            }
            for (int i = 0; i < MATRIX; i++) {
                slots.setItem(RESULT + 1 + i, i < contents.length ? contents[i] : null);
            }
        }

        Recipe getRecipe() {
            return recipe;
        }

        InventoryType getType() {
            return InventoryType.WORKBENCH;
        }

        @Override
        public String toString() {
            return "SandboxCraftingInventory{" + recipe.getResult() + "}";
        }
    }
}
