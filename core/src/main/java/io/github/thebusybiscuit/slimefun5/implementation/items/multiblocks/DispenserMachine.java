package io.github.thebusybiscuit.slimefun5.implementation.items.multiblocks;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import io.github.thebusybiscuit.slimefun5.api.events.MultiBlockCraftEvent;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.multiblocks.MultiBlockMachine;
import io.github.thebusybiscuit.slimefun5.core.multiblocks.RecipeInputs;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.papermc.lib.PaperLib;

/**
 * A {@link MultiBlockMachine} that turns the inputs in its dispenser into one output, wherever in the dispenser they
 * lie. It takes them only once the output is known to have room.
 */
abstract class DispenserMachine extends MultiBlockMachine {

    @ParametersAreNonnullByDefault
    DispenserMachine(ItemGroup itemGroup, SlimefunItemStack item, ItemStack[] recipe, BlockFace trigger) {
        super(itemGroup, item, recipe, trigger);
    }

    /** The block this machine keeps its dispenser at, seen from the one a player clicks. */
    @Nonnull
    protected Block dispenserAt(@Nonnull Block clicked) {
        return clicked.getRelative(BlockFace.DOWN);
    }

    /** Whether the player may craft the output; whoever may use the machine may, unless a machine says otherwise. */
    protected boolean mayCraft(@Nonnull Player player, @Nonnull ItemStack output) {
        return true;
    }

    /** Hands out the output of a craft whose inputs were taken, through {@link #handleCraftedItem}. */
    protected abstract void finishCraft(@Nonnull Player player, @Nonnull Block clicked, @Nonnull Block dispenser, @Nonnull ItemStack output);

    @Override
    public void onInteract(Player p, Block b) {
        Block dispenser = dispenserAt(b);
        BlockState state = PaperLib.getBlockState(dispenser, false).getState();

        if (!(state instanceof Dispenser)) {
            return;
        }

        Inventory inventory = ((Dispenser) state).getInventory();
        ItemStack[] recipe = RecipeInputs.find(this, inventory);

        if (recipe == null) {
            Slimefun.getLocalization().sendMessage(p, "machines.unknown-material", true);
            return;
        }

        ItemStack output = takeInputs(p, dispenser, inventory, recipe);

        if (output != null) {
            finishCraft(p, b, dispenser, output);
        }
    }

    /** The output to hand out, or {@code null} when the craft was refused and the inputs were left alone. */
    @Nullable
    private ItemStack takeInputs(Player p, Block dispenser, Inventory inventory, ItemStack[] recipe) {
        ItemStack output = RecipeType.getRecipeOutputList(this, recipe).clone();
        MultiBlockCraftEvent event = new MultiBlockCraftEvent(p, this, recipe, output);
        Bukkit.getPluginManager().callEvent(event);

        if (event.isCancelled() || !mayCraft(p, output)) {
            return null;
        } else if (findOutputInventory(event.getOutput(), dispenser, inventory) == null) {
            Slimefun.getLocalization().sendMessage(p, "machines.full-inventory", true);
            return null;
        }

        RecipeInputs.take(inventory, recipe);
        return event.getOutput();
    }
}
