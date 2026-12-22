package io.github.thebusybiscuit.slimefun5.core.checks.scenarios;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun5.core.checks.Check;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckContext;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckStep;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckThread;
import io.github.thebusybiscuit.slimefun5.core.checks.Stage;
import io.github.thebusybiscuit.slimefun5.core.machines.UncraftableItems;
import io.github.thebusybiscuit.slimefun5.core.machines.VersionItemForms;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun5.utils.SlimefunUtils;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.InventoryCompat;

import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.AContainer;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineRecipe;

/**
 * Routes every enabled item's recipe type to how it is crafted ({@link RecipeTypeRoute}) and reports the types and
 * items no route crafts: a type nothing crafts that is not marked obtained in the world, a type crafted in a menu
 * with no crafting contract, a type naming a missing or disabled machine, and an {@link AContainer} type whose item
 * is not among its machine's recipes. Every multiblock recipe is crafted through a right-click
 * ({@link MultiBlockCrafts}), every Ancient Altar recipe through its ritual ({@link AltarRituals}) and every
 * {@code minecraft:} type against the server's own recipes ({@link VanillaRecipes}).
 *
 * @implNote Harness only, like {@code machine-clock}, which runs the {@link AContainer} recipes this check proves
 *           the types lead to.
 */
public final class RecipeCraftCheck implements Check {

    static final String NAME = "recipe-craft";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public Stage stage() {
        return Stage.MAX;
    }

    @Override
    public CheckThread thread() {
        return CheckThread.MAIN;
    }

    @Override
    public boolean liveSafe() {
        return false;
    }

    @Override
    public Iterator<CheckStep> steps(CheckContext context) {
        CraftFindings findings = new CraftFindings(context);
        Map<RecipeTypeRoute, Map<RecipeType, List<SlimefunItem>>> routes = new EnumMap<>(RecipeTypeRoute.class);
        AtomicInteger crafted = new AtomicInteger();
        StepQueue steps = new StepQueue();
        MultiBlockCrafts multiBlocks = new MultiBlockCrafts(context.sandbox(), findings, steps);
        AltarRituals altars = new AltarRituals(context.sandbox(), findings, steps);
        VanillaRecipes vanilla = new VanillaRecipes(context.sandbox(), findings);
        steps.then(() -> {
            routes.putAll(route(Slimefun.getRegistry().getEnabledSlimefunItems()));
            reportTypes(routes, findings);
            return 0;
        });
        steps.thenPlanned(() -> {
            List<CheckStep> planned = new ArrayList<>();
            for (Map.Entry<RecipeType, List<SlimefunItem>> type : typesOf(routes, RecipeTypeRoute.MACHINE_RECIPES).entrySet()) {
                planned.add(() -> {
                    crafted.addAndGet(findMachineRecipes(type.getKey(), type.getValue(), findings));
                    return 0;
                });
            }
            return planned;
        });
        steps.thenPlanned(() -> multiBlocks.plan(typesOf(routes, RecipeTypeRoute.MULTIBLOCK)));
        steps.thenPlanned(() -> altars.plan(typesOf(routes, RecipeTypeRoute.ALTAR)));
        steps.thenPlanned(() -> vanilla.plan(typesOf(routes, RecipeTypeRoute.VANILLA)));
        steps.then(() -> {
            findings.finish();
            Slimefun.logger().info(summary(routes, crafted.get() + multiBlocks.crafted() + altars.crafted() + vanilla.crafted(), findings.problems(), multiBlocks.notCrafted()));
            return 0;
        });
        return steps;
    }

