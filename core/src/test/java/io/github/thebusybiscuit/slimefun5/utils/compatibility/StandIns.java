package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import javax.annotation.Nonnull;

import org.bukkit.inventory.ItemStack;

import com.cryptomorin.xseries.XMaterial;

/**
 * What {@link MaterialCompat#stack(XMaterial, int)} returns on a version without {@code xMaterial}, which the mock
 * server, having every material, never does by itself.
 */
public final class StandIns {

    private StandIns() {}

    @Nonnull
    public static ItemStack of(@Nonnull XMaterial xMaterial, int amount) {
        return MaterialCompat.standIn(xMaterial, amount);
    }
}
