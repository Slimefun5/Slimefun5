package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import javax.annotation.Nonnull;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/**
 * A stack whose data value is a free field, as it is below 1.13. The mock server clamps every data value to the
 * material's durability, so a sand or log variant cannot be built from a plain {@link ItemStack} there.
 */
public final class LegacyDataValueStack extends ItemStack {

    private short dataValue;

    public LegacyDataValueStack(@Nonnull Material material, int dataValue, int amount) {
        super(material, amount);
        this.dataValue = (short) dataValue;
    }

    @Override
    public short getDurability() {
        return dataValue;
    }

    @Override
    public void setDurability(short durability) {
        dataValue = durability;
    }

    @Override
    public ItemStack clone() {
        return new LegacyDataValueStack(getType(), dataValue, getAmount());
    }
}
