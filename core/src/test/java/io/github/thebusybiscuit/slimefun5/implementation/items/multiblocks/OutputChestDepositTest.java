package io.github.thebusybiscuit.slimefun5.implementation.items.multiblocks;

import java.lang.reflect.Method;
import java.util.Arrays;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.multiblocks.MultiBlockMachine;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun5.implementation.items.blocks.Composter;
import io.github.thebusybiscuit.slimefun5.implementation.items.blocks.OutputChest;
import io.github.thebusybiscuit.slimefun5.implementation.items.tools.GoldPan;
import io.github.thebusybiscuit.slimefun5.implementation.items.tools.NetherGoldPan;

import me.mrCookieSlime.Slimefun.api.BlockStorage;

/**
 * An output goes into the output chest beside its machine, and what the chest refuses after all goes onto the ground.
 *
 * @implNote The fit test compares what a player sees, the chest every hidden tag: a stack another plugin marked looks
 *           like room for the output and takes none of it.
 */
class OutputChestDepositTest extends DispenserMachineTestSetup {

    private Inventory chest;

    @BeforeEach
    void setUpOutputChest() {
        new OutputChest(itemGroup, SlimefunItems.OUTPUT_CHEST, RecipeType.NULL, new ItemStack[9]).register(Slimefun.instance());
        new BlockStorage(world);
        chest = outputChestBeside(dispenserBlock);
    }

    @Test
    void aRedstoneCraftGoesIntoTheOutputChest() {
        craftByRedstone(sugarSmeltery());

        assertInChestAndDropped(4, 0);
    }

    @Test
    void aRedstoneCraftOfACraftingTableGoesIntoTheOutputChest() {
        craftByRedstone(sugarTable());

        assertInChestAndDropped(4, 0);
    }

    @Test
    void aRedstoneCraftDropsWhatTheOutputChestRefuses() {
        leaveOnlyAMarkedGem();

        craftByRedstone(sugarSmeltery());

        assertInChestAndDropped(1, 4);
    }

    @Test
    void aRedstoneCraftOfACraftingTableDropsWhatTheOutputChestRefuses() {
        leaveOnlyAMarkedGem();

        craftByRedstone(sugarTable());

        assertInChestAndDropped(1, 4);
    }

    @Test
    void aPanningMachineLooksForAChestThatHoldsWhatTheEventNames() {
        fillChest(new ItemStack(Material.STONE, 64));
        chest.setItem(0, gems(1));

        pan();

        assertInChestAndDropped(5, 0);
    }

    @Test
    void aPanningMachineDropsWhatTheOutputChestRefuses() {
        leaveOnlyAMarkedGem();

        pan();

        assertInChestAndDropped(1, 4);
    }

    @Test
    void aTableSawDropsWhatTheOutputChestRefuses() {
        TableSaw saw = registered(new TableSaw(itemGroup, named("TEST_TABLE_SAW")));
        leaveOnlyAMarkedGem();
        changeOutputTo(gems(4));
        player.getInventory().setItemInMainHand(new ItemStack(Material.OAK_LOG));

        saw.onInteract(player, dispenserBlock);

        assertInChestAndDropped(1, 4);
    }

    @Test
    void aComposterDropsWhatTheOutputChestRefuses() throws ReflectiveOperationException {
        Composter composter = new Composter(itemGroup, SlimefunItems.COMPOSTER, RecipeType.NULL, new ItemStack[9]);
        leaveOnlyAMarkedGem();

        Method pushItem = Composter.class.getDeclaredMethod("pushItem", Block.class, ItemStack.class);
        pushItem.setAccessible(true);
        pushItem.invoke(composter, dispenserBlock, gems(4));

        assertInChestAndDropped(1, 4);
    }

    private MultiBlockMachine sugarSmeltery() {
        return withGemRecipe(smeltery());
    }

    private MultiBlockMachine sugarTable() {
        return withGemRecipe(registered(new EnhancedCraftingTable(itemGroup, named("TEST_TABLE"))));
    }

    private MultiBlockMachine withGemRecipe(MultiBlockMachine machine) {
        machine.addRecipe(cells(1, new ItemStack(Material.SUGAR)), gems(4));
        return machine;
    }

    private void craftByRedstone(MultiBlockMachine machine) {
        dispenser.setItem(0, new ItemStack(Material.SUGAR));
        Slimefun.getMultiBlockOwnership().setOwnerIfAbsent(dispenserBlock.getLocation(), player.getUniqueId());

        Assertions.assertTrue(machine.autoCraft(dispenserBlock));
        Assertions.assertEquals(0, inside(Material.SUGAR), this::shown);
    }

    private void pan() {
        new GoldPan(itemGroup, SlimefunItems.GOLD_PAN, RecipeType.NULL, new ItemStack[9]).register(Slimefun.instance());
        new NetherGoldPan(itemGroup, SlimefunItems.NETHER_GOLD_PAN, RecipeType.NULL, new ItemStack[9]).register(Slimefun.instance());
        AutomatedPanningMachine machine = registered(new AutomatedPanningMachine(itemGroup, named("TEST_PANNING_MACHINE")));
        changeOutputTo(gems(4));
        player.getInventory().setItemInMainHand(new ItemStack(Material.GRAVEL));

        machine.onInteract(player, clicked);
        server.getScheduler().performTicks(150);
    }

    private Inventory outputChestBeside(Block block) {
        Block chestBlock = block.getRelative(BlockFace.NORTH);
        chestBlock.setType(Material.CHEST);
        BlockStorage.store(chestBlock, SlimefunItems.OUTPUT_CHEST.getItemId());
        return ((Chest) chestBlock.getState()).getInventory();
    }

    private void leaveOnlyAMarkedGem() {
        ItemStack marked = gems(1);
        ItemMeta meta = marked.getItemMeta();
        meta.getPersistentDataContainer().set(new NamespacedKey("other", "tag"), PersistentDataType.INTEGER, 1);
        marked.setItemMeta(meta);
        fillChest(new ItemStack(Material.STONE, 64));
        chest.setItem(0, marked);
        Assertions.assertTrue(OutputChest.findOutputChestFor(dispenserBlock, gems(4)).isPresent());
    }

    private void fillChest(ItemStack item) {
        for (int slot = 0; slot < chest.getSize(); slot++) {
            chest.setItem(slot, item.clone());
        }
    }

    private static ItemStack gems(int amount) {
        ItemStack gems = new ItemStack(Material.DIAMOND, amount);
        ItemMeta meta = gems.getItemMeta();
        meta.setDisplayName("Gem");
        gems.setItemMeta(meta);
        return gems;
    }

    private void assertInChestAndDropped(int inChest, int dropped) {
        int held = Arrays.stream(chest.getContents()).filter(item -> item != null && item.getType() == Material.DIAMOND).mapToInt(ItemStack::getAmount).sum();
        Assertions.assertEquals(inChest, held, () -> "chest " + Arrays.toString(chest.getContents()) + ", " + shown());
        Assertions.assertEquals(dropped, dropped(Material.DIAMOND), this::shown);
    }
}