    /**
     * Each item under its type, each type under its route.
     *
     * @implNote An item with no type is left to {@code recipe}, which reports it. An item the guide hides as
     *           uncraftable on this version ({@link UncraftableItems}) is {@link RecipeTypeRoute#NOT_ON_THIS_VERSION}
     *           on every route but {@link RecipeTypeRoute#WORLD}, where its recipe only describes how it is found.
     */
    @Nonnull
    static Map<RecipeTypeRoute, Map<RecipeType, List<SlimefunItem>>> route(@Nonnull Collection<SlimefunItem> items) {
        Map<RecipeTypeRoute, Map<RecipeType, List<SlimefunItem>>> routes = new EnumMap<>(RecipeTypeRoute.class);
        Map<RecipeType, RecipeTypeRoute> routeOfType = new LinkedHashMap<>();
        Set<SlimefunItem> uncraftable = UncraftableItems.find(items);
        for (SlimefunItem item : items) {
            RecipeType type = item.getRecipeType();
            if (type == null) {
                continue;
            }
            RecipeTypeRoute route = routeOfType.computeIfAbsent(type, RecipeTypeRoute::of);
            if (route != RecipeTypeRoute.WORLD && uncraftable.contains(item)) {
                route = RecipeTypeRoute.NOT_ON_THIS_VERSION;
            }
            routes.computeIfAbsent(route, unused -> new LinkedHashMap<>()).computeIfAbsent(type, unused -> new ArrayList<>()).add(item);
        }
        return routes;
    }

    private static void reportTypes(Map<RecipeTypeRoute, Map<RecipeType, List<SlimefunItem>>> routes, CraftFindings findings) {
        for (Map.Entry<RecipeType, List<SlimefunItem>> type : typesOf(routes, RecipeTypeRoute.UNCRAFTED).entrySet()) {
            String key = type.getKey().getKey().toString();
            findings.report(key, key, type.getValue().size() + " items use this type, which no machine crafts and which is not marked obtained in the world");
        }
        for (Map.Entry<RecipeType, List<SlimefunItem>> type : typesOf(routes, RecipeTypeRoute.MENU).entrySet()) {
            String key = type.getKey().getKey().toString();
            findings.report(key, key, type.getValue().size() + " items use this type, crafted in " + type.getKey().getMachineId() + "'s menu, which declares no crafting contract");
        }
        reportMachine(typesOf(routes, RecipeTypeRoute.UNREGISTERED_MACHINE), "not registered", findings);
        reportMachine(typesOf(routes, RecipeTypeRoute.DISABLED_MACHINE), "disabled", findings);
    }

    private static void reportMachine(Map<RecipeType, List<SlimefunItem>> types, String state, CraftFindings findings) {
        for (Map.Entry<RecipeType, List<SlimefunItem>> type : types.entrySet()) {
            String machineId = type.getKey().getMachineId();
            for (SlimefunItem item : type.getValue()) {
                findings.report(machineId, subject(item, type.getKey()), "names " + machineId + ", which is " + state);
            }
        }
    }

    /** @return how many of the items are among the machine's recipes */
    private static int findMachineRecipes(RecipeType type, List<SlimefunItem> items, CraftFindings findings) {
        AContainer machine = (AContainer) type.getMachine();
        int found = 0;
        for (SlimefunItem item : items) {
            ItemStack[] inputs = presentCopies(item.getRecipe());
            ItemStack[] outputs = presentCopies(new ItemStack[] {item.getRecipeOutput()});
            if (VersionItemForms.resolve(inputs, outputs) && isAmongRecipes(inputs, outputs, machine.getMachineRecipes())) {
                found++;
            } else {
                findings.report(machine.getId(), subject(item, type), "is not among " + machine.getId() + "'s recipes");
            }
        }
        return found;
    }

