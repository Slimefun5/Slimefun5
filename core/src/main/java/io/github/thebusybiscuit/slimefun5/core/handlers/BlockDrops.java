package io.github.thebusybiscuit.slimefun5.core.handlers;

import java.util.List;

import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.GameMode;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.MaterialCompat;

/** Drops what a player earned with a {@link Block} they broke. */
public final class BlockDrops {

    private BlockDrops() {}

    @ParametersAreNonnullByDefault
    public static void drop(Player player, Block block, List<ItemStack> drops) {
        if (player.getGameMode() == GameMode.CREATIVE && !Slimefun.getCfg().getBoolean("options.drop-block-creative")) {
            return;
        }

        for (ItemStack drop : drops) {
            if (drop != null && !MaterialCompat.isAir(drop.getType())) {
                block.getWorld().dropItemNaturally(block.getLocation(), drop);
            }
        }
    }
}
