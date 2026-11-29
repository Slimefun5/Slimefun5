package io.github.thebusybiscuit.slimefun5.core.machines;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import com.cryptomorin.xseries.XMaterial;

import io.github.thebusybiscuit.slimefun5.api.MinecraftVersion;
import io.github.thebusybiscuit.slimefun5.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.multiblocks.MultiBlockMachine;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun5.implementation.items.altar.AncientAltar;
import io.github.thebusybiscuit.slimefun5.implementation.items.autocrafters.AbstractRecipe;
import io.github.thebusybiscuit.slimefun5.implementation.items.electric.machines.AutoDrier;
import io.github.thebusybiscuit.slimefun5.implementation.items.tools.GoldPan;
import io.github.thebusybiscuit.slimefun5.implementation.settings.GoldPanDrop;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.DataValues;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.LegacyDataValueStack;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.MaterialCompat;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.SimulatedVersion;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.StandIns;

import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.AContainer;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.AGenerator;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineFuel;

class VersionItemFormsTest {

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
        MockBukkit.load(Slimefun.class);
        Slimefun.getRegistry().getMenuPresets().clear();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void aMaterialTheVersionHasIsNoStandIn() {
        Assertions.assertFalse(MaterialCompat.isStandIn(MaterialCompat.stack(XMaterial.PAPER, 2)));
        Assertions.assertTrue(MaterialCompat.isStandIn(StandIns.of(XMaterial.SWEET_BERRIES, 1)));
    }

    @Test
    void aStandInShowsTheSubstituteOrPaper() {
        Assertions.assertEquals(Material.DIAMOND, StandIns.of(XMaterial.NETHERITE_INGOT, 9).getType());
        Assertions.assertEquals(9, StandIns.of(XMaterial.NETHERITE_INGOT, 9).getAmount());
        Assertions.assertEquals(Material.PAPER, StandIns.of(XMaterial.SWEET_BERRIES, 1).getType());
    }

    @Test
    void aRecipeWithAStandInInputIsNotRegistered() {
        AContainer machine = machine("STAND_IN_INPUT");
        machine.registerRecipe(1, new ItemStack[] { new ItemStack(Material.IRON_INGOT), StandIns.of(XMaterial.SWEET_BERRIES, 1) }, new ItemStack[] { new ItemStack(Material.APPLE) });

        Assertions.assertTrue(machine.getMachineRecipes().isEmpty());
    }

    @Test
    void aRecipeWithAStandInOutputIsNotRegistered() {
        AContainer machine = machine("STAND_IN_OUTPUT");
        machine.registerRecipe(1, StandIns.of(XMaterial.NETHERITE_INGOT, 9), StandIns.of(XMaterial.NETHERITE_BLOCK, 1));
        machine.registerRecipe(1, new ItemStack(Material.POTION), StandIns.of(XMaterial.LINGERING_POTION, 1));

        Assertions.assertTrue(machine.getMachineRecipes().isEmpty());
    }

    @Test
    void aRealPaperRecipeIsRegistered() {
        AContainer machine = machine("REAL_PAPER");
        machine.registerRecipe(1, new ItemStack(Material.PAPER), new ItemStack(Material.BOOK));
        machine.registerRecipe(1, new ItemStack(Material.SUGAR_CANE, 3), MaterialCompat.stack(XMaterial.PAPER, 3));

        Assertions.assertEquals(2, machine.getMachineRecipes().size());
    }

    @Test
    void aStandInFuelIsNotRegistered() {
        AGenerator generator = generator("STAND_IN_FUEL");
        generator.registerFuel(new MachineFuel(2, StandIns.of(XMaterial.DRIED_KELP, 1)));
        generator.registerFuel(new MachineFuel(2, new ItemStack(Material.LAVA_BUCKET), StandIns.of(XMaterial.SWEET_BERRIES, 1)));

        Assertions.assertTrue(generator.getFuelTypes().isEmpty());
    }

    @Test
    void aRealPaperFuelIsRegistered() {
        AGenerator generator = generator("REAL_PAPER_FUEL");
        generator.registerFuel(new MachineFuel(2, new ItemStack(Material.PAPER)));

        Assertions.assertEquals(1, generator.getFuelTypes().size());
    }

    @Test
    void aGeneratorTakesNoDuplicateFuel() {
        AGenerator generator = generator("DUPLICATE_FUEL");
        generator.registerFuel(new MachineFuel(2, new ItemStack(Material.OAK_DOOR)));
        generator.registerFuel(new MachineFuel(2, new ItemStack(Material.OAK_DOOR)));

        Assertions.assertEquals(1, generator.getFuelTypes().size());
    }

