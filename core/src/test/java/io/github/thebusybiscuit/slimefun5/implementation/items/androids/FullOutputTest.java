package io.github.thebusybiscuit.slimefun5.implementation.items.androids;

import java.util.UUID;

import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.items.electric.reactors.NetherStarReactor;
import io.github.thebusybiscuit.slimefun5.implementation.operations.FuelOperation;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.AGenerator;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineFuel;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;

/** A machine that must not stop over a full output drops what does not fit, and waits only once enough lies around it. */
class FullOutputTest {

    private static final int PILE_LIMIT = 32;

    private ItemGroup itemGroup;
    private WorldMock world;
    private Block machine;

    @BeforeEach
    void setUp() {
        ServerMock server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "full_output"), new ItemStack(Material.STONE));
        world = new WorldMock() {

            @Override
            public <T> void playEffect(Location location, Effect effect, T data) {}
        };
        server.addWorld(world);
        new BlockStorage(world);
        machine = world.getBlockAt(0, 65, 0);
        machine.setType(Material.FURNACE);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void aGeneratorDropsItsEmptyBucketAndGoesOn() {
        LavaGenerator generator = new LavaGenerator();
        BlockMenu menu = place(generator.getId());
        fill(menu, generator.getOutputSlots(), Material.STICK);

        burnBucket(generator);

        Assertions.assertEquals(1, onTheGround(Material.BUCKET));
        Assertions.assertNull(generator.getMachineProcessor().getOperation(machine));
    }

    @Test
    void aGeneratorWaitsBesideAPileOfItsBuckets() {
        LavaGenerator generator = new LavaGenerator();
        BlockMenu menu = place(generator.getId());
        fill(menu, generator.getOutputSlots(), Material.STICK);
        drop(Material.BUCKET, PILE_LIMIT);

        burnBucket(generator);

        Assertions.assertEquals(PILE_LIMIT, onTheGround(Material.BUCKET));
        Assertions.assertNotNull(generator.getMachineProcessor().getOperation(machine));

        menu.replaceExistingItem(generator.getOutputSlots()[0], null);
        generator.getGeneratedOutput(machine.getLocation(), BlockStorage.getLocationInfo(machine.getLocation()));
        Assertions.assertEquals(Material.BUCKET, menu.getItemInSlot(generator.getOutputSlots()[0]).getType());
        Assertions.assertNull(generator.getMachineProcessor().getOperation(machine));
    }

    @Test
    void whatOtherMachinesDroppedDoesNotStopAGenerator() {
        LavaGenerator generator = new LavaGenerator();
        fill(place(generator.getId()), generator.getOutputSlots(), Material.STICK);
        drop(Material.ROTTEN_FLESH, 2 * PILE_LIMIT);

        burnBucket(generator);

        Assertions.assertEquals(1, onTheGround(Material.BUCKET));
    }

    @Test
    void aReactorDropsItsByproduct() {
        NetherStarReactor reactor = new NetherStarReactor(itemGroup, new SlimefunItemStack("FULL_REACTOR", Material.FURNACE), RecipeType.NULL, new ItemStack[9]) {

            @Override
            public void extraTick(Location l) {}

            @Override
            public int getEnergyProduction() {
                return 1;
            }

            @Override
            public int getCapacity() {
                return 1;
            }
        };
        reactor.register(Slimefun.instance());
        BlockMenu menu = place("FULL_REACTOR");
        fill(menu, reactor.getOutputSlots(), Material.STICK);
        reactor.getMachineProcessor().startOperation(machine, finished(new MachineFuel(1, new ItemStack(Material.NETHER_STAR), new ItemStack(Material.EMERALD, 2))));

        reactor.getGeneratedOutput(machine.getLocation(), BlockStorage.getLocationInfo(machine.getLocation()));

        Assertions.assertEquals(2, onTheGround(Material.EMERALD));
        Assertions.assertNull(reactor.getMachineProcessor().getOperation(machine));
    }

    @Test
    void aMinerDropsWhatItMinesAndWaitsBesideAPile() {
        MinerAndroid miner = new MinerAndroid(itemGroup, 1, new SlimefunItemStack("FULL_MINER", Material.PLAYER_HEAD), RecipeType.NULL, new ItemStack[9]);
        miner.register(Slimefun.instance());
        BlockMenu menu = place("FULL_MINER");
        BlockStorage.addBlockInfo(machine, "owner", UUID.randomUUID().toString());
        fill(menu, miner.getOutputSlots(), Material.STICK);
        miner.giveOrDrop(machine, menu, new ItemStack(Material.DIAMOND, 3));

        Assertions.assertEquals(3, onTheGround(Material.DIAMOND));
        Assertions.assertTrue(miner.hasRoomFor(machine, menu, new ItemStack(Material.DIAMOND)));

        drop(Material.DIAMOND, PILE_LIMIT);
        Assertions.assertFalse(miner.hasRoomFor(machine, menu, new ItemStack(Material.DIAMOND)));

        menu.replaceExistingItem(miner.getOutputSlots()[0], null);
        Assertions.assertTrue(miner.hasRoomFor(machine, menu, new ItemStack(Material.DIAMOND)));
    }

    @Test
    void whatAButcherAndroidReceivesIsNotLost() {
        ButcherAndroid butcher = new ButcherAndroid(itemGroup, 1, new SlimefunItemStack("FULL_BUTCHER", Material.PLAYER_HEAD), RecipeType.NULL, new ItemStack[9]);
        butcher.register(Slimefun.instance());
        fill(place("FULL_BUTCHER"), butcher.getOutputSlots(), Material.STICK);

        butcher.addItems(machine, new ItemStack(Material.BEEF, 2));

        Assertions.assertEquals(2, onTheGround(Material.BEEF));
    }

    private void burnBucket(LavaGenerator generator) {
        generator.getMachineProcessor().startOperation(machine, finished(new MachineFuel(1, new ItemStack(Material.LAVA_BUCKET))));

        for (int i = 0; i < 3; i++) {
            generator.getGeneratedOutput(machine.getLocation(), BlockStorage.getLocationInfo(machine.getLocation()));
        }
    }

    private static FuelOperation finished(MachineFuel fuel) {
        FuelOperation operation = new FuelOperation(fuel);
        operation.addProgress(operation.getTotalTicks());
        return operation;
    }

    private BlockMenu place(String id) {
        BlockStorage.addBlockInfo(machine, "id", id);
        return BlockStorage.getInventory(machine);
    }

    private static void fill(BlockMenu menu, int[] slots, Material material) {
        for (int slot : slots) {
            menu.replaceExistingItem(slot, new ItemStack(material, 64));
        }
    }

    private void drop(Material material, int times) {
        for (int i = 0; i < times; i++) {
            world.dropItem(machine.getLocation(), new ItemStack(material));
        }
    }

    private int onTheGround(Material material) {
        return world.getEntitiesByClass(Item.class).stream().map(Item::getItemStack).filter(stack -> stack.getType() == material).mapToInt(ItemStack::getAmount).sum();
    }

    private final class LavaGenerator extends AGenerator {

        private LavaGenerator() {
            super(itemGroup, new SlimefunItemStack("FULL_GENERATOR", Material.FURNACE), RecipeType.NULL, new ItemStack[9]);
            setCapacity(0).setEnergyProduction(1).register(Slimefun.instance());
        }

        @Override
        protected void registerDefaultFuelTypes() {}

        @Override
        public ItemStack getProgressBar() {
            return new ItemStack(Material.FLINT_AND_STEEL);
        }
    }
}
