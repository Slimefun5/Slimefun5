package io.github.thebusybiscuit.slimefun5.utils;

import io.github.thebusybiscuit.slimefun5.utils.compatibility.DataValues;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.InventoryCompat;

import io.github.thebusybiscuit.slimefun5.utils.compatibility.PdcCompat;

import io.github.thebusybiscuit.slimefun5.utils.compatibility.MaterialCompat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;

import org.apache.commons.lang.Validate;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import com.cryptomorin.xseries.XMaterial;
import io.github.thebusybiscuit.slimefun5.libraries.keys.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionData;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.PotionCompat;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.ItemMetaCompat;
import org.bukkit.metadata.FixedMetadataValue;

import io.github.bakedlibs.dough.common.CommonPatterns;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.VersionedPlayerHead;
import io.github.thebusybiscuit.slimefun5.api.MinecraftVersion;
import io.github.thebusybiscuit.slimefun5.api.events.SlimefunItemSpawnEvent;
import io.github.thebusybiscuit.slimefun5.api.exceptions.PrematureCodeException;
import io.github.thebusybiscuit.slimefun5.api.items.ItemSpawnReason;
import io.github.thebusybiscuit.slimefun5.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun5.core.attributes.DistinctiveItem;
import io.github.thebusybiscuit.slimefun5.core.attributes.Radioactive;
import io.github.thebusybiscuit.slimefun5.core.attributes.Soulbound;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun5.implementation.items.altar.AncientPedestal;
import io.github.thebusybiscuit.slimefun5.implementation.tasks.CapacitorTextureUpdateTask;
import io.github.thebusybiscuit.slimefun5.utils.itemstack.ItemStackWrapper;

/**
 * This utility class holds method that are directly linked to Slimefun.
 * It provides a very crucial method for {@link ItemStack} comparison, as well as a simple method
 * to check if an {@link ItemStack} is {@link Soulbound} or not.
 *
 * @author TheBusyBiscuit
 * @author Walshy
 * @author Sfiguz7
 */
public final class SlimefunUtils {

    private static final String NO_PICKUP_METADATA = "no_pickup";
    private static final String SOULBOUND_LORE = ChatColor.LIGHT_PURPLE.toString() + "✦ " + ChatColor.LIGHT_PURPLE + "Soulbound";

    /**
     * Color-agnostic check for the soulbound display line, so detection/removal keeps working across
     * styling changes (and for items soulbound under the older plain-gray lore).
     */
    private static boolean isSoulboundLoreLine(@Nullable String line) {
        if (line == null) {
            return false;
        }

        String stripped = ChatColor.stripColor(line);
        return stripped != null && stripped.contains("Soulbound");
    }

    private SlimefunUtils() {}

    /**
     * This method quickly returns whether an {@link Item} was marked as "no_pickup" by
     * a Slimefun device.
     *
     * @param item
     *            The {@link Item} to query
     * @return Whether the {@link Item} is excluded from being picked up
     */
    public static boolean hasNoPickupFlag(@Nonnull Item item) {
        return item.hasMetadata(NO_PICKUP_METADATA);
    }

    /**
     * This will prevent the given {@link Item} from being picked up.
     * This is useful for display items which the {@link AncientPedestal} uses.
     *
     * @param item
     *            The {@link Item} to prevent from being picked up
     * @param context
     *            The context in which this {@link Item} was flagged
     */
    public static void markAsNoPickup(@Nonnull Item item, @Nonnull String context) {
        item.setMetadata(NO_PICKUP_METADATA, new FixedMetadataValue(Slimefun.instance(), context));
        /*
         * Max the pickup delay - This makes it so no Player can pick up items ever without need for an event.
         * It is also an indication used by third-party plugins to know if it's a custom item.
         * Fixes #3203
         */
        item.setPickupDelay(Short.MAX_VALUE);
    }

    /**
     * This method checks whether the given {@link ItemStack} is considered {@link Soulbound}.
     *
     * @param item
     *            The {@link ItemStack} to check for
     * @return Whether the given item is soulbound
     */
    public static boolean isSoulbound(@Nullable ItemStack item) {
        return isSoulbound(item, null);
    }

