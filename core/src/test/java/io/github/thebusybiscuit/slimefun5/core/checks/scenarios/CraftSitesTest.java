package io.github.thebusybiscuit.slimefun5.core.checks.scenarios;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import io.github.thebusybiscuit.slimefun5.api.MinecraftVersion;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckContext;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckStep;
import io.github.thebusybiscuit.slimefun5.core.checks.Findings;
import io.github.thebusybiscuit.slimefun5.core.checks.Stage;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.Sandbox;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.SandboxPlayer;
import io.github.thebusybiscuit.slimefun5.core.multiblocks.MultiBlockAssembler;
import io.github.thebusybiscuit.slimefun5.core.multiblocks.MultiBlockMachine;
import io.github.thebusybiscuit.slimefun5.core.multiblocks.MultiBlockOwnership;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;

import me.mrCookieSlime.Slimefun.api.BlockStorage;

class CraftSitesTest {

    private ServerMock server;
    private ItemGroup itemGroup;
    private Sandbox sandbox;
    private SandboxPlayer builder;
    private Findings findings;
    private CraftSites sites;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        itemGroup = new ItemGroup(new NamespacedKey(Slimefun.instance(), "craft_sites"), new ItemStack(Material.STONE));
        sandbox = Sandbox.open(true);
        builder = sandbox.join("builder", "en_us");
        findings = new Findings(line -> {});
        sites = new CraftSites(sandbox, new CraftFindings(new CheckContext(findings, Stage.MAX, true)));
    }

    @AfterEach
    void tearDown() {
        Sandbox.closeOpen();
        MockBukkit.unmock();
    }

    @Test
    void aStructureIsBuiltAndMatches() {
        MultiBlockMachine machine = dispenserUnderTable("SITE_TABLE");

        CraftSites.CraftSite site = sites.build(machine, 0, builder);

        Assertions.assertNotNull(site, () -> findings.lines().toString());
        Assertions.assertEquals(sandbox.world().blockAt(0, 65, 256), site.center());
        Assertions.assertEquals(Material.CRAFTING_TABLE, site.center().getType());
        Assertions.assertEquals(site.center().getRelative(BlockFace.DOWN), site.dispenser());
        Assertions.assertEquals(Material.DISPENSER, site.dispenser().getType());
        Assertions.assertTrue(machine.getMultiBlock().matches(site.center()));
        Assertions.assertTrue(sites.stands(site));
        Assertions.assertEquals(0, findings.count(), () -> findings.lines().toString());
    }

    @Test
    void sitesOfOneMachineShareARowAndEachMachineHasItsOwn() {
        MultiBlockMachine first = dispenserUnderTable("SITE_FIRST");
        MultiBlockMachine second = dispenserUnderTable("SITE_SECOND");

        CraftSites.CraftSite firstSecondSite = sites.build(first, 1, builder);
        CraftSites.CraftSite secondFirstSite = sites.build(second, 0, builder);

        Assertions.assertEquals(sandbox.world().blockAt(4, 65, 256), firstSecondSite.center());
        Assertions.assertEquals(sandbox.world().blockAt(0, 65, 264), secondFirstSite.center());
        Assertions.assertEquals(sandbox.world().blockAt(8, 65, 1032), sites.altarAt(33));
    }

    @Test
    void aRefusedBuildIsReportedOncePerMachine() {
        MultiBlockMachine machine = dispenserUnderTable("SITE_BLOCKED");
        sandbox.world().blockAt(0, 64, 256).setType(Material.STONE);
        sandbox.world().blockAt(4, 64, 256).setType(Material.STONE);

        Assertions.assertNull(sites.build(machine, 0, builder));
        Assertions.assertNull(sites.build(machine, 1, builder));

        Assertions.assertFalse(builder.messages().isEmpty());
        Assertions.assertEquals(Collections.singletonList("[check:recipe-craft] SITE_BLOCKED: SITE_BLOCKED's structure cannot be built on this version: " + builder.messages().get(0)), findings.lines());
        Assertions.assertEquals(Material.STONE, sandbox.world().blockAt(0, 64, 256).getType());
    }

    @Test
    void aStructureThatDoesNotMatchIsReportedOncePerMachine() {
        MultiBlockMachine machine = dispenserUnderTable("SITE_BROKEN");
        CraftSites.CraftSite first = sites.build(machine, 0, builder);
        CraftSites.CraftSite second = sites.build(machine, 1, builder);
        first.center().setType(Material.AIR);
        second.center().setType(Material.AIR);

        Assertions.assertFalse(sites.stands(first));
        Assertions.assertFalse(sites.stands(second));

        Assertions.assertEquals(Collections.singletonList("[check:recipe-craft] SITE_BROKEN: SITE_BROKEN's structure cannot be built on this version: the built structure does not match"), findings.lines());
    }

    @Test
    void sitesAreClearedAfterACrash() {
        MultiBlockMachine machine = machineWithACustomCell("SITE_CRASHING");
        CraftSites.CraftSite site = sites.build(machine, 0, builder);
        Block coreCell = cellOf(site, Material.IRON_BLOCK);
        Assertions.assertEquals("SITE_CORE", BlockStorage.checkID(coreCell));
        Location near = site.center().getLocation().add(1.5, 1, 0.5);
        Item dropped = sandbox.world().world().spawn(near, Item.class);
        sandbox.world().world().dropItem(near, new ItemStack(Material.COBBLESTONE));
        Location owned = MultiBlockOwnership.ownershipKey(site.center());
        Assertions.assertEquals(site.dispenser().getLocation(), owned);
        Slimefun.getMultiBlockOwnership().setOwnerIfAbsent(owned, UUID.randomUUID());

        Assertions.assertThrows(IllegalStateException.class, crashingStep()::run);

        assertNothingStands(machine, site.center());
        Assertions.assertTrue(dropped.isDead());
        Assertions.assertEquals(Collections.emptyList(), sandbox.world().drops());
        Assertions.assertNull(Slimefun.getMultiBlockOwnership().getOwner(owned));
    }

    @Test
    void aBuildStillQueuedWhenAStepCrashesNeverLands() throws ReflectiveOperationException {
        MultiBlockMachine machine = machineWithACustomCell("SITE_QUEUED");
        Location owned = MultiBlockOwnership.ownershipKey(sandbox.world().blockAt(0, 65, 256));
        onAServer(() -> {
            CraftSites.CraftSite site = sites.build(machine, 0, builder);
            Assertions.assertEquals(Material.AIR, site.center().getType(), "placement is queued on a server");
            Slimefun.getMultiBlockOwnership().setOwnerIfAbsent(owned, UUID.randomUUID());
            sandbox.world().world().dropItem(site.center().getLocation(), new ItemStack(Material.COBBLESTONE));

            Assertions.assertThrows(IllegalStateException.class, crashingStep()::run);

            for (int tick = 0; tick <= CraftSites.BUILD_TICKS; tick++) {
                assertNothingStands(machine, site.center());
                Assertions.assertEquals(Collections.emptyList(), sandbox.world().drops());
                Assertions.assertNull(Slimefun.getMultiBlockOwnership().getOwner(owned));
                server.getScheduler().performOneTick();
            }
        });
    }

    @Test
    void aSiteRebuiltRightAfterACrashIsLeftStanding() throws ReflectiveOperationException {
        MultiBlockMachine machine = machineWithACustomCell("SITE_REBUILT");
        onAServer(() -> {
            sites.build(machine, 0, builder);
            Assertions.assertThrows(IllegalStateException.class, crashingStep()::run);
            CraftSites reopened = new CraftSites(sandbox, new CraftFindings(new CheckContext(findings, Stage.MAX, true)));

            CraftSites.CraftSite rebuilt = reopened.build(machine, 0, builder);
            server.getScheduler().performTicks(CraftSites.BUILD_TICKS + 1L);

            Assertions.assertTrue(machine.getMultiBlock().matches(rebuilt.center()));
            Assertions.assertEquals("SITE_CORE", BlockStorage.checkID(cellOf(rebuilt, Material.IRON_BLOCK)));
        });
    }

    @Test
    void aStepThatFinishesLeavesTheSitesStanding() throws Exception {
        CraftSites.CraftSite site = sites.build(dispenserUnderTable("SITE_STANDING"), 0, builder);

        Assertions.assertEquals(3, sites.clearingAfterACrash(() -> 3).run());

        Assertions.assertEquals(Material.CRAFTING_TABLE, site.center().getType());
    }

    @Test
    void theClickedBlockIsTheTriggerSide() {
        ItemStack[] structure = {null, new ItemStack(Material.GLASS), null, null, new ItemStack(Material.CRAFTING_TABLE), null, null, new ItemStack(Material.DISPENSER), null};
        CraftSites.CraftSite down = sites.build(machine("SITE_DOWN", structure, BlockFace.DOWN), 0, builder);
        CraftSites.CraftSite up = sites.build(machine("SITE_UP", structure.clone(), BlockFace.UP), 0, builder);

        Assertions.assertEquals(down.center().getRelative(BlockFace.UP), down.clicked());
        Assertions.assertEquals(down.center(), down.clicked().getRelative(BlockFace.DOWN));
        Assertions.assertEquals(up.center().getRelative(BlockFace.DOWN), up.clicked());
        Assertions.assertEquals(up.center(), up.clicked().getRelative(BlockFace.UP));
    }

    private CheckStep crashingStep() {
        return sites.clearingAfterACrash(() -> {
            throw new IllegalStateException("crashed mid-batch");
        });
    }

    private void assertNothingStands(MultiBlockMachine machine, Block center) {
        Material[] layout = machine.getMultiBlock().getStructure();
        Block[] cells = MultiBlockAssembler.cellsAround(center, builder.player());
        for (int index = 0; index < layout.length; index++) {
            if (layout[index] != null) {
                Block cell = cells[index];
                Assertions.assertEquals(Material.AIR, cell.getType(), cell::toString);
                Assertions.assertFalse(BlockStorage.hasBlockInfo(cell), cell::toString);
            }
        }
    }

    private MultiBlockMachine machineWithACustomCell(String id) {
        SlimefunItem core = SlimefunItem.getById("SITE_CORE");
        if (core == null) {
            core = new SlimefunItem(itemGroup, new SlimefunItemStack("SITE_CORE", Material.IRON_BLOCK), RecipeType.NULL, new ItemStack[9]);
            core.register(Slimefun.instance());
        }
        ItemStack[] structure = {null, null, null, core.getItem().clone(), new ItemStack(Material.CRAFTING_TABLE), null, null, new ItemStack(Material.DISPENSER), null};
        return machine(id, structure, BlockFace.SELF);
    }

    /** Runs {@code body} with {@link Slimefun#runSync} going through the scheduler, as on a server. */
    private static void onAServer(Runnable body) throws ReflectiveOperationException {
        MinecraftVersion unitTest = Slimefun.getMinecraftVersion();
        setMinecraftVersion(MinecraftVersion.MINECRAFT_1_21);
        try {
            body.run();
        } finally {
            setMinecraftVersion(unitTest);
        }
    }

    private static void setMinecraftVersion(MinecraftVersion version) throws ReflectiveOperationException {
        Field field = Slimefun.class.getDeclaredField("minecraftVersion");
        field.setAccessible(true);
        field.set(Slimefun.instance(), version);
    }

    private static Block cellOf(CraftSites.CraftSite site, Material type) {
        for (Block cell : site.blocks()) {
            if (cell.getType() == type) {
                return cell;
            }
        }
        throw new AssertionError("no " + type + " cell in " + site.blocks());
    }

    private MultiBlockMachine dispenserUnderTable(String id) {
        ItemStack[] structure = {null, null, null, null, new ItemStack(Material.CRAFTING_TABLE), null, null, new ItemStack(Material.DISPENSER), null};
        return machine(id, structure, BlockFace.SELF);
    }

    private MultiBlockMachine machine(String id, ItemStack[] structure, BlockFace trigger) {
        MultiBlockMachine machine = new MultiBlockMachine(itemGroup, new SlimefunItemStack(id, Material.CRAFTING_TABLE), structure, trigger) {

            @Override
            public void onInteract(Player player, Block block) {}
        };
        machine.register(Slimefun.instance());
        return machine;
    }
}
