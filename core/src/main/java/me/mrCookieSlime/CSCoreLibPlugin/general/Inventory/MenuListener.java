package me.mrCookieSlime.CSCoreLibPlugin.general.Inventory;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.HandCompat;
import me.mrCookieSlime.Slimefun.api.inventory.DirtyChestMenu;

import me.mrCookieSlime.CSCoreLibPlugin.general.Inventory.ChestMenu.AdvancedMenuClickHandler;
import me.mrCookieSlime.CSCoreLibPlugin.general.Inventory.ChestMenu.MenuClickHandler;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;

/**
 * An old {@link Listener} for CS-CoreLib, the last remnant of the past. It will be removed once
 * everything is updated.
 */
public class MenuListener implements Listener {

    static final Map<UUID, ChestMenu> menus = new HashMap<>();

    private static final long CLICK_WINDOW_MS = 1000L;
    private static final int MAX_CLICKS_PER_WINDOW = 40;
    private final Map<UUID, ClickWindow> clickWindows = new HashMap<>();

    public MenuListener(Plugin plugin) {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    /**
     * Whether this player has exceeded the safe click rate for the current window (a flood in progress).
     *
     * @implNote A malicious client (or a misbehaving plugin) can spam inventory-click packets far faster
     *           than any human, and every click forces a corrective inventory packet that the per-viewer
     *           translation layer re-renders in full. Left unbounded that amplifies into a packet/CPU storm
     *           that can crash the server; no human clicks anywhere near this rate, so a ceiling per rolling
     *           window is safe.
     */
    private boolean isClickFlooding(UUID uuid) {
        long now = System.currentTimeMillis();
        ClickWindow window = clickWindows.get(uuid);

        if (window == null || now - window.start > CLICK_WINDOW_MS) {
            clickWindows.put(uuid, new ClickWindow(now));
            return false;
        }

        window.count++;
        return window.count > MAX_CLICKS_PER_WINDOW;
    }

    /** One viewer's rolling click-rate window: when it started and how many clicks have landed since. */
    private static final class ClickWindow {

        private long start;
        private int count;

        private ClickWindow(long start) {
            this.start = start;
            this.count = 1;
        }

    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        clickWindows.remove(e.getPlayer().getUniqueId());
        ChestMenu menu = menus.remove(e.getPlayer().getUniqueId());

        if (menu != null) {
            menu.getMenuCloseHandler().onClose((Player) e.getPlayer());

            // Once the close settles, unmark the block only when truly unviewed, so the async-tick dupe guard isn't dropped early.
            if (menu instanceof BlockMenu) {
                BlockMenu blockMenu = (BlockMenu) menu;
                Slimefun.runSync(() -> BlockStorage.setInventoryViewed(blockMenu.getLocation(), blockMenu.hasViewer()));
            }
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        ChestMenu menu = menus.get(e.getWhoClicked().getUniqueId());

        if (menu != null) {
            // Cancel (so nothing moves) but skip the handler/re-render path a flood would weaponise.
            if (isClickFlooding(e.getWhoClicked().getUniqueId())) {
                e.setCancelled(true);
                return;
            }

            if (isDuplicatingCollect(e, menu)) {
                e.setCancelled(true);
                return;
            }

            if (menu instanceof DirtyChestMenu && placesIntoOutputSlot(e, (DirtyChestMenu) menu)) {
                e.setCancelled(true);
                return;
            }

            if (e.getRawSlot() < e.getInventory().getSize()) {
                MenuClickHandler handler = menu.getMenuClickHandler(e.getSlot());

                if (handler == null) {
                    e.setCancelled(!menu.isEmptySlotsClickable() && (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR));
                } else if (handler instanceof AdvancedMenuClickHandler) {
                    e.setCancelled(!((AdvancedMenuClickHandler) handler).onClick(e, (Player) e.getWhoClicked(), e.getSlot(), e.getCursor(), new ClickAction(e.isRightClick(), e.isShiftClick())));
                } else {
                    e.setCancelled(!handler.onClick((Player) e.getWhoClicked(), e.getSlot(), e.getCurrentItem(), new ClickAction(e.isRightClick(), e.isShiftClick())));
                }
            } else {
                e.setCancelled(!menu.getPlayerInventoryClickHandler().onClick((Player) e.getWhoClicked(), e.getSlot(), e.getCurrentItem(), new ClickAction(e.isRightClick(), e.isShiftClick())));

                if (!e.isCancelled() && menu instanceof DirtyChestMenu && isShiftIntoOutputMenu(e, (DirtyChestMenu) menu)) {
                    e.setCancelled(true);
                    shiftIntoInputSlots(e, (DirtyChestMenu) menu);
                }
            }
        }
    }

    /**
     * A drag isn't routed through the per-slot click handlers at all, so without this a player could
     * drag-place items into (or spread across) protected menu slots - e.g. bypass the output-slot
     * guard. Cancel any drag that touches a menu slot which carries a click handler; free slots (plain
     * input areas) and the player's own inventory are left draggable.
     */
    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        ChestMenu menu = menus.get(e.getWhoClicked().getUniqueId());

        if (menu != null && (dragTouchesProtectedSlot(e.getRawSlots(), e.getInventory().getSize(), menu)
                || menu instanceof DirtyChestMenu && dragTouchesOutputSlot(e.getRawSlots(), e.getInventory().getSize(), (DirtyChestMenu) menu, e.getOldCursor()))) {
            e.setCancelled(true);
        }
    }

    /**
     * Whether a double-click {@link InventoryAction#COLLECT_TO_CURSOR} on this menu would duplicate items.
     *
     * @implNote COLLECT_TO_CURSOR gathers matching items from the whole view, bypassing the per-slot
     *           handlers, so it can vacuum protected display/output slots (which regenerate) into the cursor.
     *           It only duplicates when it would actually pull from such a slot; free input slots and the
     *           player's own inventory stay gatherable.
     */
    private static boolean isDuplicatingCollect(InventoryClickEvent e, ChestMenu menu) {
        return e.getAction() == InventoryAction.COLLECT_TO_CURSOR
                && collectWouldTouchProtectedSlot(e.getCursor(), e.getInventory(), menu);
    }

    /**
     * Whether a {@link InventoryAction#COLLECT_TO_CURSOR} would gather from a protected menu slot: a slot
     * carrying a click handler (display / output / button) that holds an item matching the cursor. Free
     * input slots (no handler) and the player's own inventory are not protected.
     */
    static boolean collectWouldTouchProtectedSlot(ItemStack cursor, Inventory top, ChestMenu menu) {
        if (cursor == null || cursor.getType() == Material.AIR) {
            return false;
        }

        for (int slot = 0; slot < top.getSize(); slot++) {
            if (menu.getMenuClickHandler(slot) != null) {
                ItemStack item = top.getItem(slot);

                if (item != null && item.getType() != Material.AIR && cursor.isSimilar(item)) {
                    return true;
                }
            }
        }

        return false;
    }

    /** Whether a drag touches a protected (handler-bearing) slot of the open menu's top inventory. */
    static boolean dragTouchesProtectedSlot(Iterable<Integer> rawSlots, int topSize, ChestMenu menu) {
        for (int rawSlot : rawSlots) {
            if (rawSlot < topSize && menu.getMenuClickHandler(rawSlot) != null) {
                return true;
            }
        }

        return false;
    }

    /**
     * Whether this click would put an item into one of the menu's output-only slots, by cursor, hotbar key or
     * off-hand key. Taking from such a slot stays allowed.
     *
     * @implNote Checked here for every menu rather than in each slot's click handler: a handler is shown only
     *           the cursor, which is empty during a hotbar swap, and many addon menus give their output slots
     *           no handler at all.
     */
    static boolean placesIntoOutputSlot(InventoryClickEvent e, DirtyChestMenu menu) {
        if (e.getRawSlot() < 0 || e.getRawSlot() >= e.getInventory().getSize()) {
            return false;
        }

        ItemStack placed = itemPlacedBy(e);
        return placed != null && contains(menu.getOutputOnlySlots(placed), e.getSlot());
    }

    /** What the click would put into the clicked slot, or null when it would only take from it. */
    private static ItemStack itemPlacedBy(InventoryClickEvent e) {
        switch (e.getAction()) {
            case PLACE_ALL:
            case PLACE_SOME:
            case PLACE_ONE:
            case SWAP_WITH_CURSOR:
                return presentOrNull(e.getCursor());
            case HOTBAR_SWAP:
            case HOTBAR_MOVE_AND_READD:
                return presentOrNull(swappedIn(e));
            default:
                return null;
        }
    }

    /** @implNote A hotbar button of -1 is the off-hand key (1.16+). */
    private static ItemStack swappedIn(InventoryClickEvent e) {
        int button = e.getHotbarButton();
        return button >= 0 ? e.getWhoClicked().getInventory().getItem(button) : HandCompat.getOffHand(e.getWhoClicked().getInventory());
    }

    /** Whether this is a shift-click from the player's inventory into a menu that has output-only slots. */
    static boolean isShiftIntoOutputMenu(InventoryClickEvent e, DirtyChestMenu menu) {
        ItemStack moving = presentOrNull(e.getCurrentItem());
        return e.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY && moving != null && menu.getOutputOnlySlots(moving).length > 0;
    }

    /**
     * Moves the shift-clicked stack into the slots cargo would fill, as a cargo node would, and leaves the rest
     * where it was. Vanilla would fill the first empty slot, which can be an output slot.
     */
    private static void shiftIntoInputSlots(InventoryClickEvent e, DirtyChestMenu menu) {
        ItemStack moving = e.getCurrentItem().clone();
        int[] inputs = menu.getInputSlots(moving);
        e.setCurrentItem(inputs.length == 0 ? moving : menu.pushItem(moving, inputs));
    }

    static boolean dragTouchesOutputSlot(Iterable<Integer> rawSlots, int topSize, DirtyChestMenu menu, ItemStack dragged) {
        ItemStack item = presentOrNull(dragged);
        if (item == null) {
            return false;
        }

        int[] outputs = menu.getOutputOnlySlots(item);
        for (int rawSlot : rawSlots) {
            if (rawSlot < topSize && contains(outputs, rawSlot)) {
                return true;
            }
        }

        return false;
    }

    private static boolean contains(int[] slots, int slot) {
        for (int candidate : slots) {
            if (candidate == slot) {
                return true;
            }
        }

        return false;
    }

    private static ItemStack presentOrNull(ItemStack item) {
        return item == null || item.getType() == Material.AIR || item.getAmount() <= 0 ? null : item;
    }

}