    /**
     * This method checks whether the given {@link ItemStack} is considered {@link Soulbound}.
     * If the provided item is a {@link SlimefunItem} then this method will also check that the item
     * is enabled in the provided {@link World}.
     * If the provided item is {@link Soulbound} through the {@link SlimefunItems#SOULBOUND_RUNE}, then this
     * method will also check that the {@link SlimefunItems#SOULBOUND_RUNE} is enabled in the provided {@link World}
     *
     * @param item
     *            The {@link ItemStack} to check for
     * @param world
     *            The {@link World} to check if the {@link SlimefunItem} is enabled in if applicable.
     *            If {@code null} then this will not do a world check.
     * @return Whether the given item is soulbound
     */
    public static boolean isSoulbound(@Nullable ItemStack item, @Nullable World world) {
        if (item != null && item.getType() != Material.AIR) {
            ItemMeta meta = item.hasItemMeta() ? item.getItemMeta() : null;

            SlimefunItem rune = SlimefunItems.SOULBOUND_RUNE.getItem();
            if (rune != null && !rune.isDisabled() && (world == null || !rune.isDisabledIn(world)) && hasSoulboundFlag(meta)) {
                return true;
            }

            SlimefunItem sfItem = SlimefunItem.getByItem(item);

            if (sfItem instanceof Soulbound) {
                if (world != null) {
                    return !sfItem.isDisabledIn(world);
                } else {
                    return !sfItem.isDisabled();
                }
            } else if (meta != null && meta.hasLore()) {
                for (String line : meta.getLore()) {
                    if (isSoulboundLoreLine(line)) {
                        return true;
                    }
                }
            }

        }
        return false;
    }

    private static boolean hasSoulboundFlag(@Nullable ItemMeta meta) {
        if (meta != null) {
            NamespacedKey key = Slimefun.getRegistry().getSoulboundDataKey();

            return PdcCompat.has(meta, key, "BYTE");
        }

        return false;
    }

    /**
     * Toggles an {@link ItemStack} to be Soulbound.<br>
     * If true is passed, this will add the {@link #SOULBOUND_LORE} and
     * add a {@link NamespacedKey} to the item so it can be quickly identified
     * by {@link #isSoulbound(ItemStack)}.<br>
     * If false is passed, this property will be removed.
     *
     * @param item
     *            The {@link ItemStack} you want to add/remove Soulbound from.
     * @param makeSoulbound
     *            If the item should be soulbound.
     *
     * @see #isSoulbound(ItemStack)
     */
    public static void setSoulbound(@Nullable ItemStack item, boolean makeSoulbound) {
        if (item == null || item.getType() == Material.AIR) {
            throw new IllegalArgumentException("A soulbound item cannot be null or air!");
        }

        boolean isSoulbound = isSoulbound(item);
        ItemMeta meta = item.getItemMeta();

        NamespacedKey key = Slimefun.getRegistry().getSoulboundDataKey();

        if (makeSoulbound && !isSoulbound) {
            PdcCompat.set(meta, key, "BYTE", (byte) 1);
        }

        if (!makeSoulbound && isSoulbound) {
            PdcCompat.remove(meta, key);
        }

        List<String> lore = meta.hasLore() ? meta.getLore() : new ArrayList<>();

        if (makeSoulbound && !isSoulbound) {
            lore.add(SOULBOUND_LORE);
        }

        if (!makeSoulbound && isSoulbound) {
            lore.removeIf(SlimefunUtils::isSoulboundLoreLine);
        }

        meta.setLore(lore);
        item.setItemMeta(meta);
    }

    /**
     * This method checks whether the given {@link ItemStack} is radioactive.
     *
     * @param item
     *            The {@link ItemStack} to check
     *
     * @return Whether this {@link ItemStack} is radioactive or not
     */
    public static boolean isRadioactive(@Nullable ItemStack item) {
        return SlimefunItem.getByItem(item) instanceof Radioactive;
    }

