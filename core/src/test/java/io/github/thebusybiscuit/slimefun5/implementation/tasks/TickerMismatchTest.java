package io.github.thebusybiscuit.slimefun5.implementation.tasks;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.stream.Collectors;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.world.WorldMock;

import io.github.thebusybiscuit.slimefun5.api.SlimefunAddon;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

import me.mrCookieSlime.CSCoreLibPlugin.Configuration.Config;
import me.mrCookieSlime.Slimefun.Objects.handlers.BlockTicker;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;
import me.mrCookieSlime.Slimefun.api.item_transport.ItemTransportFlow;

class TickerMismatchTest {

    private static final int CONTENT_SLOT = 4;

    private WorldMock world;
    private ItemGroup itemGroup;
    private SlimefunAddon addon;
    private int ticks;
    private final List<LogRecord> logged = new CopyOnWriteArrayList<>();
    private final Handler capture = new Handler() {
        @Override
        public void publish(LogRecord entry) {
            logged.add(entry);
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    };

    @BeforeEach
    void setUp() {
        world = MockBukkit.mock().addSimpleWorld("ticker-mismatch");
        MockBukkit.load(Slimefun.class);
        Slimefun.getCfg().setValue("URID.enable-tickers", true);
        new BlockStorage(world);
        addon = new TestAddon();
        itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "ticker_mismatch"), new ItemStack(Material.STONE));
        Slimefun.logger().addHandler(capture);
    }

    @AfterEach
    void tearDown() {
        Slimefun.logger().removeHandler(capture);
        MockBukkit.unmock();
    }

    @Test
    void aMachineCallingWhatThisSlimefunLacksIsKeptWithItsContents() {
        Block machine = placeMachine("TOO_NEW", 0, false, () -> new NoSuchMethodError("InventoryFit.fitAll"));

        tick(6);

        assertKept(machine, "TOO_NEW");
    }

    @Test
    void aSynchronizedMachineIsKeptToo() {
        Block machine = placeMachine("TOO_NEW_SYNC", 0, true, () -> new NoClassDefFoundError("InventoryFit"));

        tick(6);

        assertKept(machine, "TOO_NEW_SYNC");
    }

    @Test
    void noBlockOfThatItemTicksAgain() {
        placeMachine("TOO_NEW", 0, false, () -> new NoSuchMethodError("InventoryFit.fitAll"));
        placeBlock("TOO_NEW", 1);

        tick(6);

        Assertions.assertEquals(1, ticks);
    }

    @Test
    void otherItemsKeepTicking() {
        placeMachine("TOO_NEW", 0, false, () -> new NoSuchMethodError("InventoryFit.fitAll"));
        placeMachine("WORKING", 1, false, () -> null);

        tick(3);

        Assertions.assertEquals(4, ticks);
    }

    @Test
    void anItemOfSlimefunItselfStopsOnlyWhereItFailed() {
        addon = Slimefun.instance();
        Block failing = placeMachine("CORE_ITEM", 0, false, () -> ticks == 1 ? new NoSuchMethodError("Addon.something") : null);
        placeBlock("CORE_ITEM", 1);

        tick(3);

        assertKept(failing, "CORE_ITEM");
        Assertions.assertEquals(4, ticks);
    }

    @Test
    void aReplacedBlockOfSlimefunItselfTicksAgain() {
        addon = Slimefun.instance();
        Block failing = placeMachine("CORE_ITEM", 0, false, () -> ticks == 1 ? new NoSuchMethodError("Addon.something") : null);
        tick(2);

        BlockStorage.deleteLocationInfoUnsafely(failing.getLocation(), true);
        placeBlock("CORE_ITEM", 0);
        tick(2);

        Assertions.assertEquals(3, ticks);
    }

    @Test
    void theAddonIsNamedOnceForAllItsMachines() {
        placeMachine("TOO_NEW", 0, false, () -> new NoSuchMethodError("InventoryFit.fitAll"));
        placeMachine("TOO_NEW_AS_WELL", 1, false, () -> new NoSuchFieldError("X"));

        tick(6);

        List<String> errors = logged.stream().filter(entry -> entry.getLevel() == Level.SEVERE).map(LogRecord::getMessage).collect(Collectors.toList());
        Assertions.assertEquals(2, errors.size(), errors::toString);
        String message = errors.stream().filter(line -> line.contains("Update")).collect(Collectors.joining());
        Assertions.assertTrue(message.contains("NewAddon v9.9"), message);
        Assertions.assertTrue(message.contains("Update Slimefun and NewAddon"), message);
        Assertions.assertTrue(errors.stream().anyMatch(line -> line.startsWith("TOO_NEW") && line.contains("stopped")), errors::toString);
    }

    @Test
    void aMachineThatFailsFourTimesInARowStopsAloneAndIsKept() {
        Block machine = placeMachine("BUGGY", 0, false, () -> new IllegalStateException("a bug"));

        tick(9);

        Assertions.assertEquals(4, ticks);
        assertKept(machine, "BUGGY");

        placeBlock("BUGGY", 1);
        tick(2);
        Assertions.assertEquals(6, ticks);
    }

    @Test
    void aGoodTickForgivesTheErrorsBeforeIt() {
        placeMachine("SHAKY", 0, false, () -> ticks % 4 == 0 ? null : new IllegalStateException("a bug"));

        tick(20);

        Assertions.assertEquals(20, ticks);
    }

    @Test
    void anotherBlockAtTheSamePlaceStartsWithoutErrors() {
        Block machine = placeMachine("BUGGY", 0, false, () -> new IllegalStateException("a bug"));
        tick(3);

        BlockStorage.deleteLocationInfoUnsafely(machine.getLocation(), true);
        placeBlock("BUGGY", 0);
        tick(6);

        Assertions.assertEquals(7, ticks);
    }

    @Test
    void theLogNamesAStoppedBlockOnce() {
        placeMachine("BUGGY", 3, false, () -> new IllegalStateException("a bug"));

        tick(9);

        List<String> stops = logged.stream().map(LogRecord::getMessage).filter(line -> line.contains("BUGGY")).collect(Collectors.toList());
        Assertions.assertEquals(1, stops.size(), stops::toString);
        Assertions.assertTrue(stops.get(0).contains("NewAddon v9.9"), stops::toString);
        Assertions.assertTrue(stops.get(0).contains("ticker-mismatch, 3, 64, 0"), stops::toString);
    }

    private void assertKept(Block machine, String id) {
        MockBukkit.getMock().getScheduler().performTicks(5);
        Assertions.assertEquals(id, BlockStorage.checkID(machine));
        Assertions.assertEquals(Material.FURNACE, machine.getType());
        Assertions.assertEquals(new ItemStack(Material.DIAMOND, 7), BlockStorage.getInventory(machine).getItemInSlot(CONTENT_SLOT));
    }

    private void tick(int times) {
        for (int i = 0; i < times; i++) {
            Slimefun.getTickerTask().run();
        }
    }

    private Block placeMachine(String id, int x, boolean synchronizedTicker, Supplier<Throwable> failure) {
        SlimefunItem item = new SlimefunItem(itemGroup, new SlimefunItemStack(id, Material.FURNACE), RecipeType.NULL, new ItemStack[9]);
        item.addItemHandler(new BlockTicker() {
            @Override
            public boolean isSynchronized() {
                return synchronizedTicker;
            }

            @Override
            public void tick(Block block, SlimefunItem ticked, Config data) {
                ticks++;
                throwIfAny(failure.get());
            }
        });
        item.register(addon);
        new MachineMenu(id);
        return placeBlock(id, x);
    }

    private Block placeBlock(String id, int x) {
        Block block = world.getBlockAt(x, 64, 0);
        block.setType(Material.FURNACE);
        block.getChunk().load();
        BlockStorage.addBlockInfo(block, "id", id, true);
        BlockStorage.getInventory(block).replaceExistingItem(CONTENT_SLOT, new ItemStack(Material.DIAMOND, 7));
        return block;
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> void throwIfAny(Throwable failure) throws T {
        if (failure != null) {
            throw (T) failure;
        }
    }

    private static final class MachineMenu extends BlockMenuPreset {

        private MachineMenu(String id) {
            super(id, id);
        }

        @Override
        public void init() {
            setSize(9);
        }

        @Override
        public boolean canOpen(Block block, Player player) {
            return true;
        }

        @Override
        public int[] getSlotsAccessedByItemTransport(ItemTransportFlow flow) {
            return new int[] { CONTENT_SLOT };
        }
    }

    private static final class TestAddon implements SlimefunAddon {

        @Override
        public JavaPlugin getJavaPlugin() {
            return Slimefun.instance();
        }

        @Override
        public String getName() {
            return "NewAddon";
        }

        @Override
        public String getPluginVersion() {
            return "9.9";
        }

        @Override
        public String getBugTrackerURL() {
            return null;
        }
    }
}
