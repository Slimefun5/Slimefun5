package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import javax.annotation.Nonnull;

import org.bukkit.Material;
import org.bukkit.configuration.serialization.DelegateDeserialization;
import org.bukkit.inventory.ItemStack;

/**
 * What {@link MaterialCompat} builds for an {@link com.cryptomorin.xseries.XMaterial} the running version lacks:
 * it shows a substitute or {@code PAPER}, but stands for no item of this version.
 *
 * @implNote The type is the marker, so it survives {@link ItemStack#clone()} where an identity set would not, and
 *           the declared material decides instead of the shown one, so a real {@code PAPER} is never taken for it.
 */
@DelegateDeserialization(ItemStack.class)
final class StandInItemStack extends ItemStack {

    StandInItemStack(@Nonnull Material shown, int amount) {
        super(shown, amount);
    }
}
