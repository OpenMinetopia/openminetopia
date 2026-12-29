package nl.openminetopia.modules.banking.manager;

import lombok.RequiredArgsConstructor;
import nl.openminetopia.OpenMinetopia;
import nl.openminetopia.modules.banking.BankingModule;
import nl.openminetopia.modules.banking.models.BankAccountModel;
import nl.openminetopia.modules.transactions.TransactionsModule;
import nl.openminetopia.modules.transactions.enums.TransactionType;
import nl.openminetopia.modules.transactions.events.TransactionUpdateEvent;
import nl.openminetopia.utils.events.EventUtils;
import org.bukkit.Bukkit;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@RequiredArgsConstructor
public class OfflineDeposits {

    private static final UUID SERVER = new UUID(0, 0);
    private static final long SHUTDOWN_WAIT_MS = 15 * 1000L;

    private final BankingModule bankingModule;
    private final Set<Deposit> open = ConcurrentHashMap.newKeySet();

    public void add(UUID player, double amount) {
        Deposit deposit = new Deposit(player, amount);
        open.add(deposit);
        start(deposit);
    }

    public void retry() {
        open.forEach(this::start);
    }

    public void finishAll() {
        long deadline = System.currentTimeMillis() + SHUTDOWN_WAIT_MS;
        for (Deposit deposit : open) {
            BankAccountModel account = null;
            try {
                long left = Math.max(1, deadline - System.currentTimeMillis());
                account = bankingModule.getAccountByIdAsync(deposit.player).get(left, TimeUnit.MILLISECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } catch (Exception exception) {
                OpenMinetopia.getInstance().getLogger().warning("Could not load the account of " + deposit.player + ": " + exception.getMessage());
            }
            if (!open.remove(deposit)) continue;
            if (account == null) lost(deposit);
            else pay(deposit, account);
        }
    }

    private void start(Deposit deposit) {
        bankingModule.getAccountByIdAsync(deposit.player).whenComplete((account, throwable) ->
                bankingModule.onMain(() -> finish(deposit, account, throwable)));
    }

    private void finish(Deposit deposit, BankAccountModel account, Throwable throwable) {
        if (account == null && (throwable != null || Bukkit.getPlayer(deposit.player) != null)) return;
        if (!open.remove(deposit)) return;
        if (account == null) lost(deposit);
        else pay(deposit, account);
    }

    private void pay(Deposit deposit, BankAccountModel account) {
        long now = System.currentTimeMillis();
        synchronized (account) {
            account.setBalance((account.getBalance() == null ? 0 : account.getBalance()) + deposit.amount);
        }
        account.save();
        OpenMinetopia.getModuleManager().get(TransactionsModule.class).createTransactionLog(now, SERVER, "Server",
                TransactionType.DEPOSIT, deposit.amount, account.getUniqueId(), "Vault Interaction");
        if (!OpenMinetopia.getInstance().isEnabled()) return;
        EventUtils.callCancellable(new TransactionUpdateEvent(SERVER, "Server", TransactionType.DEPOSIT, deposit.amount,
                account, "Vault Interaction", now));
    }

    private void lost(Deposit deposit) {
        OpenMinetopia.getInstance().getLogger().severe("Could not deposit " + deposit.amount + " to " + deposit.player + ": no bank account.");
    }

    @RequiredArgsConstructor
    private static final class Deposit {
        private final UUID player;
        private final double amount;
    }
}