    @Test
    void anItemMaterialIsKeptAsItIs() {
        AContainer machine = machine("ITEM_KEPT");
        ItemStack input = new ItemStack(Material.OAK_DOOR, 2);
        machine.registerRecipe(1, input, new ItemStack(Material.STICK));

        Assertions.assertSame(input, machine.getMachineRecipes().get(0).getInput()[0]);
    }

    @Test
    void aSlimefunItemIsKeptAsItIs() {
        AContainer machine = machine("SLIMEFUN_KEPT");
        ItemStack input = new SlimefunItemStack("ITEM_FORM_PROBE", Material.IRON_INGOT).item();
        machine.registerRecipe(1, input, new ItemStack(Material.IRON_BLOCK));

        Assertions.assertSame(input, machine.getMachineRecipes().get(0).getInput()[0]);
    }

    @Test
    void aClonedStandInIsStillAStandIn() {
        ItemStack clone = StandIns.of(XMaterial.SWEET_BERRIES, 3).clone();

        Assertions.assertTrue(MaterialCompat.isStandIn(clone));
        Assertions.assertEquals(3, clone.getAmount());
    }

    @Test
    void aFuelListTakesNoStandInAndNoDuplicate() {
        List<MachineFuel> fuels = new ArrayList<>();
        VersionItemForms.addFuel(fuels, new MachineFuel(8, new ItemStack(Material.COAL)));
        VersionItemForms.addFuel(fuels, new MachineFuel(4, new ItemStack(Material.COAL)));
        VersionItemForms.addFuel(fuels, new MachineFuel(70, StandIns.of(XMaterial.DRIED_KELP_BLOCK, 1)));
        VersionItemForms.addFuel(fuels, new MachineFuel(80, new ItemStack(Material.COAL_BLOCK)));

        Assertions.assertEquals(2, fuels.size());
        Assertions.assertEquals(16, fuels.get(0).getTicks());
        Assertions.assertEquals(Material.COAL_BLOCK, fuels.get(1).getInput().getType());
    }

    @Test
    void aWildcardFuelAndItsVariantAreOneFuelBelow113() throws ReflectiveOperationException {
        SimulatedVersion.set(MinecraftVersion.MINECRAFT_1_8);
        List<MachineFuel> fuels = new ArrayList<>();
        VersionItemForms.addFuel(fuels, new MachineFuel(2, new LegacyDataValueStack(Material.OAK_DOOR, DataValues.ANY, 1)));
        VersionItemForms.addFuel(fuels, new MachineFuel(2, new LegacyDataValueStack(Material.OAK_DOOR, 0, 1)));

        Assertions.assertEquals(1, fuels.size());
    }

    @Test
    void aWildcardFuelCoversItsVariantsWhicheverComesFirstBelow113() throws ReflectiveOperationException {
        SimulatedVersion.set(MinecraftVersion.MINECRAFT_1_8);
        List<MachineFuel> variantFirst = new ArrayList<>();
        VersionItemForms.addFuel(variantFirst, new MachineFuel(4, new LegacyDataValueStack(Material.OAK_LOG, 1, 1)));
        VersionItemForms.addFuel(variantFirst, new MachineFuel(4, new LegacyDataValueStack(Material.OAK_LOG, DataValues.ANY, 1)));
        List<MachineFuel> wildcardFirst = new ArrayList<>();
        VersionItemForms.addFuel(wildcardFirst, new MachineFuel(4, new LegacyDataValueStack(Material.OAK_LOG, DataValues.ANY, 1)));
        VersionItemForms.addFuel(wildcardFirst, new MachineFuel(4, new LegacyDataValueStack(Material.OAK_LOG, 1, 1)));

        Assertions.assertEquals(1, variantFirst.size());
        Assertions.assertEquals(DataValues.ANY, variantFirst.get(0).getInput().getDurability());
        Assertions.assertEquals(1, wildcardFirst.size());
        Assertions.assertEquals(DataValues.ANY, wildcardFirst.get(0).getInput().getDurability());
    }

    @Test
    void aMultiblockRecipeWithAStandInIsNeitherRegisteredNorShown() {
        MultiBlockMachine machine = multiblock("STAND_IN_MULTIBLOCK", StandIns.of(XMaterial.BLACKSTONE, 1), new ItemStack(Material.GRAVEL), new ItemStack(Material.COBBLESTONE), new ItemStack(Material.GRAVEL));
        machine.addRecipe(new ItemStack[] { StandIns.of(XMaterial.NETHERITE_INGOT, 1) }, new ItemStack(Material.DIAMOND));
        machine.load();

        Assertions.assertEquals(2, machine.getRecipes().size());
        Assertions.assertEquals(Material.COBBLESTONE, machine.getRecipes().get(0)[0].getType());
        Assertions.assertEquals(2, machine.getDisplayRecipes().size());
        Assertions.assertEquals(Material.COBBLESTONE, machine.getDisplayRecipes().get(0).getType());
    }

