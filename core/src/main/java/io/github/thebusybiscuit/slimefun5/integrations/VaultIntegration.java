package io.github.thebusybiscuit.slimefun5.integrations;

import java.math.BigDecimal;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;

/**
 * Handles the Vault economy integration used to pay for research with server currency.
 *
 * @author Mis
 */
public class VaultIntegration {

    private final Economy economy;
    private final Set<String> loggedFailures = ConcurrentHashMap.newKeySet();
    private final Set<String> loggedRefusals = ConcurrentHashMap.newKeySet();

    private VaultIntegration(@Nonnull Economy economy) {
        this.economy = economy;
    }

    /**
     * Returns the integration for the economy that is registered right now.
     *
     * @param known
     *            The integration returned before, which is kept while its economy is still the registered one
     *
     * @return The integration, or null if no economy is registered
     */
    static @Nullable VaultIntegration find(@Nullable VaultIntegration known) {
        RegisteredServiceProvider<Economy> registration = Bukkit.getServicesManager().getRegistration(Economy.class);

        if (registration == null) {
            return null;
        }

        Economy registered = registration.getProvider();
        return known != null && known.economy == registered ? known : new VaultIntegration(registered);
    }

    /**
     * Returns the price of a research in server currency.
     *
     * @param xpCost
     *            The research's XP level cost
     *
     * @return The price in server currency
     */
    public double getResearchPrice(int xpCost) {
        return xpCost * Slimefun.getRegistry().getEconomyPriceMultiplier();
    }

    /**
     * Returns whether the player has enough money to pay for a research.
     * An economy that fails to answer counts as not enough.
     *
     * @param player
     *            The {@link OfflinePlayer}
     * @param xpCost
     *            The research's XP level cost
     *
     * @return Whether the player can afford the research
     */
    public boolean hasBalance(@Nonnull OfflinePlayer player, int xpCost) {
        double price = getResearchPrice(xpCost);

        if (price == 0) {
            return true;
        }

        try {
            return economy.getBalance(player) >= price;
        } catch (Exception | LinkageError x) {
            logFailure("read a balance", x);
            return false;
        }
    }

    /**
     * Withdraws the research price from the player.
     * An economy that fails to answer counts as a refused payment.
     *
     * @param player
     *            The {@link OfflinePlayer}
     * @param xpCost
     *            The research's XP level cost
     *
     * @return Whether the transaction succeeded
     */
    public boolean withdraw(@Nonnull OfflinePlayer player, int xpCost) {
        double price = getResearchPrice(xpCost);

        if (price == 0) {
            return true;
        }

        try {
            EconomyResponse response = economy.withdrawPlayer(player, price);

            if (response.transactionSuccess()) {
                return true;
            }

            logRefusal(player, price, String.valueOf(response.errorMessage));
        } catch (Exception | LinkageError x) {
            logFailure("take money", x);
        }

        return false;
    }

    /**
     * Formats a research price for display.
     *
     * @param xpCost
     *            The research's XP level cost
     *
     * @return The price as the economy writes it, or the plain number if it fails to
     */
    public @Nonnull String formatResearchPrice(int xpCost) {
        double price = getResearchPrice(xpCost);

        try {
            String formatted = economy.format(price);

            if (formatted != null) {
                return formatted;
            }
        } catch (Exception | LinkageError x) {
            logFailure("format a price", x);
        }

        return toPlainNumber(price);
    }

    private @Nonnull String toPlainNumber(double price) {
        return BigDecimal.valueOf(price).stripTrailingZeros().toPlainString();
    }

    private void logRefusal(@Nonnull OfflinePlayer player, double price, @Nonnull String reason) {
        if (loggedRefusals.add(reason)) {
            Slimefun.logger().log(Level.WARNING, () -> "The economy refused to take " + toPlainNumber(price) + " from " + player.getName() + " for a research: " + reason + ". Further refusals for this reason are not logged.");
        }
    }

    private void logFailure(@Nonnull String action, @Nonnull Throwable failure) {
        if (loggedFailures.add(action)) {
            Slimefun.logger().log(Level.SEVERE, failure, () -> "The economy \"" + economy.getClass().getName() + "\" failed to " + action + " for a research. Further failures of this kind are not logged.");
        }
    }
}
