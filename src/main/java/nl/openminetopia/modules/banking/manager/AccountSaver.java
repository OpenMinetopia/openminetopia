package nl.openminetopia.modules.banking.manager;

import lombok.RequiredArgsConstructor;
import nl.openminetopia.OpenMinetopia;
import nl.openminetopia.modules.banking.models.BankAccountModel;
import nl.openminetopia.modules.data.storm.StormDatabase;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

@RequiredArgsConstructor
public class AccountSaver {

    private static final int ATTEMPTS = 2;
    private static final Set<AccountSaver> UNSAVED = ConcurrentHashMap.newKeySet();

    private final BankAccountModel account;
    private CompletableFuture<Void> requested;
    private boolean running;
    private volatile List<Object> stored;

    public CompletableFuture<Void> save() {
        CompletableFuture<Void> future;
        synchronized (this) {
            UNSAVED.add(this);
            if (requested == null) requested = new CompletableFuture<>();
            future = requested;
            if (running) return future;
            running = true;
        }
        StormDatabase.getInstance().execute(this::write);
        return future;
    }

    public void markStored() {
        stored = state();
    }

    public boolean isChanged() {
        return !state().equals(stored);
    }

    private List<Object> state() {
        return Arrays.asList(account.getBalance(), account.getFrozen(), account.getName());
    }

    public static void retryUnsaved() {
        UNSAVED.forEach(AccountSaver::retry);
    }

    private void retry() {
        synchronized (this) {
            if (running) return;
        }
        save();
    }

    private void write() {
        while (true) {
            CompletableFuture<Void> future;
            synchronized (this) {
                future = requested;
                if (future == null) {
                    running = false;
                    return;
                }
                requested = null;
            }

            Throwable failure = writeOnce();
            synchronized (this) {
                if (failure == null && requested == null) UNSAVED.remove(this);
            }

            if (failure == null) future.complete(null);
            else future.completeExceptionally(failure);
        }
    }

    private Throwable writeOnce() {
        Throwable failure = null;
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            try {
                List<Object> written = state();
                StormDatabase.getInstance().getStorm().save(account);
                stored = written;
                return null;
            } catch (Throwable throwable) {
                failure = throwable;
            }
        }
        OpenMinetopia.getInstance().getLogger().severe("Failed to save bank account " + account.getName() + " ("
                + account.getUniqueId() + ") with balance " + account.getBalance() + ": " + failure.getMessage());
        return failure;
    }
}
