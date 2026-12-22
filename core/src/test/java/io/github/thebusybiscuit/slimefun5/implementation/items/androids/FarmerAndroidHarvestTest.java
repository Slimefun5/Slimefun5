package io.github.thebusybiscuit.slimefun5.implementation.items.androids;

import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import io.github.thebusybiscuit.slimefun5.api.events.AndroidFarmEvent;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;

class FarmerAndroidHarvestTest {

    private FarmerAndroid android;
    private Block androidBlock;
    private Block crop;
    private BlockMenu menu;

    /** Makes every harvest one of three wheat, which the android otherwise picks at random. */
    public static final class ThreeWheat implements Listener {

        @EventHandler
        public void onFarm(AndroidFarmEvent event) {
            event.setDrop(new ItemStack(Material.WHEAT, 3));
        }
    }

    @BeforeEach
    void setUp() {
        ServerMock server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        ItemGroup itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "farmer_android"), new ItemStack(Material.STONE));
        android = new FarmerAndroid(itemGroup, 1, new SlimefunItemStack("TEST_FARMER_ANDROID", Material.PLAYER_HEAD), RecipeType.NULL, new ItemStack[9]);
        android.register(Slimefun.instance());
        WorldMock world = new WorldMock() {

            @Override
            public <T> void playEffect(Location location, Effect effect, T data) {}
        };
        server.addWorld(world);
        androidBlock = world.getBlockAt(0, 65, 0);
        crop = world.getBlockAt(1, 65, 0);
        crop.setType(Material.WHEAT);
        setAge(7);
        menu = new BlockMenu(BlockMenuPreset.getPreset("TEST_FARMER_ANDROID"), new Location(world, 0, 65, 0));
        server.getPluginManager().registerEvents(new ThreeWheat(), Slimefun.instance());
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void aHarvestThatFitsOnlyInPartIsNotTakenAtAll() {
        fillOutput(new ItemStack(Material.WHEAT, 64));
        menu.replaceExistingItem(android.getOutputSlots()[0], new ItemStack(Material.WHEAT, 63));

        android.farm(androidBlock, menu, crop, false);

        Assertions.assertEquals(7, ((Ageable) crop.getBlockData()).getAge());
        Assertions.assertEquals(63, menu.getItemInSlot(android.getOutputSlots()[0]).getAmount());
    }

    @Test
    void aHarvestMaySpreadOverSeveralStacks() {
        fillOutput(new ItemStack(Material.WHEAT, 63));

        android.farm(androidBlock, menu, crop, false);

        Assertions.assertEquals(0, ((Ageable) crop.getBlockData()).getAge());
        Assertions.assertEquals(64, menu.getItemInSlot(android.getOutputSlots()[2]).getAmount());
    }

    @Test
    void aHarvestThatFitsReplantsTheCrop() {
        fillOutput(new ItemStack(Material.WHEAT, 61));

        android.farm(androidBlock, menu, crop, false);

        Assertions.assertEquals(0, ((Ageable) crop.getBlockData()).getAge());
        Assertions.assertEquals(64, menu.getItemInSlot(android.getOutputSlots()[0]).getAmount());
    }

    private void fillOutput(ItemStack item) {
        for (int slot : android.getOutputSlots()) {
            menu.replaceExistingItem(slot, item.clone());
        }
    }

    private void setAge(int age) {
        Ageable data = (Ageable) crop.getBlockData();
        data.setAge(age);
        crop.setBlockData(data);
    }
}