    @Test
    void aMultiblockRecipeDoesNotRewriteTheCraftedItemsRecipe() {
        MultiBlockMachine machine = multiblock("RECIPE_COPY_MULTIBLOCK");
        ItemStack[] itemRecipe = { new ItemStack(Material.IRON_INGOT), null };
        machine.addRecipe(itemRecipe, new ItemStack(Material.IRON_BLOCK));

        Assertions.assertEquals(2, machine.getRecipes().size());
        Assertions.assertNotSame(itemRecipe, machine.getRecipes().get(0));
    }

    @Test
    void theAutoDrierShowsOnlyItsRegisteredRecipes() {
        AutoDrier drier = new AutoDrier(itemGroup("AUTO_DRIER_PROBE"), new SlimefunItemStack("AUTO_DRIER_PROBE", Material.IRON_BLOCK), RecipeType.NULL, new ItemStack[9]);
        drier.setCapacity(100).setEnergyConsumption(1).setProcessingSpeed(1);
        drier.register(Slimefun.instance());

        Assertions.assertEquals(2 * drier.getMachineRecipes().size(), drier.getDisplayRecipes().size());
        Assertions.assertSame(drier.getMachineRecipes().get(0).getInput()[0], drier.getDisplayRecipes().get(0));
    }

    @Test
    void aPairListKeepsOnlyThePairsThatRunInTheirItemForm() {
        List<ItemStack> pairs = Arrays.asList(
                new ItemStack(Material.COBBLESTONE, 16), new ItemStack(Material.LAVA_BUCKET),
                StandIns.of(XMaterial.BLACKSTONE, 8), new ItemStack(Material.LAVA_BUCKET),
                new ItemStack(Material.WHEAT, 4), StandIns.of(XMaterial.SWEET_BERRIES, 1),
                new ItemStack(Material.STONE, 12), new ItemStack(Material.LAVA_BUCKET));

        List<ItemStack> resolved = VersionItemForms.resolvePairs(pairs);

        Assertions.assertEquals(4, resolved.size());
        Assertions.assertEquals(Material.COBBLESTONE, resolved.get(0).getType());
        Assertions.assertEquals(16, resolved.get(0).getAmount());
        Assertions.assertEquals(Material.STONE, resolved.get(2).getType());
        Assertions.assertEquals(Material.LAVA_BUCKET, resolved.get(3).getType());
    }

    @Test
    void existsIsFalseOnlyForAStackTheVersionLacks() {
        Assertions.assertTrue(VersionItemForms.exists(new ItemStack(Material.PAPER), null));
        Assertions.assertFalse(VersionItemForms.exists(new ItemStack(Material.PAPER), StandIns.of(XMaterial.SWEET_BERRIES, 1)));
    }

    @Test
    void theAutoCrafterRefusesAnItemWhoseRecipeHoldsAStandIn() {
        ItemStack[] standInRecipe = { StandIns.of(XMaterial.SWEET_BERRIES, 1), new ItemStack(Material.PAPER), null, null, null, null, null, null, null };
        ItemStack[] realRecipe = { new ItemStack(Material.PAPER), new ItemStack(Material.PAPER), null, null, null, null, null, null, null };
        SlimefunItem standIn = new SlimefunItem(itemGroup("CRAFTER_STAND_IN"), new SlimefunItemStack("CRAFTER_STAND_IN", Material.IRON_BLOCK), RecipeType.ENHANCED_CRAFTING_TABLE, standInRecipe);
        SlimefunItem real = new SlimefunItem(itemGroup("CRAFTER_REAL"), new SlimefunItemStack("CRAFTER_REAL", Material.IRON_BLOCK), RecipeType.ENHANCED_CRAFTING_TABLE, realRecipe);

        Assertions.assertNull(AbstractRecipe.of(standIn, RecipeType.ENHANCED_CRAFTING_TABLE));
        Assertions.assertNotNull(AbstractRecipe.of(real, RecipeType.ENHANCED_CRAFTING_TABLE));
    }

