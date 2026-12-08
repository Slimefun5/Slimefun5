package io.github.thebusybiscuit.slimefun5.core.checks.scenarios;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nonnull;

import org.bukkit.ChatColor;
import org.bukkit.inventory.ItemStack;

import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.ItemTally;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.SandboxPlayer;
import io.github.thebusybiscuit.slimefun5.utils.SlimefunUtils;

/**
 * What one craft changed at its site, from what the site held once its inputs were in place to what it holds now,
 * judged alike for every way {@code recipe-craft} crafts: inputs consumed and the declared output added.
 */
final class CraftOutcome {

    private final ItemTally before;
    private final ItemTally after;

    CraftOutcome(@Nonnull ItemTally before, @Nonnull ItemTally after) {
        this.before = before;
        this.after = after;
    }

    /** Every kind the site holds more of than before, with how many more. */
    @Nonnull
    Map<ItemStack, Long> produced() {
        Map<ItemStack, Long> produced = new LinkedHashMap<>();
        for (ItemStack kind : after.kinds()) {
            long added = after.countOf(kind) - before.countOf(kind);
            if (added > 0) {
                produced.put(kind, added);
            }
        }
        return produced;
    }

    /**
     * Whether {@code output} was added in its declared amount, whatever else was added beside it.
     *
     * @implNote A {@link io.github.thebusybiscuit.slimefun5.core.attributes.DistinctiveItem} such as a backpack is
     *           given its own identity when crafted, so it never stacks with the item it is declared as and is
     *           compared without that distinction.
     */
    boolean hasMade(@Nonnull ItemStack output) {
        for (Map.Entry<ItemStack, Long> made : produced().entrySet()) {
            if (made.getValue() == output.getAmount() && SlimefunUtils.isItemSimilar(made.getKey(), output, true, false, false)) {
                return true;
            }
        }
        return false;
    }

    /** {@code left <n> <item> of its inputs} or {@code took <n> <item> it does not declare}, per kind held before. */
    @Nonnull
    List<String> inputProblems(@Nonnull ItemStack[] declaredInputs) {
        ItemTally declared = new ItemTally().addAll(declaredInputs);
        List<String> problems = new ArrayList<>();
        for (ItemStack kind : before.kinds()) {
            long taken = before.countOf(kind) - after.countOf(kind);
            long expected = declared.countOf(kind);
            if (taken < expected) {
                problems.add("left " + (expected - taken) + " " + itemName(kind) + " of its inputs");
            } else if (taken > expected) {
                problems.add("took " + (taken - expected) + " " + itemName(kind) + " it does not declare");
            }
        }
        return problems;
    }

    /** {@code crafted <n> <item> instead of <n> <item>}. */
    @Nonnull
    String wrongOutput(@Nonnull ItemStack output) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<ItemStack, Long> made : produced().entrySet()) {
            parts.add(made.getValue() + " " + itemName(made.getKey()));
        }
        return "crafted " + String.join(" and ", parts) + " instead of " + output.getAmount() + " " + itemName(output);
    }

    /** The Slimefun item's id, or the material of a vanilla item. */
    @Nonnull
    static String itemName(@Nonnull ItemStack item) {
        SlimefunItem slimefunItem = SlimefunItem.getByItem(item);
        return slimefunItem == null ? item.getType().name() : slimefunItem.getId();
    }

    /** {@code <machine> crafted nothing from its declared inputs, telling the player [<messages>]}. */
    @Nonnull
    static String craftedNothing(@Nonnull String machineId, @Nonnull SandboxPlayer player) {
        List<String> plain = new ArrayList<>();
        for (String message : player.messages()) {
            plain.add(ChatColor.stripColor(message));
        }
        return machineId + " crafted nothing from its declared inputs, telling the player " + plain;
    }
}
