package io.github.thebusybiscuit.slimefun5.core.machines;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.utils.SlimefunUtils;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.DataValues;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.MaterialCompat;

import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineFuel;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineRecipe;

/**
 * The form a recipe or {@link MachineFuel} takes on the running version. Every machine and multiblock recipe and
 * every generator, android and miner fuel is registered through here: a block-only material becomes the material
 * its item has on this version, and one whose input or output does not exist as an item on this version is not
 * registered.
 */
public final class VersionItemForms {

    private VersionItemForms() {}

    /**
     * Puts each of {@code recipe}'s stacks in its item form, and says whether the recipe can run on this version.
     */
    public static boolean resolve(@Nonnull MachineRecipe recipe) {
        return resolveStacks(recipe.getInput()) && resolveStacks(recipe.getOutput());
    }

    /**
     * Puts each stack of every group in its item form, and says whether the recipe they make can run on this
     * version. The arrays are changed in place.
     */
    public static boolean resolve(@Nonnull ItemStack[]... stackGroups) {
        for (ItemStack[] stacks : stackGroups) {
            if (!resolveStacks(stacks)) {
                return false;
            }
        }

        return true;
    }

    /**
     * The input and output pairs of {@code pairs}, a list alternating input and output, that can run on this
     * version, each stack in its item form.
     */
    @Nonnull
    public static List<ItemStack> resolvePairs(@Nonnull List<ItemStack> pairs) {
        List<ItemStack> resolved = new ArrayList<>(pairs.size());

        for (int i = 0; i + 1 < pairs.size(); i += 2) {
            ItemStack[] input = { pairs.get(i) };
            ItemStack[] output = { pairs.get(i + 1) };

            if (resolve(input, output)) {
                resolved.add(input[0]);
                resolved.add(output[0]);
            }
        }

        return resolved;
    }

    /**
     * Whether every stack exists as an item on this version, without changing any of them.
     */
    public static boolean exists(@Nonnull ItemStack... stacks) {
        for (ItemStack stack : stacks) {
            if (stack != null && itemForm(stack) == null) {
                return false;
            }
        }

        return true;
    }

    /**
     * Adds {@code fuel} to {@code fuels} as it runs on this version, unless it cannot run or its input is already a
     * registered fuel.
     *
     * @implNote Below 1.13 a tag lists a block and its item ({@code WOODEN_DOOR} and {@code WOOD_DOOR}), which become
     *           one item here, so the second would be a duplicate fuel. A fuel for every variant replaces the
     *           variants registered before it, so whichever comes first, every variant burns.
     */
    public static void addFuel(@Nonnull Collection<MachineFuel> fuels, @Nonnull MachineFuel fuel) {
        of(fuel).ifPresent(resolved -> {
            if (DataValues.isAnyVariant(resolved.getInput())) {
                fuels.removeIf(registered -> isSimilar(resolved, registered));
            }

            if (fuels.stream().noneMatch(registered -> isSimilar(resolved, registered))) {
                fuels.add(resolved);
            }
        });
    }

    private static boolean isSimilar(@Nonnull MachineFuel fuel, @Nonnull MachineFuel other) {
        return SlimefunUtils.isItemSimilar(fuel.getInput(), other.getInput(), true, false);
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

    private static boolean resolveStacks(@Nonnull ItemStack[] stacks) {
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
