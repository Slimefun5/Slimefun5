package io.github.thebusybiscuit.slimefun5.core.handlers;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;

/** The items that lie around a {@link Block}, so that what a failed attempt to break it dropped can be taken back. */
@ParametersAreNonnullByDefault
public final class LyingItems {

    private final Location center;
    private final double radius;
    private final Predicate<Item> isConcerned;
    private final Map<UUID, Lying> before = new HashMap<>();

    private LyingItems(Block block, double radius, Predicate<Item> isConcerned) {
        this.center = block.getLocation();
        this.radius = radius;
        this.isConcerned = isConcerned;
        find().forEach(item -> before.put(item.getUniqueId(), new Lying(item)));
    }

    /** Those inside the block itself, where its own drops appear and those of its neighbours do not. */
    public static LyingItems in(Block block) {
        return new LyingItems(block, 2, item -> item.getLocation().getBlock().equals(block));
    }

    static LyingItems around(Block block, double radius) {
        return new LyingItems(block, radius, item -> true);
    }

    /** Takes away what is new, and says what that was. */
    public List<ItemStack> removeNew() {
        List<Item> added = find().filter(item -> !before.containsKey(item.getUniqueId())).collect(Collectors.toList());
        added.forEach(Item::remove);
        return added.stream().map(Item::getItemStack).collect(Collectors.toList());
    }

    /**
     * As {@link #removeNew()}, and what was added to a stack goes as well.
     *
     * @implNote An item that is gone comes back only when it was replaced by one like it, as on a pedestal. It would
     *           otherwise be given out twice, since whoever removed it may have put it into an inventory.
     */
    void restore() {
        List<ItemStack> removed = removeNew();
        before.values().forEach(item -> item.restore(removed));
    }

    private Stream<Item> find() {
        return center.getWorld().getNearbyEntities(center, radius, radius, radius).stream().filter(Item.class::isInstance).map(Item.class::cast).filter(isConcerned);
    }

    private static final class Lying {

        private final Item entity;
        private final Location location;
        private final ItemStack stack;

        private Lying(Item entity) {
            this.entity = entity;
            this.location = entity.getLocation();
            this.stack = entity.getItemStack().clone();
        }

        private void restore(List<ItemStack> removed) {
            if (entity.isDead()) {
                if (removed.stream().anyMatch(stack::isSimilar)) {
                    location.getWorld().dropItem(location, stack);
                }
            } else if (!stack.equals(entity.getItemStack())) {
                entity.setItemStack(stack);
            }
        }
    }
}
