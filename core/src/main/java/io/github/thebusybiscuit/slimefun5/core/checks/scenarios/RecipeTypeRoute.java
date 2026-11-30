package io.github.thebusybiscuit.slimefun5.core.checks.scenarios;

import javax.annotation.Nonnull;

import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.multiblocks.MultiBlockMachine;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.AContainer;

/**
 * How an item of a {@link RecipeType} is crafted, read from what the type resolves to at runtime.
 *
 * @implNote A type built from a {@code MinecraftRecipe} names no machine and is unmarked, but its key is in the
 *           {@code minecraft} namespace, so it is {@link #VANILLA}: the vanilla workbench or furnace crafts it.
 */
enum RecipeTypeRoute {

    WORLD,
    VANILLA,
    ALTAR,
    UNCRAFTED,
    UNREGISTERED_MACHINE,
    DISABLED_MACHINE,
    MULTIBLOCK,
    MACHINE_RECIPES,
    MENU,
    /** A machine outside Slimefun's machine classes, with no menu either (owner decision 3). */
    OUTSIDE;

    @Nonnull
    static RecipeTypeRoute of(@Nonnull RecipeType type) {
        if (type.isObtainedInWorld()) {
            return WORLD;
        }
        if (NamespacedKey.MINECRAFT.equals(type.getKey().getNamespace())) {
            return VANILLA;
        }
        if (type.equals(RecipeType.ANCIENT_ALTAR)) {
            return ALTAR;
        }
        if (type.getMachineId().isEmpty()) {
            return UNCRAFTED;
        }
        SlimefunItem machine = type.getMachine();
        if (machine == null) {
            return UNREGISTERED_MACHINE;
        }
        if (machine.isDisabled()) {
            return DISABLED_MACHINE;
        }
        if (machine instanceof MultiBlockMachine) {
            return MULTIBLOCK;
        }
        if (machine instanceof AContainer) {
            return MACHINE_RECIPES;
        }
        if (Slimefun.getRegistry().getMenuPresets().containsKey(machine.getId())) {
            return MENU;
        }
        return OUTSIDE;
    }
}
