package io.github.thebusybiscuit.slimefun5.core.checks.sandbox;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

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

    /** @implNote The slots know their holder, which knows the view, so a strong value would keep every view alive. */
    private static final Map<Inventory, WeakReference<Inventory>> SLOTS_OF_VIEWS = Collections.synchronizedMap(new WeakHashMap<>());

    private ContainerInventories() {}

    @Nonnull
    static Inventory typed(@Nonnull Inventory slots, @Nonnull CheckGap gaps) {
        InventoryType type = slots.getType();
        if (type == InventoryType.FURNACE || "BLAST_FURNACE".equals(type.name()) || "SMOKER".equals(type.name())) {
            return view(FurnaceInventory.class, new FurnaceSlots(slots), gaps);
        }
        if (type == InventoryType.BREWING) {
            return view(BrewerInventory.class, new BrewerSlots(slots), gaps);
        }
        return slots;
    }

    private static Inventory view(Class<? extends Inventory> api, Slots backing, CheckGap gaps) {
        Inventory view = ProxyFacade.create(api, backing, gaps);
        SLOTS_OF_VIEWS.put(view, new WeakReference<>(backing.slots));
        return view;
    }

    /** The plain inventory the server created behind a view from {@link #typed}, or {@code inventory} itself. */
    @Nonnull
    static Inventory slotsOf(@Nonnull Inventory inventory) {
        WeakReference<Inventory> slots = SLOTS_OF_VIEWS.get(inventory);
        return slots == null ? inventory : slots.get();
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
