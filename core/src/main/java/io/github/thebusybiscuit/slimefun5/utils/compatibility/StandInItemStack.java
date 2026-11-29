package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import javax.annotation.Nonnull;

import org.bukkit.Material;
import org.bukkit.configuration.serialization.DelegateDeserialization;
import org.bukkit.inventory.ItemStack;

/**
 * What {@link MaterialCompat} builds for an {@link com.cryptomorin.xseries.XMaterial} the running version lacks:
 * it shows a substitute or {@code PAPER}, but stands for no item of this version.
 *
 * @implNote The type is the marker, so the declared material decides instead of the shown one and a real
 *           {@code PAPER} is never taken for it. {@link #clone()} is overridden because Paper's {@link ItemStack}
 *           returns its CraftItemStack delegate's clone, a plain stack (Paper API 1.21.11 and 26.3; 1.20.4 still
 *           kept the subclass). A copy made any other way, such as {@code new ItemStack(standIn)}, is no longer a
 *           stand-in.
 */
@DelegateDeserialization(ItemStack.class)
final class StandInItemStack extends ItemStack {

    StandInItemStack(@Nonnull Material shown, int amount) {
        super(shown, amount);
    }

    @Override
    public ItemStack clone() {
        StandInItemStack copy = new StandInItemStack(getType(), getAmount());

        if (hasItemMeta()) {
            copy.setItemMeta(getItemMeta());
        }

        return copy;
    }
}
