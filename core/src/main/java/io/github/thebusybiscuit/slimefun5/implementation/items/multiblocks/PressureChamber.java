package io.github.thebusybiscuit.slimefun5.implementation.items.multiblocks;

import java.util.List;
import java.util.stream.Collectors;

import javax.annotation.Nonnull;
import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.Effect;
import org.bukkit.Material;
import com.cryptomorin.xseries.XMaterial;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import io.github.bakedlibs.dough.items.CustomItemStack;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.core.services.sounds.SoundEffect;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.MaterialCompat;

public class PressureChamber extends DispenserMachine {

    @ParametersAreNonnullByDefault
    public PressureChamber(ItemGroup itemGroup, SlimefunItemStack item) {
        super(itemGroup, item, new ItemStack[] { MaterialCompat.stack(XMaterial.SMOOTH_STONE_SLAB), CustomItemStack.create(Material.DISPENSER, "Dispenser (Facing down)"), MaterialCompat.stack(XMaterial.SMOOTH_STONE_SLAB), MaterialCompat.stack(XMaterial.PISTON), new ItemStack(Material.GLASS), MaterialCompat.stack(XMaterial.PISTON), MaterialCompat.stack(XMaterial.PISTON), new ItemStack(Material.CAULDRON), MaterialCompat.stack(XMaterial.PISTON) }, BlockFace.UP);
    }

    @Override
    public @Nonnull List<ItemStack> getDisplayRecipes() {
        return recipes.stream().map(items -> items[0]).collect(Collectors.toList());
    }

    @Override
    protected Block dispenserAt(Block clicked) {
        return clicked.getRelative(BlockFace.UP).getRelative(BlockFace.UP);
    }

    @Override
    protected void finishCraft(Player player, Block clicked, Block dispenser, ItemStack output) {
        for (int i = 0; i < 4; i++) {
            int j = i;

            Slimefun.runSync(() -> {
                SoundEffect.PRESSURE_CHAMBER_WORKING_SOUND.playAt(clicked);
                player.getWorld().playEffect(clicked.getRelative(BlockFace.UP).getLocation(), Effect.SMOKE, 4);
                player.getWorld().playEffect(clicked.getRelative(BlockFace.UP).getLocation(), Effect.SMOKE, 4);
                player.getWorld().playEffect(clicked.getRelative(BlockFace.UP).getLocation(), Effect.SMOKE, 4);

                if (j < 3) {
                    SoundEffect.PRESSURE_CHAMBER_WORKING_SOUND.playAt(clicked);
                } else {
                    SoundEffect.PRESSURE_CHAMBER_FINISH_SOUND.playAt(clicked);
                    handleCraftedItem(output, dispenser);
                }
            }, i * 20L);
        }
    }
}

