package io.github.thebusybiscuit.slimefun5.api.researches;

import javax.annotation.Nonnull;
import javax.annotation.ParametersAreNonnullByDefault;

import org.bukkit.entity.Player;

import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.integrations.VaultIntegration;

/**
 * Takes the price of a {@link Research} from a {@link Player}: money when an economy is in use, otherwise XP levels.
 *
 * @see VaultIntegration
 */
final class ResearchPayment {

    private ResearchPayment() {}

    @ParametersAreNonnullByDefault
    static boolean canAfford(Player p, Research research) {
        VaultIntegration vault = Slimefun.getIntegrations().getVaultIntegration();
        return vault != null ? vault.hasBalance(p, research.getCost()) : p.getLevel() >= research.getCost();
    }

    static void sendCannotAfford(@Nonnull Player p) {
        boolean isPaidWithMoney = Slimefun.getIntegrations().getVaultIntegration() != null;
        Slimefun.getLocalization().sendMessage(p, isPaidWithMoney ? "messages.not-enough-money" : "messages.not-enough-xp", true);
    }

    /**
     * Takes the price, or tells the {@link Player} why it could not be taken.
     *
     * @param p
     *            The {@link Player} who pays
     * @param research
     *            The {@link Research} to pay for
     *
     * @return Whether the price was taken
     */
    @ParametersAreNonnullByDefault
    static boolean charge(Player p, Research research) {
        if (!canAfford(p, research)) {
            sendCannotAfford(p);
            return false;
        }

        VaultIntegration vault = Slimefun.getIntegrations().getVaultIntegration();

        if (vault == null) {
            p.setLevel(p.getLevel() - research.getCost());
            return true;
        }

        if (!vault.withdraw(p, research.getCost())) {
            Slimefun.getLocalization().sendMessage(p, "guide.error.internal", true);
            return false;
        }

        return true;
    }
}
