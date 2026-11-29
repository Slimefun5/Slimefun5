package io.github.thebusybiscuit.slimefun5.core.machines;

import java.util.Optional;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.MaterialCompat;

import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineFuel;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineRecipe;

/**
 * The form a {@link MachineRecipe} or {@link MachineFuel} takes on the running version. Every machine recipe and
 * generator fuel is registered through here: a block-only material becomes the material its item has on this
 * version, and one whose input or output does not exist as an item on this version is not registered.
 */
public final class VersionItemForms {

    private VersionItemForms() {}

    /**
     * Puts each of {@code recipe}'s stacks in its item form, and says whether the recipe can run on this version.
     */
    public static boolean resolve(@Nonnull MachineRecipe recipe) {
        return resolve(recipe.getInput()) && resolve(recipe.getOutput());
    }

    /**
     * {@code fuel} as it runs on this version, or empty when it cannot.
     */
    @Nonnull
    public static Optional<MachineFuel> of(@Nonnull MachineFuel fuel) {
        ItemStack input = itemForm(fuel.getInput());
        ItemStack output = fuel.getOutput() == null ? null : itemForm(fuel.getOutput());

        if (input == null || (fuel.getOutput() != null && output == null)) {
            return Optional.empty();
        } else if (input == fuel.getInput() && output == fuel.getOutput()) {
            return Optional.of(fuel);
        }

        return Optional.of(new MachineFuel(fuel.getTicks() / 2, input, output));
    }

    private static boolean resolve(@Nonnull ItemStack[] stacks) {
        for (int i = 0; i < stacks.length; i++) {
            if (stacks[i] != null) {
                ItemStack form = itemForm(stacks[i]);

                if (form == null) {
                    return false;
                }

                stacks[i] = form;
            }
        }

        return true;
    }

    /**
     * {@code stack} in a material a player can hold on this version, or null when there is none.
     *
     * @implNote A stack carrying a Slimefun id is left as it is: changing its material would part it from the
     *           Slimefun item it is compared against.
     */
    @Nullable
    private static ItemStack itemForm(@Nonnull ItemStack stack) {
        if (MaterialCompat.isStandIn(stack)) {
            return null;
        }

        Material type = stack.getType();

        if (MaterialCompat.isAir(type) || hasSlimefunId(stack)) {
            return stack;
        }

        Material item = MaterialCompat.itemForm(type);

        if (item == null) {
            return null;
        } else if (item == type) {
            return stack;
        }

        ItemStack form = stack.clone();
        form.setType(item);
        return form;
    }

    private static boolean hasSlimefunId(@Nonnull ItemStack stack) {
        return stack.hasItemMeta() && Slimefun.getItemDataService().getItemData(stack).isPresent();
    }
}
