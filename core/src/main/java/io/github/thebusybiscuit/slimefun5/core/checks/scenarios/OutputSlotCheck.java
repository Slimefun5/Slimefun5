package io.github.thebusybiscuit.slimefun5.core.checks.scenarios;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import io.github.thebusybiscuit.slimefun5.core.checks.Check;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckContext;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckStep;
import io.github.thebusybiscuit.slimefun5.core.checks.CheckThread;
import io.github.thebusybiscuit.slimefun5.core.checks.Crashes;
import io.github.thebusybiscuit.slimefun5.core.checks.Stage;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.InventoryClicks;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.Sandbox;
import io.github.thebusybiscuit.slimefun5.core.checks.sandbox.SandboxPlayer;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;

/**
 * Tries to put a player's item into every output slot of every machine menu, the slots cargo may take from but
 * never put into, and fails when one lands there: such a slot holds only what the machine made, and an item a
 * player puts there is either fed back as if produced or blocks the machine.
 *
 * @implNote A shift-click fills the first empty slot, so before one every other fillable slot is filled, which
 *           leaves the output slots as the only place it can go.
 */
public final class OutputSlotCheck implements Check {

    private static final String NAME = "output-slot";
    private static final int HOTBAR_BUTTON = 1;
    private static final int FIRST_STORAGE_SLOT = 9;
    private static final int REPORTS_PER_MENU = 5;
    private static final int TICKS_BETWEEN_MENUS = 1;
    private static final List<Attempt> ATTEMPTS = Arrays.asList(Attempt.values());

    /** One way a player tries to get an item into a slot. */
    private enum Attempt {
        CURSOR_LEFT("left-click with a stack on the cursor"),
        CURSOR_RIGHT("right-click with a stack on the cursor"),
        HOTBAR_KEY("hotbar number key"),
        SHIFT_FROM_INVENTORY("shift-click from the player's inventory");

        private final String description;

        Attempt(String description) {
            this.description = description;
        }
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public Stage stage() {
        return Stage.HIGH;
    }

    @Override
    public CheckThread thread() {
        return CheckThread.MAIN;
    }

    @Override
    public Iterator<CheckStep> steps(CheckContext context) {
        Sandbox sandbox = context.sandbox();
        MachinePlacement placement = MachinePlacement.in(sandbox);
        StepQueue steps = new StepQueue();
        placement.planInto(steps, context);
        AtomicReference<SandboxPlayer> player = new AtomicReference<>();
        AtomicInteger slotsTried = new AtomicInteger();
        AtomicInteger problems = new AtomicInteger();
        steps.then(() -> {
            player.set(sandbox.join("output-tester", "en_us"));
            return 0;
        });
        steps.thenPlanned(() -> {
            List<CheckStep> planned = new ArrayList<>();
            for (MachinePlacement.PlacedMenu placed : placement.menus()) {
                if (placed.outputSlots().length == 0) {
                    continue;
                }
                planned.add(() -> {
                    MenuAttempts menu = new MenuAttempts(placed, player.get(), sandbox, context);
                    slotsTried.addAndGet(placed.outputSlots().length);
                    problems.addAndGet(menu.tryEverySlot());
                    return TICKS_BETWEEN_MENUS;
                });
            }
            return planned;
        });
        steps.then(() -> {
            sandbox.quit(player.get());
            if (!context.live()) {
                Slimefun.logger().info("Output slots checked: " + slotsTried + " slots, " + problems + " problem(s)");
            }
            return 0;
        });
        return steps;
    }

    /** One menu's attempts, reporting the first few problems and then how many more there were. */
    private static final class MenuAttempts {

        private final MachinePlacement.PlacedMenu placed;
        private final SandboxPlayer tester;
        private final Sandbox sandbox;
        private final CheckContext context;
        private int problems;

        MenuAttempts(MachinePlacement.PlacedMenu placed, SandboxPlayer tester, Sandbox sandbox, CheckContext context) {
            this.placed = placed;
            this.tester = tester;
            this.sandbox = sandbox;
            this.context = context;
        }

