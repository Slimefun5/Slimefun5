package io.github.thebusybiscuit.slimefun5.core.networks.energy;

import java.lang.reflect.Field;
import java.util.function.IntSupplier;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.world.WorldMock;
import org.mockito.Mockito;

import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.attributes.EnergyNetComponent;
import io.github.thebusybiscuit.slimefun5.core.attributes.EnergyNetProvider;
import io.github.thebusybiscuit.slimefun5.core.services.holograms.HologramsService;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun5.implementation.items.electric.EnergyRegulator;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

import me.mrCookieSlime.CSCoreLibPlugin.Configuration.Config;
import me.mrCookieSlime.Slimefun.api.BlockStorage;

/** One component an addon wrote badly costs its network nothing but itself. */
class EnergyNetFaultTest {

    private WorldMock world;
    private ItemGroup itemGroup;
    private int generatorTicks;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        world = MockBukkit.mock().addSimpleWorld("energy-fault");
        MockBukkit.load(Slimefun.class);
        Slimefun.getCfg().setValue("URID.enable-tickers", true);
        new BlockStorage(world);
        muteHolograms();
        itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "energy_fault"), new ItemStack(Material.STONE));
        new EnergyRegulator(itemGroup, SlimefunItems.ENERGY_REGULATOR, RecipeType.NULL, new ItemStack[9]).register(Slimefun.instance());
        new Generator().register(Slimefun.instance());
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @ParameterizedTest
    @EnumSource(value = EnergyNetComponentType.class, names = { "CONSUMER", "CAPACITOR" })
    void aComponentWithoutACapacityLeavesTheRestOfItsNetworkPowered(EnergyNetComponentType type) {
        new Component("BAD", type, () -> {
            throw new NoSuchMethodError("NewCore.something");
        }).register(Slimefun.instance());
        new Component("GOOD", EnergyNetComponentType.CONSUMER, () -> 1000).register(Slimefun.instance());
        place(SlimefunItems.ENERGY_REGULATOR.getItemId(), 0);
        place("BAD", 1);
        place("GENERATOR", 2);
        Location good = place("GOOD", 3).getLocation();

        tick(3);

        Assertions.assertEquals(3, generatorTicks);
        Assertions.assertEquals(30, ((EnergyNetComponent) SlimefunItem.getById("GOOD")).getCharge(good));
        Assertions.assertEquals("BAD", BlockStorage.checkID(world.getBlockAt(1, 64, 0)));
    }

    @Test
    void aComponentThatCannotNameItsTypeIsLeftOut() {
        new Component("BAD", null, () -> 10).register(Slimefun.instance());
        place(SlimefunItems.ENERGY_REGULATOR.getItemId(), 0);
        place("BAD", 1);
        place("GENERATOR", 2);

        tick(6);

        Assertions.assertEquals(6, generatorTicks);
        Assertions.assertEquals(SlimefunItems.ENERGY_REGULATOR.getItemId(), BlockStorage.checkID(world.getBlockAt(0, 64, 0)));
    }

    private void tick(int times) {
        for (int i = 0; i < times; i++) {
            Slimefun.getTickerTask().run();
        }
    }

    private Block place(String id, int x) {
        Block block = world.getBlockAt(x, 64, 0);
        block.setType(Material.FURNACE);
        block.getChunk().load();
        BlockStorage.addBlockInfo(block, "id", id, true);
        return block;
    }

    private static void muteHolograms() throws ReflectiveOperationException {
        for (Field field : Slimefun.class.getDeclaredFields()) {
            if (field.getType() == HologramsService.class) {
                HologramsService holograms = Mockito.mock(HologramsService.class);
                Mockito.when(holograms.getDefaultOffset()).thenReturn(new Vector());
                field.setAccessible(true);
                field.set(Slimefun.instance(), holograms);
            }
        }
    }

    private final class Generator extends SlimefunItem implements EnergyNetProvider {

        private Generator() {
            super(itemGroup, new SlimefunItemStack("GENERATOR", Material.FURNACE), RecipeType.NULL, new ItemStack[9]);
        }

        @Override
        public int getGeneratedOutput(Location location, Config data) {
            generatorTicks++;
            return 10;
        }

        @Override
        public int getCapacity() {
            return 0;
        }
    }

    private final class Component extends SlimefunItem implements EnergyNetComponent {

        private final EnergyNetComponentType type;
        private final IntSupplier capacity;

        private Component(String id, EnergyNetComponentType type, IntSupplier capacity) {
            super(itemGroup, new SlimefunItemStack(id, Material.FURNACE), RecipeType.NULL, new ItemStack[9]);
            this.type = type;
            this.capacity = capacity;
        }

        @Override
        public EnergyNetComponentType getEnergyComponentType() {
            if (type == null) {
                throw new IllegalStateException("no type");
            }

            return type;
        }

        @Override
        public int getCapacity() {
            return capacity.getAsInt();
        }
    }
}
