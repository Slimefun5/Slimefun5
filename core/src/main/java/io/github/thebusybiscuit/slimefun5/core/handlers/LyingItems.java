package io.github.thebusybiscuit.slimefun5.core.handlers;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.block.Block;
import org.bukkit.entity.Item;

/** The items that lie around a {@link Block}, so that what a failed attempt to break it dropped can be taken back. */
@ParametersAreNonnullByDefault
public final class LyingItems {

    private static final double RADIUS = 2;

    private final Block block;
    private final Set<UUID> before;

    private LyingItems(Block block) {
        this.block = block;
        this.before = find().map(Item::getUniqueId).collect(Collectors.toSet());
    }

    /** Those inside the block itself, where its own drops appear and those of its neighbours do not. */
    public static LyingItems in(Block block) {
        return new LyingItems(block);
    }

    /** Takes away what is new. */
    public void removeNew() {
        find().filter(item -> !before.contains(item.getUniqueId())).forEach(Item::remove);
    }

    private Stream<Item> find() {
        return block.getWorld().getNearbyEntities(block.getLocation(), RADIUS, RADIUS, RADIUS).stream()
            .filter(Item.class::isInstance).map(Item.class::cast)
            .filter(item -> item.getLocation().getBlock().equals(block));
    }
}