        /** @return how many findings this menu reported */
        int tryEverySlot() {
            String id = placed.preset.getID();
            for (int slot : placed.outputSlots()) {
                for (Attempt attempt : ATTEMPTS) {
                    String step = attempt.description + " on output slot " + slot;
                    context.describe(NAME + " " + id + ": " + step);
                    String problem = tryOnce(slot, attempt);
                    if (problem != null && problems++ < REPORTS_PER_MENU) {
                        context.findings().report(NAME, id, step + " " + problem);
                    }
                }
            }
            tester.player().closeInventory();
            clearStorage();
            if (problems > REPORTS_PER_MENU) {
                context.findings().report(NAME, id, (problems - REPORTS_PER_MENU) + " more attempt(s) with problems like the ones above");
                return REPORTS_PER_MENU + 1;
            }
            return problems;
        }

        private String tryOnce(int slot, Attempt attempt) {
            Player player = tester.player();
            try {
                reset(player, attempt);
                if (!openForTester()) {
                    return "could not run: the menu did not open";
                }
                int topSize = placed.menu.toInventory().getSize();
                switch (attempt) {
                    case CURSOR_LEFT:
                        InventoryClicks.click(player, slot, ClickType.LEFT, HOTBAR_BUTTON);
                        break;
                    case CURSOR_RIGHT:
                        InventoryClicks.click(player, slot, ClickType.RIGHT, HOTBAR_BUTTON);
                        break;
                    case HOTBAR_KEY:
                        InventoryClicks.click(player, slot, ClickType.NUMBER_KEY, HOTBAR_BUTTON);
                        break;
                    case SHIFT_FROM_INVENTORY:
                        InventoryClicks.click(player, rawSlotOfFirstStorageSlot(topSize), ClickType.SHIFT_LEFT, HOTBAR_BUTTON);
                        break;
                    default:
                        throw new IllegalStateException(attempt.name());
                }
                ItemStack landed = placed.menu.getItemInSlot(slot);
                player.closeInventory();
                return isPresent(landed) ? "let the player put " + landed.getAmount() + " " + landed.getType() + " there" : null;
            } catch (RuntimeException | LinkageError crash) {
                return "threw " + Crashes.describe(crash);
            }
        }

        private boolean openForTester() {
            placed.menu.open(tester.player());
            return tester.hasWindowOpen() && tester.player().getOpenInventory().getTopInventory() == placed.menu.toInventory();
        }

        private void reset(Player player, Attempt attempt) {
            player.closeInventory();
            sandbox.world().drops().clear();
            PlayerInventory inventory = player.getInventory();
            inventory.clear();
            clearStorage();
            ItemStack offered = new ItemStack(Material.IRON_INGOT, 8);
            switch (attempt) {
                case HOTBAR_KEY:
                    inventory.setItem(HOTBAR_BUTTON, offered);
                    break;
                case SHIFT_FROM_INVENTORY:
                    inventory.setItem(FIRST_STORAGE_SLOT, offered);
                    fillAllButOutputs();
                    break;
                default:
                    player.setItemOnCursor(offered);
                    break;
            }
        }

        private void clearStorage() {
            for (int slot : placed.storageSlots()) {
                placed.menu.replaceExistingItem(slot, null);
            }
        }

        /** The player's inventory rows follow the menu's own slots in a window's raw numbering. */
        private static int rawSlotOfFirstStorageSlot(int topSize) {
            return topSize;
        }

        private void fillAllButOutputs() {
            int[] outputs = placed.outputSlots();
            for (int slot : placed.fillableSlots()) {
                if (Arrays.stream(outputs).noneMatch(output -> output == slot)) {
                    placed.menu.replaceExistingItem(slot, new ItemStack(Material.COBBLESTONE, 64));
                }
            }
        }

        private static boolean isPresent(ItemStack item) {
            return item != null && item.getType() != Material.AIR && item.getAmount() > 0;
        }
    }
}
