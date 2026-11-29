package me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;

/**
 * @implNote A named class rather than an anonymous one in {@link ItemIdentityForgeryTest}: the test include
 *           pattern would otherwise select the anonymous {@code ItemIdentityForgeryTest$1} as a test class.
 */
final class ForgeryProbeMachine extends AContainer {

    private final String identifier;

    ForgeryProbeMachine(ItemGroup itemGroup, String id) {
        super(itemGroup, new SlimefunItemStack(id, Material.IRON_BLOCK), RecipeType.NULL, new ItemStack[9]);
        identifier = id;
    }

    @Override
    public ItemStack getProgressBar() {
        return new ItemStack(Material.FLINT_AND_STEEL);
    }

    @Override
    public String getMachineIdentifier() {
        return identifier;
    }

    @Override
    protected void registerDefaultRecipes() {}
}
