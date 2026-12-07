package io.github.thebusybiscuit.slimefun5.core.checks.sandbox;

import java.lang.reflect.Method;

import javax.annotation.Nonnull;

import org.bukkit.Material;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.BrewerInventory;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * A container's inventory as the subtype its state declares: a furnace's {@link FurnaceInventory} and a brewing
 * stand's {@link BrewerInventory}, numbered as vanilla numbers them, over the plain inventory the server creates.
 * Every other container's inventory is that plain inventory.
 */
final class ContainerInventories {

    private ContainerInventories() {}

    @Nonnull
    static Inventory typed(@Nonnull Inventory slots, @Nonnull CheckGap gaps) {
        InventoryType type = slots.getType();
        if (type == InventoryType.FURNACE || "BLAST_FURNACE".equals(type.name()) || "SMOKER".equals(type.name())) {
            return ProxyFacade.create(FurnaceInventory.class, new FurnaceSlots(slots), gaps);
        }
        if (type == InventoryType.BREWING) {
            return ProxyFacade.create(BrewerInventory.class, new BrewerSlots(slots), gaps);
        }
        return slots;
    }

    private static ItemStack orNull(ItemStack item) {
        return item == null || item.getType() == Material.AIR ? null : item;
    }

    /** @implNote The facade answers only from a backing's own declared methods, so each subclass declares its calls. */
    private abstract static class Slots implements ProxyFacade.Delegating {

        final Inventory slots;

        Slots(Inventory slots) {
            this.slots = slots;
        }

        @Override
        public Object delegateFor(Method method) {
            return method.getDeclaringClass().isInstance(slots) ? slots : null;
        }

        @Override
        public String toString() {
            return getClass().getSimpleName() + "{" + slots.getType() + "}";
        }
    }

    private static final class FurnaceSlots extends Slots {

        private static final int SMELTING = 0;
        private static final int FUEL = 1;
        private static final int RESULT = 2;

        FurnaceSlots(Inventory slots) {
            super(slots);
        }

        InventoryHolder getHolder() {
            return slots.getHolder();
        }

        ItemStack getSmelting() {
            return orNull(slots.getItem(SMELTING));
        }

        void setSmelting(ItemStack item) {
            slots.setItem(SMELTING, item);
        }

        ItemStack getFuel() {
            return orNull(slots.getItem(FUEL));
        }

        void setFuel(ItemStack item) {
            slots.setItem(FUEL, item);
        }

        ItemStack getResult() {
            return orNull(slots.getItem(RESULT));
        }

        void setResult(ItemStack item) {
            slots.setItem(RESULT, item);
        }
    }

    private static final class BrewerSlots extends Slots {

        private static final int INGREDIENT = 3;
        private static final int FUEL = 4;

        BrewerSlots(Inventory slots) {
            super(slots);
        }

        InventoryHolder getHolder() {
            return slots.getHolder();
        }

        ItemStack getIngredient() {
            return orNull(slots.getItem(INGREDIENT));
        }

        void setIngredient(ItemStack item) {
            slots.setItem(INGREDIENT, item);
        }

        ItemStack getFuel() {
            return orNull(slots.getItem(FUEL));
        }

        void setFuel(ItemStack item) {
            slots.setItem(FUEL, item);
        }
    }
}