    @Test
    void anAltarRecipeWithAStandInIsNotRegistered() {
        AncientAltar altar = altar();
        ItemStack[] standInRecipe = altarRecipe(StandIns.of(XMaterial.SWEET_BERRIES, 1));
        ItemStack[] realRecipe = altarRecipe(new ItemStack(Material.PAPER));

        RecipeType.ANCIENT_ALTAR.register(standInRecipe, new ItemStack(Material.DIAMOND));
        Assertions.assertTrue(altar.getRecipes().isEmpty());

        RecipeType.ANCIENT_ALTAR.register(realRecipe, new ItemStack(Material.DIAMOND));
        Assertions.assertEquals(1, altar.getRecipes().size());
        Assertions.assertEquals(Material.PAPER, altar.getRecipes().get(0).getInput().get(0).getType());
    }

    @Test
    void anAltarRecipeDoesNotRewriteTheCraftedItemsRecipe() {
        altar();
        ItemStack[] itemRecipe = altarRecipe(new ItemStack(Material.PAPER));
        ItemStack[] copy = itemRecipe.clone();

        RecipeType.ANCIENT_ALTAR.register(itemRecipe, new ItemStack(Material.DIAMOND));

        Assertions.assertArrayEquals(copy, itemRecipe);
        for (int i = 0; i < copy.length; i++) {
            Assertions.assertSame(copy[i], itemRecipe[i]);
        }
    }

    @Test
    void aGoldPanDropTheVersionLacksIsNeitherDroppedNorShown() {
        GoldPan pan = new GoldPan(itemGroup("GOLD_PAN_PROBE"), new SlimefunItemStack("GOLD_PAN_PROBE", Material.BOWL), RecipeType.NULL, new ItemStack[9]) {

            @Override
            protected Set<GoldPanDrop> getGoldPanDrops() {
                Set<GoldPanDrop> drops = new HashSet<>();
                drops.add(new GoldPanDrop(this, "chance.FLINT", 50, new ItemStack(Material.FLINT)));
                drops.add(new GoldPanDrop(this, "chance.BERRIES", 50, StandIns.of(XMaterial.SWEET_BERRIES, 1)));
                return drops;
            }
        };
        pan.register(Slimefun.instance());
        pan.postRegister();

        List<ItemStack> display = pan.getDisplayRecipes();
        Assertions.assertEquals(2, display.size());
        Assertions.assertEquals(Material.FLINT, display.get(1).getType());

        for (int i = 0; i < 20; i++) {
            Assertions.assertEquals(Material.FLINT, pan.getRandomOutput().getType());
        }
    }

    private static AncientAltar altar() {
        AncientAltar altar = new AncientAltar(itemGroup("ALTAR_PROBE"), SlimefunItems.ANCIENT_ALTAR, RecipeType.NULL, new ItemStack[9]);
        altar.register(Slimefun.instance());
        Assertions.assertSame(altar, SlimefunItems.ANCIENT_ALTAR.getItem(AncientAltar.class));
        return altar;
    }

    private static ItemStack[] altarRecipe(ItemStack first) {
        ItemStack paper = new ItemStack(Material.PAPER);
        return new ItemStack[] { first, paper, paper, paper, new ItemStack(Material.DIAMOND), paper, paper, paper, paper };
    }

    private static MultiBlockMachine multiblock(String id, ItemStack... displayRecipes) {
        return new MultiBlockMachine(itemGroup(id), new SlimefunItemStack(id, Material.IRON_BLOCK), new ItemStack[9], displayRecipes, BlockFace.SELF) {

            @Override
            public void onInteract(Player p, Block b) {}
        };
    }

    private static ItemGroup itemGroup(String id) {
        return new ItemGroup(new NamespacedKey(Slimefun.instance(), id.toLowerCase(Locale.ROOT)), new ItemStack(Material.IRON_BLOCK));
    }

    private static AContainer machine(String id) {
        AContainer machine = new AContainer(itemGroup(id), new SlimefunItemStack(id, Material.IRON_BLOCK), RecipeType.NULL, new ItemStack[9]) {

            @Override
            public ItemStack getProgressBar() {
                return new ItemStack(Material.FLINT_AND_STEEL);
            }

            @Override
            public String getMachineIdentifier() {
                return id;
            }
        };
        machine.setCapacity(100).setEnergyConsumption(1).setProcessingSpeed(1);
        return machine;
    }

    private static AGenerator generator(String id) {
        return new AGenerator(itemGroup(id), new SlimefunItemStack(id, Material.IRON_BLOCK), RecipeType.NULL, new ItemStack[9]) {

            @Override
            public ItemStack getProgressBar() {
                return new ItemStack(Material.FLINT_AND_STEEL);
            }

            @Override
            protected void registerDefaultFuelTypes() {}
        };
    }
}