    static boolean isAmongRecipes(ItemStack[] inputs, ItemStack[] outputs, List<MachineRecipe> recipes) {
        for (MachineRecipe recipe : recipes) {
            if (sameStacks(inputs, recipe.getInput()) && givesOnly(outputs, recipe)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether both hold the same stacks in any order, as an {@link AContainer} takes its inputs from any input slot.
     */
    private static boolean sameStacks(ItemStack[] declared, ItemStack[] machine) {
        List<ItemStack> unmatched = new ArrayList<>();
        Collections.addAll(unmatched, presentCopies(machine));
        if (unmatched.size() != declared.length) {
            return false;
        }
        for (ItemStack stack : declared) {
            if (!removeEqual(unmatched, stack)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether the recipe gives every one of the {@code declared} stacks and beside them nothing but the emptied
     * containers of the inputs it consumes, which an item's single declared output cannot name.
     */
    private static boolean givesOnly(ItemStack[] declared, MachineRecipe recipe) {
        List<ItemStack> unmatched = new ArrayList<>();
        Collections.addAll(unmatched, presentCopies(recipe.getOutput()));
        for (ItemStack stack : declared) {
            if (!removeEqual(unmatched, stack)) {
                return false;
            }
        }
        for (ItemStack input : presentCopies(recipe.getInput())) {
            ItemStack container = emptiedContainer(input);
            if (container != null) {
                removeEqual(unmatched, container);
            }
        }
        return unmatched.isEmpty();
    }

    @Nullable
    private static ItemStack emptiedContainer(ItemStack input) {
        SlimefunItem item = SlimefunItem.getByItem(input);
        if (item == null) {
            return InventoryCompat.emptyContainerOf(input);
        }
        boolean isBucket = item.getId().equals(SlimefunItems.OIL_BUCKET.getItemId()) || item.getId().equals(SlimefunItems.FUEL_BUCKET.getItemId());
        return isBucket ? new ItemStack(Material.BUCKET, input.getAmount()) : null;
    }

    private static boolean removeEqual(List<ItemStack> stacks, ItemStack wanted) {
        for (Iterator<ItemStack> iterator = stacks.iterator(); iterator.hasNext();) {
            ItemStack stack = iterator.next();
            if (stack.getAmount() == wanted.getAmount() && SlimefunUtils.isItemSimilar(stack, wanted, true, false)) {
                iterator.remove();
                return true;
            }
        }
        return false;
    }

    private static ItemStack[] presentCopies(ItemStack[] stacks) {
        List<ItemStack> present = new ArrayList<>();
        for (ItemStack stack : stacks) {
            if (stack != null && stack.getType() != Material.AIR) {
                present.add(stack.clone());
            }
        }
        return present.toArray(new ItemStack[0]);
    }

    static String subject(SlimefunItem item, RecipeType type) {
        return item.getId() + " via " + type.getKey();
    }

    private static Map<RecipeType, List<SlimefunItem>> typesOf(Map<RecipeTypeRoute, Map<RecipeType, List<SlimefunItem>>> routes, RecipeTypeRoute route) {
        return routes.getOrDefault(route, Collections.emptyMap());
    }

    /**
     * One line: what was crafted, then how many items each route holds, which add up to every routed item, the
     * types outside Slimefun's machine classes and the multiblocks this check does not craft.
     */
    @Nonnull
    static String summary(Map<RecipeTypeRoute, Map<RecipeType, List<SlimefunItem>>> routes, int crafted, int problems, List<String> uncraftedMultiBlocks) {
        List<String> counts = new ArrayList<>();
        int total = 0;
        for (RecipeTypeRoute route : RecipeTypeRoute.values()) {
            int count = countItems(typesOf(routes, route));
            total += count;
            counts.add(count + " " + route.label());
        }
        return "Recipes crafted through their real type: " + crafted + " crafted, " + problems + " problem(s); " + total + " items: " + String.join(", ", counts) + "; types outside Slimefun's machine classes: " + outsideKeys(routes) + "; multiblocks not crafted by this check: " + (uncraftedMultiBlocks.isEmpty() ? "none" : String.join(", ", uncraftedMultiBlocks));
    }

    private static int countItems(Map<RecipeType, List<SlimefunItem>> types) {
        int count = 0;
        for (List<SlimefunItem> items : types.values()) {
            count += items.size();
        }
        return count;
    }

    private static String outsideKeys(Map<RecipeTypeRoute, Map<RecipeType, List<SlimefunItem>>> routes) {
        TreeSet<String> keys = new TreeSet<>();
        for (RecipeType type : typesOf(routes, RecipeTypeRoute.OUTSIDE).keySet()) {
            keys.add(type.getKey().toString());
        }
        return keys.isEmpty() ? "none" : String.join(", ", keys);
    }
}
