package io.github.thebusybiscuit.slimefun5.core.networks.cargo;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.world.WorldMock;

import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;
import io.github.thebusybiscuit.slimefun5.utils.itemstack.ItemStackWrapper;

import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;
import me.mrCookieSlime.Slimefun.api.inventory.DirtyChestMenu;
import me.mrCookieSlime.Slimefun.api.item_transport.ItemTransportFlow;

/** Cargo neither loses nor multiplies what it carries when a machine it serves throws. */
class CargoFaultTest {

    private static final int SLOT = 4;

    private WorldMock world;
    private Block source;
    private Block target;
    private boolean failingSlots;
    private boolean failingChange;
    private boolean failingPutBack;

    @BeforeEach
    void setUp() {
        world = MockBukkit.mock().addSimpleWorld("cargo-fault");
        MockBukkit.load(Slimefun.class);
        new BlockStorage(world);
        ItemGroup itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "cargo_fault"), new ItemStack(Material.STONE));
        new SlimefunItem(itemGroup, SlimefunItems.CARGO_INPUT_NODE, RecipeType.NULL, new ItemStack[9]).register(Slimefun.instance());
        new SlimefunItem(itemGroup, SlimefunItems.CARGO_MANAGER, RecipeType.NULL, new ItemStack[9]).register(Slimefun.instance());
        source = machine(itemGroup, "SOURCE", 0);
        target = machine(itemGroup, "TARGET", 1);
        BlockStorage.getInventory(source).replaceExistingItem(SLOT, new ItemStack(Material.DIAMOND, 7), false);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void theStackReturnsWhenTheTargetCannotNameItsSlots() {
        failingSlots = true;

        route(3);

        assertAmounts(7, 0, 0);
    }

    @Test
    void theStackReturnsWhenTheTargetRefusesTheChange() {
        failingChange = true;

        route(3);

        assertAmounts(7, 0, 0);
    }

    @Test
    void nothingIsMultipliedWhenTheTargetRefusesToAddToAStack() {
        BlockStorage.getInventory(target).replaceExistingItem(SLOT, new ItemStack(Material.DIAMOND, 60), false);
        failingChange = true;

        route(3);

        assertAmounts(7, 60, 0);
    }

    @Test
    void theStackLiesOnTheGroundWhenTheSourceTakesItNoMore() {
        failingSlots = true;
        failingPutBack = true;

        route(1);

        assertAmounts(0, 0, 7);
    }

    @Test
    void aWorkingTargetStillReceivesTheStack() {
        route(1);

        assertAmounts(0, 7, 0);
    }

    private void assertAmounts(int inSource, int inTarget, int onTheGround) {
        Assertions.assertEquals(inSource, amountIn(source), "in the source");
        Assertions.assertEquals(inTarget, amountIn(target), "in the target");
        Assertions.assertEquals(onTheGround, world.getEntitiesByClass(Item.class).stream().mapToInt(item -> item.getItemStack().getAmount()).sum(), "on the ground");
    }

    private static int amountIn(Block block) {
        ItemStack stack = BlockStorage.getInventory(block).getItemInSlot(SLOT);
        return stack == null ? 0 : stack.getAmount();
    }

    private void route(int times) {
        Location input = world.getBlockAt(0, 65, 0).getLocation();
        Location output = world.getBlockAt(1, 65, 0).getLocation();
        Map<Location, Block> attached = new HashMap<>();
        attached.put(input, source);
        attached.put(output, target);
        TestNet network = new TestNet(input, attached);

        for (int i = 0; i < times; i++) {
            new CargoNetworkTask(network, Collections.singletonMap(input, 0), Collections.singletonMap(0, List.of(output))).run();
        }
    }

    private Block machine(ItemGroup itemGroup, String id, int x) {
        new SlimefunItem(itemGroup, new SlimefunItemStack(id, Material.FURNACE), RecipeType.NULL, new ItemStack[9]).register(Slimefun.instance());
        new MachineMenu(id);
        Block block = world.getBlockAt(x, 64, 0);
        block.setType(Material.FURNACE);
        block.getChunk().load();
        BlockStorage.addBlockInfo(block, "id", id, true);
        return block;
    }

    private static final class TestNet extends CargoNet {

        private final Map<Location, Block> attached;

        private TestNet(Location regulator, Map<Location, Block> attached) {
            super(regulator);
            this.attached = attached;
        }

        @Override
        protected Optional<Block> getAttachedBlock(Location l) {
            return Optional.ofNullable(attached.get(l));
        }

        @Override
        protected ItemFilter getItemFilter(Block node) {
            return new ItemFilter(node) {

                @Override
                public boolean test(ItemStack item) {
                    return item != null;
                }
            };
        }
    }

    private final class MachineMenu extends BlockMenuPreset {

        private final boolean isTarget;

        private MachineMenu(String id) {
            super(id, id);
            isTarget = "TARGET".equals(id);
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
            if (isTarget && failingSlots) {
                throw new NoSuchMethodError("NewCore.something");
            }

            return new int[] { SLOT };
        }

        @Override
        protected ItemStack onItemStackChange(DirtyChestMenu menu, int slot, ItemStack previous, ItemStack next) {
            if (isTarget ? failingChange : failingPutBack && next != null) {
                throw new IllegalStateException("a bug");
            }

            return next;
        }
    }
}
