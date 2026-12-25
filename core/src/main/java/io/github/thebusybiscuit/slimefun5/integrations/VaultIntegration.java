package io.github.thebusybiscuit.slimefun5.integrations;

import javax.annotation.Nonnull;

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

    public VaultIntegration() {
        RegisteredServiceProvider<Economy> registration = Bukkit.getServer().getServicesManager().getRegistration(Economy.class);
        economy = registration != null ? registration.getProvider() : null;
    }

    /**
     * Returns whether a Vault economy provider is registered.
     *
     * @return Whether the economy integration can be used
     */
    public boolean isAvailable() {
        return economy != null;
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
     * Returns the player's current balance.
     *
     * @param player
     *            The {@link OfflinePlayer}
     *
     * @return The player's balance
     */
    public double getBalance(@Nonnull OfflinePlayer player) {
        return economy.getBalance(player);
    }

    /**
     * Returns whether the player has enough money to pay for a research.
     *
     * @param player
     *            The {@link OfflinePlayer}
     * @param xpCost
     *            The research's XP level cost
     *
     * @return Whether the player can afford the research
     */
    public boolean hasBalance(@Nonnull OfflinePlayer player, int xpCost) {
        if (economy == null) {
            return false;
        }

        return getBalance(player) >= getResearchPrice(xpCost);
    }

    /**
     * Withdraws the research price from the player.
     *
     * @param player
     *            The {@link OfflinePlayer}
     * @param xpCost
     *            The research's XP level cost
     *
     * @return Whether the transaction succeeded
     */
    public boolean withdraw(@Nonnull OfflinePlayer player, int xpCost) {
        if (economy == null) {
            return false;
        }

        EconomyResponse response = economy.withdrawPlayer(player, getResearchPrice(xpCost));
        return response != null && response.transactionSuccess();
    }

    /**
     * Formats a research price for display.
     *
     * @param xpCost
     *            The research's XP level cost
     *
     * @return The formatted price
     */
    @Nonnull
    public String formatResearchPrice(int xpCost) {
        return economy != null ? economy.format(getResearchPrice(xpCost)) : String.valueOf(getResearchPrice(xpCost));
    }
}
