package io.github.thebusybiscuit.slimefun5.implementation.listeners;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import org.bukkit.Effect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;
import org.mockito.Mockito;

import io.github.bakedlibs.dough.protection.ProtectionManager;
import io.github.thebusybiscuit.slimefun5.api.events.AndroidMineEvent;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.handlers.BlockBreakHandler;
import io.github.thebusybiscuit.slimefun5.core.handlers.ToolUseHandler;
import io.github.thebusybiscuit.slimefun5.core.services.LocalizationService;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.items.androids.AndroidInstance;
import io.github.thebusybiscuit.slimefun5.implementation.items.tools.ExplosiveTool;
import io.github.thebusybiscuit.slimefun5.integrations.IntegrationsManager;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;
import me.mrCookieSlime.Slimefun.api.item_transport.ItemTransportFlow;

/** A break handler that throws costs the player nothing and gives them nothing, however far it came. */
class BlockBreakFaultTest {

    private static final String ID = "BREAK_FAULT";

    private ServerMock server;
    private QuietWorld world;
    private Block machine;
    private ItemGroup itemGroup;
    private Consumer<Block> onBreak;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        world = new QuietWorld();
        server.addWorld(world);
        MockBukkit.load(Slimefun.class);
        new BlockStorage(world);
        new BlockListener(Slimefun.instance());
        new ExplosionsListener(Slimefun.instance());

        itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "break_fault"), new ItemStack(Material.STONE));
        SlimefunItem item = new SlimefunItem(itemGroup, new SlimefunItemStack(ID, Material.FURNACE), RecipeType.NULL, new ItemStack[9]);
        item.addItemHandler(new FaultyHandler());
        item.register(Slimefun.instance());
        new MachineMenu();

        machine = world.getBlockAt(1, 64, 1);
        machine.setType(Material.FURNACE);
        machine.getChunk().load();
        BlockStorage.addBlockInfo(machine, "id", ID, true);
        BlockStorage.addBlockInfo(machine, "stored", "12");
        BlockStorage.getInventory(machine).replaceExistingItem(3, new ItemStack(Material.DIAMOND, 7));
        BlockStorage.getInventory(machine).replaceExistingItem(4, new ItemStack(Material.EMERALD, 5));
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void aMachineWhoseHandlerFailsAtOnceStays() {
        onBreak = block -> {};

        Assertions.assertTrue(breakMachine().isCancelled());
        assertUntouched();
    }

    @Test
    void whatTheHandlerDidBeforeItFailedIsUndone() {
        onBreak = block -> {
            BlockStorage.getInventory(block).dropItems(block.getLocation(), 3);
            BlockStorage.addBlockInfo(block, "stored", null);
            BlockStorage.addBlockInfo(block, "broken", "true");
            BlockStorage.clearBlockInfo(block);
            block.setType(Material.AIR);
        };

        breakMachine();

        assertUntouched();
        Assertions.assertNull(BlockStorage.getLocationInfo(machine.getLocation(), "broken"));
    }

    @Test
    void aHandlerThatOnlyCopiesItsContentsGivesNothingAway() {
        onBreak = block -> block.getWorld().dropItemNaturally(block.getLocation(), BlockStorage.getInventory(block).getItemInSlot(3).clone());

        breakMachine();
        breakMachine();

        assertUntouched();
    }

    @Test
    void itemsThatLayThereBeforeStay() {
        onBreak = block -> {};
        world.dropItem(machine.getLocation(), new ItemStack(Material.STICK));

        breakMachine();

        Assertions.assertEquals(1, world.getEntitiesByClass(Item.class).size());
    }

    @Test
    void anExplosionLeavesTheMachineToo() {
        onBreak = block -> BlockStorage.getInventory(block).dropItems(block.getLocation(), 3);
        List<Block> blocks = new ArrayList<>(Collections.singletonList(machine));

        server.getPluginManager().callEvent(new BlockExplodeEvent(world.getBlockAt(2, 64, 1), world.getBlockAt(2, 64, 1).getState(), blocks, 1F, org.bukkit.ExplosionResult.DESTROY));

        Assertions.assertTrue(blocks.isEmpty());
        assertUntouched();
    }

    @Test
    void aWorkingHandlerStillBreaksTheMachine() {
        onBreak = null;

        Assertions.assertFalse(breakMachine().isCancelled());

        Slimefun.getTickerTask().run();
        Assertions.assertFalse(BlockStorage.hasBlockInfo(machine));
        Assertions.assertEquals(7, onTheGround(Material.DIAMOND));
    }

    @Test
    void aToolEarnsNothingWithABlockThatStaysUnderAFaultyOne() {
        Block ore = placeUnderFaultyPlant(Material.IRON_ORE);
        Player player = holding(tool((event, tool, fortune, drops) -> drops.add(new ItemStack(Material.IRON_INGOT))));

        Assertions.assertTrue(breakBlock(ore, player).isCancelled());
        Assertions.assertTrue(breakBlock(ore, player).isCancelled());

        Assertions.assertEquals(Material.IRON_ORE, ore.getType());
        Assertions.assertEquals(0, onTheGround(Material.IRON_INGOT));
    }

    @Test
    void whatAToolDropsItselfIsTakenBackWithABlockThatStays() {
        onBreak = block -> {};
        Player player = holding(tool((event, tool, fortune, drops) -> {
            drops.add(new ItemStack(Material.IRON_INGOT));
            world.dropItemNaturally(event.getBlock().getLocation(), new ItemStack(Material.SPAWNER));
            world.dropItemNaturally(event.getBlock().getRelative(BlockFace.EAST).getLocation(), new ItemStack(Material.COBBLESTONE));
        }));

        Assertions.assertTrue(breakBlock(machine, player).isCancelled());

        Assertions.assertEquals(0, onTheGround(Material.IRON_INGOT));
        Assertions.assertEquals(0, onTheGround(Material.SPAWNER));
        Assertions.assertEquals(1, onTheGround(Material.COBBLESTONE), "it belongs to another block, which is gone");
        assertUntouched();
    }

    @Test
    void whatAToolTookItselfStaysWithThePlayer() {
        Block ore = placeUnderFaultyPlant(Material.IRON_ORE);
        Player player = holding(tool((event, tool, fortune, drops) -> {
            event.getBlock().setType(Material.AIR);
            world.dropItemNaturally(event.getBlock().getLocation(), new ItemStack(Material.IRON_INGOT));
            drops.add(new ItemStack(Material.COAL));
        }));

        breakBlock(ore, player);

        Assertions.assertEquals(1, onTheGround(Material.IRON_INGOT));
        Assertions.assertEquals(1, onTheGround(Material.COAL));
    }

    @Test
    void aVanillaBlockIsBrokenWithoutASearchForItems() {
        Block stone = world.getBlockAt(8, 64, 8);
        stone.setType(Material.STONE);
        int before = world.searches;

        breakBlock(stone, server.addPlayer());
        Assertions.assertEquals(before, world.searches);

        onBreak = block -> {};
        breakMachine();
        Assertions.assertTrue(world.searches > before);
    }

    @Test
    void aToolEarnsWhatItShouldWithABlockThatGoes() {
        Block ore = world.getBlockAt(8, 64, 8);
        ore.setType(Material.IRON_ORE);

        breakBlock(ore, holding(tool((event, tool, fortune, drops) -> drops.add(new ItemStack(Material.IRON_INGOT)))));

        Assertions.assertEquals(1, onTheGround(Material.IRON_INGOT));
    }

    @Test
    void anExplosiveToolLeavesAFaultyMachineAndTakesTheOthers() {
        onBreak = block -> BlockStorage.getInventory(block).dropItems(block.getLocation(), 3);
        Block working = placeWorkingMachine(machine.getRelative(2, 0, 0));
        Block stone = machine.getRelative(1, 0, 0);
        stone.setType(Material.STONE);

        Assertions.assertFalse(breakBlock(stone, holding(explosivePickaxe())).isCancelled());

        assertUntouched();
        Assertions.assertEquals(Material.AIR, working.getType());
        Assertions.assertEquals(1, onTheGround(Material.BEACON));
    }

    @Test
    void anExplosiveToolStillGivesWhatWentAroundABlockThatStays() {
        onBreak = block -> {};
        Block working = placeWorkingMachine(machine.getRelative(1, 0, 0));

        Assertions.assertTrue(breakBlock(machine, holding(explosivePickaxe())).isCancelled());

        assertUntouched();
        Assertions.assertEquals(Material.AIR, working.getType());
        Assertions.assertEquals(1, onTheGround(Material.BEACON));
    }

    @Test
    void anExplosiveToolLeavesABlockUnderAFaultyOne() {
        Block ore = placeUnderFaultyPlant(Material.IRON_ORE);
        Block stone = ore.getRelative(BlockFace.DOWN);
        stone.setType(Material.STONE);

        breakBlock(stone, holding(explosivePickaxe()));

        Assertions.assertEquals(Material.IRON_ORE, ore.getType());
        Assertions.assertEquals(Material.OAK_SAPLING, ore.getRelative(BlockFace.UP).getType());
        Assertions.assertEquals(ID, BlockStorage.checkID(ore.getRelative(BlockFace.UP)));
    }

    @Test
    void aMiningAndroidLeavesTheMachine() {
        new MiningAndroidListener(Slimefun.instance());
        onBreak = block -> BlockStorage.getInventory(block).dropItems(block.getLocation(), 3);
        AndroidMineEvent event = new AndroidMineEvent(machine, new AndroidInstance(null, machine));

        server.getPluginManager().callEvent(event);

        Assertions.assertTrue(event.isCancelled());
        assertUntouched();
    }

    @Test
    void aVanillaContainerKeepsWhatTheHandlerTook() {
        machine.setType(Material.CHEST);
        Inventory chest = ((Chest) machine.getState()).getInventory();
        chest.setItem(5, new ItemStack(Material.GOLD_INGOT, 9));
        onBreak = block -> {
            block.getWorld().dropItemNaturally(block.getLocation(), chest.getItem(5));
            chest.clear();
        };

        breakMachine();

        Assertions.assertEquals(new ItemStack(Material.GOLD_INGOT, 9), ((Chest) machine.getState()).getInventory().getItem(5));
        Assertions.assertEquals(0, onTheGround(Material.GOLD_INGOT));
    }

    @Test
    void whatWasStackedOntoALyingItemIsTakenBack() {
        Item lying = world.dropItem(machine.getLocation(), new ItemStack(Material.STICK));
        onBreak = block -> lying.setItemStack(new ItemStack(Material.STICK, lying.getItemStack().getAmount() + 7));

        breakMachine();
        breakMachine();

        Assertions.assertEquals(1, onTheGround(Material.STICK));
    }

    @Test
    void anItemOnDisplayThatTheHandlerReplacedStays() {
        Item shown = world.dropItem(new Location(world, 1.5, 65.2, 1.5), new ItemStack(Material.NETHERITE_INGOT));
        onBreak = block -> {
            new ArrayList<>(world.getEntitiesByClass(Item.class)).forEach(Item::remove);
            block.getWorld().dropItemNaturally(block.getLocation(), shown.getItemStack());
        };

        breakMachine();
        breakMachine();

        Assertions.assertEquals(1, onTheGround(Material.NETHERITE_INGOT));
    }

    @Test
    void anItemTheHandlerHandedOutIsNotLaidDownAgain() {
        Player player = server.addPlayer();
        world.dropItem(machine.getLocation(), new ItemStack(Material.NETHERITE_INGOT));
        onBreak = block -> new ArrayList<>(world.getEntitiesByClass(Item.class)).forEach(item -> {
            player.getInventory().addItem(item.getItemStack());
            item.remove();
        });

        breakMachine();
        breakMachine();

        Assertions.assertEquals(0, onTheGround(Material.NETHERITE_INGOT));
    }

    @Test
    void thePlayerIsToldEveryTimeAndTheLogOnce() throws ReflectiveOperationException {
        onBreak = block -> {};
        LocalizationService localization = Mockito.mock(LocalizationService.class);
        Field field = Slimefun.class.getDeclaredField("local");
        field.setAccessible(true);
        field.set(Slimefun.instance(), localization);
        AtomicInteger errors = new AtomicInteger();
        Slimefun.logger().setFilter(entry -> {
            if (entry.getThrown() instanceof NoSuchMethodError) {
                errors.incrementAndGet();
            }

            return true;
        });

        breakMachine();
        breakMachine();
        breakMachine();

        Assertions.assertEquals(1, errors.get());
        Mockito.verify(localization, Mockito.times(3)).sendMessage(Mockito.any(Player.class), Mockito.eq("messages.block-stays"));
    }

    private Block placeUnderFaultyPlant(Material type) {
        onBreak = block -> {};
        Block block = world.getBlockAt(8, 63, 8);
        block.setType(type);
        Block plant = block.getRelative(BlockFace.UP);
        plant.setType(Material.OAK_SAPLING);
        BlockStorage.addBlockInfo(plant, "id", ID, true);
        return block;
    }

    private Block placeWorkingMachine(Block block) {
        SlimefunItem item = new SlimefunItem(itemGroup, new SlimefunItemStack("BREAK_WORKING", Material.BEACON), RecipeType.NULL, new ItemStack[9]);
        item.register(Slimefun.instance());
        block.setType(Material.BEACON);
        BlockStorage.addBlockInfo(block, "id", "BREAK_WORKING", true);
        return block;
    }

    private SlimefunItem tool(ToolUseHandler handler) {
        SlimefunItem tool = new SlimefunItem(itemGroup, new SlimefunItemStack("FAULT_TOOL", Material.IRON_PICKAXE), RecipeType.NULL, new ItemStack[9]);
        tool.addItemHandler(handler);
        tool.register(Slimefun.instance());
        return tool;
    }

    private SlimefunItem explosivePickaxe() {
        allowBreakingEverywhere();
        ExplosiveTool pickaxe = new ExplosiveTool(itemGroup, new SlimefunItemStack("FAULT_EXPLOSIVE", Material.DIAMOND_PICKAXE), RecipeType.NULL, new ItemStack[9]);
        pickaxe.register(Slimefun.instance());
        return pickaxe;
    }

    private static void allowBreakingEverywhere() {
        ProtectionManager protection = Mockito.mock(ProtectionManager.class);
        Mockito.when(protection.hasPermission(Mockito.any(), Mockito.any(Location.class), Mockito.any())).thenReturn(true);

        try {
            Field field = IntegrationsManager.class.getDeclaredField("protectionManager");
            field.setAccessible(true);
            field.set(Slimefun.getIntegrations(), protection);
        } catch (ReflectiveOperationException x) {
            throw new IllegalStateException(x);
        }
    }

    private Player holding(SlimefunItem tool) {
        Player player = server.addPlayer();
        player.setGameMode(GameMode.SURVIVAL);
        player.getInventory().setItemInMainHand(tool.getItem().clone());
        return player;
    }

    private BlockBreakEvent breakBlock(Block block, Player player) {
        BlockBreakEvent event = new BlockBreakEvent(block, player);
        server.getPluginManager().callEvent(event);
        return event;
    }

    private BlockBreakEvent breakMachine() {
        return breakBlock(machine, server.addPlayer());
    }

    private void assertUntouched() {
        Slimefun.getTickerTask().run();
        Assertions.assertEquals(Material.FURNACE, machine.getType());
        Assertions.assertEquals(ID, BlockStorage.checkID(machine));
        Assertions.assertEquals("12", BlockStorage.getLocationInfo(machine.getLocation(), "stored"));
        Assertions.assertEquals(new ItemStack(Material.DIAMOND, 7), BlockStorage.getInventory(machine).getItemInSlot(3));
        Assertions.assertEquals(new ItemStack(Material.EMERALD, 5), BlockStorage.getInventory(machine).getItemInSlot(4));
        Assertions.assertEquals(0, onTheGround(Material.DIAMOND));
    }

    private int onTheGround(Material type) {
        return world.getEntitiesByClass(Item.class).stream().map(Item::getItemStack).filter(stack -> stack.getType() == type).mapToInt(ItemStack::getAmount).sum();
    }

    private final class FaultyHandler extends BlockBreakHandler {

        private FaultyHandler() {
            super(true, true);
        }

        @Override
        public void onPlayerBreak(BlockBreakEvent event, ItemStack item, List<ItemStack> drops) {
            handle(event.getBlock(), drops);
        }

        @Override
        public void onExplode(Block block, List<ItemStack> drops) {
            handle(block, drops);
        }

        @Override
        public void onAndroidBreak(AndroidMineEvent event) {
            handle(event.getBlock(), new ArrayList<>());
        }

        private void handle(Block block, List<ItemStack> drops) {
            if (onBreak == null) {
                BlockStorage.getInventory(block).dropItems(block.getLocation(), 3, 4);
                return;
            }

            drops.add(new ItemStack(Material.DIAMOND));
            onBreak.accept(block);
            throw new NoSuchMethodError("NewCore.something");
        }
    }

    private static final class QuietWorld extends WorldMock {

        private int searches;

        private QuietWorld() {
            setName("break-fault");
        }

        @Override
        public <T> void playEffect(Location location, Effect effect, T data) {}

        @Override
        public void playEffect(Location location, Effect effect, int data) {}

        @Override
        public Collection<Entity> getNearbyEntities(Location location, double x, double y, double z) {
            searches++;
            return super.getNearbyEntities(location, x, y, z);
        }

        @Override
        public boolean createExplosion(Location location, float power) {
            return true;
        }
    }

    private static final class MachineMenu extends BlockMenuPreset {

        private MachineMenu() {
            super(ID, ID);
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
            return new int[] { 3, 4 };
        }
    }
}
