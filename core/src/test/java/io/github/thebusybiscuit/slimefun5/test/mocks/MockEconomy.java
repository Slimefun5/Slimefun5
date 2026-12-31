package io.github.thebusybiscuit.slimefun5.test.mocks;

import java.util.concurrent.Callable;

import javax.annotation.Nonnull;

import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;
import org.mockito.Mockito;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import net.milkbowl.vault.economy.EconomyResponse.ResponseType;

/**
 * An {@link Economy} with one account, which can be told to refuse a payment or to throw in every call.
 */
public class MockEconomy {

    private final Economy provider = Mockito.mock(Economy.class);
    private double balance;
    private String refusal;
    private Throwable failure;

    public MockEconomy(double balance) {
        this.balance = balance;

        Mockito.when(provider.getBalance(Mockito.any(OfflinePlayer.class))).thenAnswer(call -> answer(() -> this.balance));
        Mockito.when(provider.format(Mockito.anyDouble())).thenAnswer(call -> answer(() -> "$" + call.getArgument(0)));
        Mockito.when(provider.withdrawPlayer(Mockito.any(OfflinePlayer.class), Mockito.anyDouble())).thenAnswer(call -> answer(() -> withdraw(call.getArgument(1))));
    }

    private <T> T answer(Callable<T> answer) throws Throwable {
        if (failure != null) {
            throw failure;
        }

        return answer.call();
    }

    private EconomyResponse withdraw(double amount) {
        if (refusal != null) {
            return new EconomyResponse(0, balance, ResponseType.FAILURE, refusal);
        }

        balance -= amount;
        return new EconomyResponse(amount, balance, ResponseType.SUCCESS, null);
    }

    public void refuse(String reason) {
        refusal = reason;
    }

    public void fail(Throwable reason) {
        failure = reason;
    }

    public void recover() {
        refusal = null;
        failure = null;
    }

    public void setBalance(double balance) {
        this.balance = balance;
    }

    public double getBalance() {
        return balance;
    }

    public @Nonnull Economy getProvider() {
        return provider;
    }

    public void register(@Nonnull Plugin plugin) {
        plugin.getServer().getServicesManager().register(Economy.class, provider, plugin, ServicePriority.Normal);
    }

    public void unregister(@Nonnull Plugin plugin) {
        plugin.getServer().getServicesManager().unregister(Economy.class, provider);
    }
}
