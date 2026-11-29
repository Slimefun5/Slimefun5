package io.github.thebusybiscuit.slimefun5.core.machines;

import java.util.Optional;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.inventory.ItemStack;

import io.github.thebusybiscuit.slimefun5.utils.compatibility.MaterialCompat;

import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineFuel;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineRecipe;

/**
 * The form a {@link MachineRecipe} or {@link MachineFuel} takes on the running version. Every machine recipe and
 * generator fuel is registered through here, and one whose input or output does not exist as an item on this
 * version is not registered.
 */
public final class VersionItemForms {

    private VersionItemForms() {}

    /**
     * Whether {@code recipe} can run on this version.
     */
    public static boolean exists(@Nonnull MachineRecipe recipe) {
        return exists(recipe.getInput()) && exists(recipe.getOutput());
    }

    /**
     * {@code fuel} as it runs on this version, or empty when it cannot.
     */
    @Nonnull
    public static Optional<MachineFuel> of(@Nonnull MachineFuel fuel) {
        return exists(fuel.getInput()) && exists(fuel.getOutput()) ? Optional.of(fuel) : Optional.empty();
    }

    private static boolean exists(@Nonnull ItemStack[] stacks) {
        for (ItemStack stack : stacks) {
            if (!exists(stack)) {
                return false;
            }
        }

        return true;
    }

    private static boolean exists(@Nullable ItemStack stack) {
        return !MaterialCompat.isStandIn(stack);
    }
}
