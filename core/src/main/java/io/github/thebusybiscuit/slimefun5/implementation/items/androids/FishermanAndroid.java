package io.github.thebusybiscuit.slimefun5.implementation.items.androids;

import java.util.concurrent.ThreadLocalRandom;

import javax.annotation.Nonnull;
import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.Material;
import com.cryptomorin.xseries.XMaterial;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.inventory.ItemStack;

import io.github.bakedlibs.dough.collections.RandomizedSet;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.machines.VersionItemForms;
import io.github.thebusybiscuit.slimefun5.core.services.sounds.SoundEffect;

import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.MaterialCompat;

public class FishermanAndroid extends ProgrammableAndroid {

    private final RandomizedSet<ItemStack> fishingLoot = new RandomizedSet<>();

    @ParametersAreNonnullByDefault
    public FishermanAndroid(ItemGroup itemGroup, int tier, SlimefunItemStack item, RecipeType recipeType, ItemStack[] recipe) {
        super(itemGroup, tier, item, recipeType, recipe);

        // Fish
        for (Material fish : Tag.ITEMS_FISHES.getValues()) {
            addLoot(new ItemStack(fish), 25);
        }

        // Junk
        addLoot(new ItemStack(Material.BONE), 10);
        addLoot(new ItemStack(Material.STRING), 10);
        addLoot(MaterialCompat.stack(XMaterial.INK_SAC), 8);
        addLoot(MaterialCompat.stack(XMaterial.KELP), 6);
        addLoot(new ItemStack(Material.STICK), 5);
        addLoot(new ItemStack(Material.ROTTEN_FLESH), 3);
        addLoot(new ItemStack(Material.LEATHER), 2);
        addLoot(MaterialCompat.stack(XMaterial.BAMBOO), 3);

        // "loot"
        addLoot(new ItemStack(Material.SADDLE), 1);
        addLoot(new ItemStack(Material.NAME_TAG), 1);
        addLoot(MaterialCompat.stack(XMaterial.NAUTILUS_SHELL), 1);
    }

    private void addLoot(@Nonnull ItemStack loot, int weight) {
        if (VersionItemForms.exists(loot)) {
            fishingLoot.add(loot, weight);
        }
    }

    @Override
    public AndroidType getAndroidType() {
        return AndroidType.FISHERMAN;
    }

    @Override
    protected void fish(Block b, BlockMenu menu) {
        Block water = b.getRelative(BlockFace.DOWN);

        if (water.getType() == Material.WATER) {
            SoundEffect.FISHERMAN_ANDROID_FISHING_SOUND.playAt(water);

            if (ThreadLocalRandom.current().nextInt(100) < 10 * getTier()) {
                ItemStack drop = fishingLoot.getRandom();

                if (hasRoomFor(b, menu, drop)) {
                    giveOrDrop(b, menu, drop.clone());
                }
            }
        }
    }
}

