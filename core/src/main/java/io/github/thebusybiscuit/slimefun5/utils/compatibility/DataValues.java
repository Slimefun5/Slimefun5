package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import javax.annotation.Nonnull;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import io.github.thebusybiscuit.slimefun5.api.MinecraftVersion;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;

/**
 * The data value of a vanilla item, which below Minecraft 1.13 is part of what the item is: sand and red sand,
 * coal and charcoal, cod and salmon share one {@link Material} there and differ only by it.
 */
public final class DataValues {

    /**
     * The data value vanilla recipes use for an ingredient that accepts every variant of its material.
     */
    public static final short ANY = 32767;

    private DataValues() {}

    /**
     * @return Whether the running version tells items of one material apart by their data value
     */
    public static boolean carryIdentity() {
        return Slimefun.instance() != null && Slimefun.getMinecraftVersion().isBefore(MinecraftVersion.MINECRAFT_1_13);
    }

    /**
     * Whether two stacks of the same {@link Material} are the same variant of it.
     *
     * @implNote A damageable material's data value is its damage, never its identity, so a worn tool still matches.
     */
    public static boolean match(@Nonnull ItemStack item, @Nonnull ItemStack other) {
        if (item.getType().getMaxDurability() != 0) {
            return true;
        }

        short dataValue = item.getDurability();
        short otherDataValue = other.getDurability();
        return dataValue == otherDataValue || dataValue == ANY || otherDataValue == ANY;
    }

    /**
     * An ingredient that accepts every variant of the given {@link Material}, as a recipe built from a tag means
     * it. Below 1.13 a tag falls back to the family material ({@code LOG}, {@code LEAVES}, {@code SAPLING}), whose
     * variants are data values, so the ingredient carries {@link #ANY}.
     */
    @Nonnull
    public static ItemStack anyVariant(@Nonnull Material material, int amount) {
        return asAnyVariant(new ItemStack(material, amount));
    }

    /**
     * @see #anyVariant(Material, int)
     */
    @Nonnull
    public static ItemStack anyVariant(@Nonnull Material material) {
        return anyVariant(material, 1);
    }

    /**
     * @return Whether {@code item} is an ingredient for every variant of its material on the running version
     */
    public static boolean isAnyVariant(@Nonnull ItemStack item) {
        return carryIdentity() && item.getDurability() == ANY;
    }

    /**
     * Turns {@code icon}, a copy of a recipe stack about to be shown, into a stack a client can draw: a 1.8 client
     * has no model for data value {@link #ANY} on a material with variants. Matching keeps the recipe's own stack.
     */
    @Nonnull
    public static ItemStack shown(@Nonnull ItemStack icon) {
        if (isAnyVariant(icon)) {
            icon.setDurability((short) 0);
        }

        return icon;
    }

    @Nonnull
    static ItemStack asAnyVariant(@Nonnull ItemStack ingredient) {
        if (carryIdentity() && ingredient.getType().getMaxDurability() == 0) {
            ingredient.setDurability(ANY);
        }

        return ingredient;
    }
}
