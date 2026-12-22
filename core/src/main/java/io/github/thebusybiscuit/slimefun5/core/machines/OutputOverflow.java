package io.github.thebusybiscuit.slimefun5.core.machines;

import java.util.function.Predicate;

import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;

import io.github.bakedlibs.dough.items.CustomItemStack;
import io.github.thebusybiscuit.slimefun5.api.items.ItemSpawnReason;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.utils.SlimefunUtils;

import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;

/**
 * What a machine that must go on beside a full output does with the rest: it drops it, and waits only while a pile of
 * it lies there already. Dropped items merge and despawn after five minutes, so few machines ever build such a pile;
 * the limit keeps the others from flooding the server.
 */
public final class OutputOverflow {

    /** How many item entities make a pile. Each may be a whole stack. */
    private static final int PILE_SIZE = 32;

    private OutputOverflow() {}

    /** Whether a pile of such items lies around the machine. To be asked on the main thread. */
    @ParametersAreNonnullByDefault
    public static boolean isPiledUp(Location machine, double radius, Predicate<ItemStack> isOverflow) {
        return machine.getWorld().getNearbyEntities(machine, radius, radius, radius).stream()
            .filter(entity -> entity instanceof Item && isOverflow.test(((Item) entity).getItemStack()))
            .limit(PILE_SIZE)
            .count() >= PILE_SIZE;
    }

    /** @implNote At once where that is allowed, since a task planned for the next tick is lost when the server stops. */
    @ParametersAreNonnullByDefault
    public static void drop(Location machine, ItemStack rest) {
        if (Bukkit.isPrimaryThread()) {
            SlimefunUtils.spawnItem(machine, rest, ItemSpawnReason.MACHINE_OVERFLOW, true);
        } else {
            Slimefun.runSync(() -> SlimefunUtils.spawnItem(machine, rest, ItemSpawnReason.MACHINE_OVERFLOW, true));
        }
    }

    /** Tells whoever opens the machine why it waits. */
    @ParametersAreNonnullByDefault
    public static void showWaiting(BlockMenu menu, int slot) {
        if (!isShownWaiting(menu, slot)) {
            menu.replaceExistingItem(slot, CustomItemStack.create(Material.BARRIER, "&cOutput full"));
        }
    }

    @ParametersAreNonnullByDefault
    public static boolean isShownWaiting(BlockMenu menu, int slot) {
        ItemStack shown = menu.getItemInSlot(slot);
        return shown != null && shown.getType() == Material.BARRIER;
    }
}