    /**
     * This method returns an {@link ItemStack} for the given texture.
     * The result will be a Player Head with this texture.
     *
     * @param texture
     *            The texture for this head (base64 or hash)
     *
     * @return An {@link ItemStack} with this Head texture
     */
    public static @Nonnull ItemStack getCustomHead(@Nonnull String texture) {
        Validate.notNull(texture, "The provided texture is null");

        if (Slimefun.instance() == null) {
            throw new PrematureCodeException("You cannot instantiate a custom head before Slimefun was loaded.");
        }

        if (Slimefun.getMinecraftVersion() == MinecraftVersion.UNIT_TEST) {
            // com.mojang.authlib.GameProfile does not exist in a Test Environment
            return MaterialCompat.stack(XMaterial.PLAYER_HEAD);
        }

        String base64 = texture;

        if (CommonPatterns.HEXADECIMAL.matcher(texture).matches()) {
            base64 = Base64.getEncoder().encodeToString(("{\"textures\":{\"SKIN\":{\"url\":\"https://textures.minecraft.net/texture/" + texture + "\"}}}").getBytes(StandardCharsets.UTF_8));
        }

        return VersionedPlayerHead.getItemStack(base64);
    }

    public static boolean containsSimilarItem(Inventory inventory, ItemStack item, boolean checkLore) {
        if (inventory == null || item == null) {
            return false;
        }

        // Performance optimization
        SlimefunItem slimefunItem = SlimefunItem.getByItem(item);
        if (slimefunItem != null) {
            item = ItemStackWrapper.wrap(item);
        }

        for (ItemStack stack : InventoryCompat.getStorageContents(inventory)) {
            if (stack == null || stack.getType() == Material.AIR) {
                continue;
            }

            if (isItemSimilar(stack, item, checkLore, false, true)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Compares two {@link ItemStack}s and returns if they are similar or not.
     * Takes into account some shortcut checks specific to {@link SlimefunItem}s
     * for performance.
     * Will check for distintion of items by default and will also confirm the amount
     * is the same.
     * @see DistinctiveItem
     *
     * @param item
     *            The {@link ItemStack} being tested.
     * @param sfitem
     *            The {@link ItemStack} that {@param item} is being compared against.
     * @param checkLore
     *            Whether to include the current lore of either item in the comparison
     *
     * @return True if the given {@link ItemStack}s are similar under the given constraints
     */
    public static boolean isItemSimilar(@Nullable ItemStack item, @Nullable ItemStack sfitem, boolean checkLore) {
        return isItemSimilar(item, sfitem, checkLore, true, true);
    }

    /**
     * Compares two {@link ItemStack}s and returns if they are similar or not.
     * Takes into account some shortcut checks specific to {@link SlimefunItem}s
     * for performance.
     * Will check for distintion of items by default
     * @see DistinctiveItem
     *
     * @param item
     *            The {@link ItemStack} being tested.
     * @param sfitem
     *            The {@link ItemStack} that {@param item} is being compared against.
     * @param checkLore
     *            Whether to include the current lore of either item in the comparison
     * @param checkAmount
     *            Whether to include the item's amount(s) in the comparison
     *
     * @return True if the given {@link ItemStack}s are similar under the given constraints
     */
    public static boolean isItemSimilar(@Nullable ItemStack item, @Nullable ItemStack sfitem, boolean checkLore, boolean checkAmount) {
        return isItemSimilar(item, sfitem, checkLore, checkAmount, true);
    }

    /**
     * Compares two {@link ItemStack}s and returns if they are similar or not.
     * Takes into account some shortcut checks specific to {@link SlimefunItem}s
     * for performance.
     *
     * @param item
     *            The {@link ItemStack} being tested.
     * @param sfitem
     *            The {@link ItemStack} that {@param item} is being compared against.
     * @param checkLore
     *            Whether to include the current lore of either item in the comparison
     * @param checkAmount
     *            Whether to include the item's amount(s) in the comparison
     * @param checkDistinction
     *            Whether to check for special distinctive properties of the items.
     *            @see DistinctiveItem
     *
     * @return True if the given {@link ItemStack}s are similar under the given constraints
     *
     * @implNote Metadata is only compared when neither stack carries a Slimefun id. Templates are named
     *           after their id with no lore, which an anvil can type, so a meta match against an id-carrying
     *           side would let a renamed vanilla stack pass as the Slimefun item (see #14). Below 1.13 two id-less
     *           stacks must also be the same variant, see {@link DataValues#match(ItemStack, ItemStack)}.
     */
    public static boolean isItemSimilar(@Nullable ItemStack item, @Nullable ItemStack sfitem, boolean checkLore, boolean checkAmount, boolean checkDistinction) {
        if (item == null) {
            return sfitem == null;
        } else if (sfitem == null) {
            return false;
        } else if (item.getType() != sfitem.getType()) {
            return false;
        } else if (checkAmount && item.getAmount() < sfitem.getAmount()) {
            return false;
        }

        ItemMeta itemMeta = item.hasItemMeta() ? item.getItemMeta() : null;
        ItemMeta sfitemMeta = sfitem.hasItemMeta() ? sfitem.getItemMeta() : null;
        String itemId = getSlimefunId(itemMeta);
        String sfitemId = getSlimefunId(sfitemMeta);

        if (itemId != null || sfitemId != null) {
            return Objects.equals(itemId, sfitemId) && (!checkDistinction || canStackDistinctive(itemId, sfitemMeta, itemMeta));
        } else if (DataValues.carryIdentity() && !DataValues.match(item, sfitem)) {
            return false;
        } else if (itemMeta == null && sfitemMeta == null) {
            return true;
        } else if (itemMeta == null || sfitemMeta == null) {
            return false;
        }

        return equalsItemMeta(itemMeta, sfitemMeta, checkLore);
    }

    private static @Nullable String getSlimefunId(@Nullable ItemMeta meta) {
        return meta == null ? null : Slimefun.getItemDataService().getItemData(meta).orElse(null);
    }

    /**
     * @implNote Compares the actual stacks, never the shared templates: passing templates makes two items of
     *           one id (two different backpacks) look identical, so they would stack and duplicate.
     */
    private static boolean canStackDistinctive(@Nonnull String id, @Nonnull ItemMeta sfitemMeta, @Nonnull ItemMeta itemMeta) {
        SlimefunItem slimefunItem = SlimefunItem.getById(id);
        return !(slimefunItem instanceof DistinctiveItem) || ((DistinctiveItem) slimefunItem).canStack(sfitemMeta, itemMeta);
    }

    private static boolean equalsItemMeta(@Nonnull ItemMeta itemMeta, @Nonnull ItemMeta sfitemMeta, boolean checkLore) {
        if (itemMeta.hasDisplayName() != sfitemMeta.hasDisplayName()) {
            return false;
        } else if (itemMeta.hasDisplayName() && sfitemMeta.hasDisplayName() && !itemMeta.getDisplayName().equals(sfitemMeta.getDisplayName())) {
            return false;
        } else if (checkLore) {
            boolean hasItemMetaLore = itemMeta.hasLore();
            boolean hasSfItemMetaLore = sfitemMeta.hasLore();

            if (hasItemMetaLore && hasSfItemMetaLore) {
                if (!equalsLore(itemMeta.getLore(), sfitemMeta.getLore())) {
                    return false;
                }
            } else if (hasItemMetaLore != hasSfItemMetaLore) {
                return false;
            }
        }

        // Fixes #3133: name and lore are not enough
        boolean hasItemMetaCustomModelData = ItemMetaCompat.hasCustomModelData(itemMeta);
        boolean hasSfItemMetaCustomModelData = ItemMetaCompat.hasCustomModelData(sfitemMeta);
        if (hasItemMetaCustomModelData && hasSfItemMetaCustomModelData && ItemMetaCompat.getCustomModelData(itemMeta) != ItemMetaCompat.getCustomModelData(sfitemMeta)) {
            return false;
        } else if (hasItemMetaCustomModelData != hasSfItemMetaCustomModelData) {
            return false;
        }

        if (!(itemMeta instanceof PotionMeta) || !(sfitemMeta instanceof PotionMeta)) {
            return true;
        }
        PotionMeta potionMeta = (PotionMeta) itemMeta;
        PotionMeta sfPotionMeta = (PotionMeta) sfitemMeta;
        MinecraftVersion current = Slimefun.getMinecraftVersion();

        if (current.isBefore(20, 2)) {
            // getBasePotionData pre 1.20.2 (reached reflectively for the Java-8 1.8.8 compile floor)
            PotionData data = PotionCompat.getBasePotionData(potionMeta);
            PotionData sfData = PotionCompat.getBasePotionData(sfPotionMeta);
            return data == null ? sfData == null : data.equals(sfData);
        } else if (current.isBefore(20, 5)) {
            //  getBasePotionType without null check for 1.20.3 and 1.20.4
            return PotionCompat.getBasePotionType(potionMeta) == PotionCompat.getBasePotionType(sfPotionMeta);
        }
        // check if potionMetha has a basePotionType (acting a null check for getBasePotionType
        // on 1.20.5+
        if (PotionCompat.hasBasePotionType(potionMeta) != PotionCompat.hasBasePotionType(sfPotionMeta)) {
            return false;
        }
        return PotionCompat.getBasePotionType(potionMeta) == PotionCompat.getBasePotionType(sfPotionMeta);
    }

    /**
     * This checks if the two provided lores are equal.
     * This method will ignore any lines such as the soulbound one.
     *
     * @param lore1
     *            The first lore
     * @param lore2
     *            The second lore
     *
     * @return Whether the two lores are equal
     */
    public static boolean equalsLore(@Nonnull List<String> lore1, @Nonnull List<String> lore2) {
        Validate.notNull(lore1, "Cannot compare lore that is null!");
        Validate.notNull(lore2, "Cannot compare lore that is null!");

        List<String> longerList = lore1.size() > lore2.size() ? lore1 : lore2;
        List<String> shorterList = lore1.size() > lore2.size() ? lore2 : lore1;

        int a = 0;
        int b = 0;

        for (; a < longerList.size(); a++) {
            if (isLineIgnored(longerList.get(a))) {
                continue;
            }

            while (shorterList.size() > b && isLineIgnored(shorterList.get(b))) {
                b++;
            }

            if (b >= shorterList.size()) {
                return false;
            } else if (longerList.get(a).equals(shorterList.get(b))) {
                b++;
            } else {
                return false;
            }
        }

        while (shorterList.size() > b && isLineIgnored(shorterList.get(b))) {
            b++;
        }

        return b == shorterList.size();
    }

    private static boolean isLineIgnored(@Nonnull String line) {
        return isSoulboundLoreLine(line);
    }

    public static void updateCapacitorTexture(@Nonnull Location l, int charge, int capacity) {
        Validate.notNull(l, "Cannot update a texture for null");
        Validate.isTrue(capacity > 0, "Capacity must be greater than zero!");

        Slimefun.runSync(new CapacitorTextureUpdateTask(l, charge, capacity));
    }

    /**
     * This checks whether the {@link Player} is able to use the given {@link ItemStack}.
     * It will always return <code>true</code> for non-Slimefun items.
     * <p>
     * If you already have an instance of {@link SlimefunItem}, please use {@link SlimefunItem#canUse(Player, boolean)}.
     *
     * @param p
     *            The {@link Player}
     * @param item
     *            The {@link ItemStack} to check
     * @param sendMessage
     *            Whether to send a message response to the {@link Player}
     *
     * @return Whether the {@link Player} is able to use that item.
     */
    public static boolean canPlayerUseItem(@Nonnull Player p, @Nullable ItemStack item, boolean sendMessage) {
        Validate.notNull(p, "The player cannot be null");

        SlimefunItem sfItem = SlimefunItem.getByItem(item);

        if (sfItem != null) {
            return sfItem.canUse(p, sendMessage);
        } else {
            return true;
        }
    }

    /**
     * Helper method to spawn an {@link ItemStack}.
     * This method automatically calls a {@link SlimefunItemSpawnEvent} to allow
     * other plugins to catch the item being dropped.
     *
     * @param loc
     *            The {@link Location} where to drop the item
     * @param item
     *            The {@link ItemStack} to drop
     * @param reason
     *            The {@link ItemSpawnReason} why the item is being dropped
     * @param addRandomOffset
     *            Whether a random offset should be added (see {@link World#dropItemNaturally(Location, ItemStack)})
     * @param player
     *            The player that caused this {@link SlimefunItemSpawnEvent}
     *
     * @return The dropped {@link Item} (or null if the {@link SlimefunItemSpawnEvent} was cancelled)
     */
    @ParametersAreNonnullByDefault
    public static @Nullable Item spawnItem(Location loc, ItemStack item, ItemSpawnReason reason, boolean addRandomOffset, @Nullable Player player) {
        SlimefunItemSpawnEvent event = new SlimefunItemSpawnEvent(player, loc, item, reason);
        Slimefun.instance().getServer().getPluginManager().callEvent(event);

        if (!event.isCancelled()) {
            World world = event.getLocation().getWorld();

            if (addRandomOffset) {
                return world.dropItemNaturally(event.getLocation(), event.getItemStack());
            } else {
                return world.dropItem(event.getLocation(), event.getItemStack());
            }
        } else {
            return null;
        }
    }

    /**
     * Helper method to spawn an {@link ItemStack}.
     * This method automatically calls a {@link SlimefunItemSpawnEvent} to allow
     * other plugins to catch the item being dropped.
     *
     * @param loc
     *            The {@link Location} where to drop the item
     * @param item
     *            The {@link ItemStack} to drop
     * @param reason
     *            The {@link ItemSpawnReason} why the item is being dropped
     * @param addRandomOffset
     *            Whether a random offset should be added (see {@link World#dropItemNaturally(Location, ItemStack)})
     *
     * @return The dropped {@link Item} (or null if the {@link SlimefunItemSpawnEvent} was cancelled)
     */
    @ParametersAreNonnullByDefault
    public static @Nullable Item spawnItem(Location loc, ItemStack item, ItemSpawnReason reason, boolean addRandomOffset) {
        return spawnItem(loc, item, reason, addRandomOffset, null);
    }

    /**
     * Helper method to spawn an {@link ItemStack}.
     * This method automatically calls a {@link SlimefunItemSpawnEvent} to allow
     * other plugins to catch the item being dropped.
     *
     * @param loc
     *            The {@link Location} where to drop the item
     * @param item
     *            The {@link ItemStack} to drop
     * @param reason
     *            The {@link ItemSpawnReason} why the item is being dropped
     *
     * @return The dropped {@link Item} (or null if the {@link SlimefunItemSpawnEvent} was cancelled)
     */
    @ParametersAreNonnullByDefault
    public static @Nullable Item spawnItem(Location loc, ItemStack item, ItemSpawnReason reason) {
        return spawnItem(loc, item, reason, false);
    }

    /**
     * Helper method to check if an Inventory is empty (has no items in "storage").
     * If the MC version is 1.16 or above
     * this will call {@link Inventory#isEmpty()} (Which calls MC code resulting in a faster method).
     *
     * @param inventory
     *            The {@link Inventory} to check.
     *
     * @return True if the inventory is empty and false otherwise
     */
    public static boolean isInventoryEmpty(@Nonnull Inventory inventory) {
        if (Slimefun.getMinecraftVersion().isAtLeast(MinecraftVersion.MINECRAFT_1_16)) {
            return InventoryCompat.isEmpty(inventory);
        } else {
            for (ItemStack is : InventoryCompat.getStorageContents(inventory)) {
                if (is != null && !MaterialCompat.isAir(is.getType())) {
                    return false;
                }
            }
            return true;
        }
    }
}

