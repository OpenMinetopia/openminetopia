package nl.openminetopia.modules.banking.manager;

import nl.openminetopia.modules.banking.models.BankAccountModel;
import nl.openminetopia.modules.data.storm.StormDatabase;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;

public class LoadedAccounts {

    private static final long KEEP_MS = 60 * 1000L;

    private final Map<UUID, Entry> entries = new HashMap<>();
    private final Map<UUID, CompletableFuture<BankAccountModel>> loading = new HashMap<>();

    public synchronized BankAccountModel find(UUID uuid) {
        Entry entry = entries.get(uuid);
        BankAccountModel account = entry == null ? null : entry.reference.get();
        if (account != null) entry.keep(account);
        return account;
    }

    public synchronized BankAccountModel canonical(BankAccountModel account) {
        BankAccountModel present = find(account.getUniqueId());
        if (present != null) return present;
        account.getSaver().markStored();
        entries.put(account.getUniqueId(), new Entry(account));
        return account;
    }

    public CompletableFuture<BankAccountModel> load(UUID uuid, Callable<BankAccountModel> query) {
        CompletableFuture<BankAccountModel> future;
        synchronized (this) {
            BankAccountModel present = find(uuid);
            if (present != null) return CompletableFuture.completedFuture(present);
            CompletableFuture<BankAccountModel> running = loading.get(uuid);
            if (running != null) return running;
            future = new CompletableFuture<>();
            loading.put(uuid, future);
        }

        StormDatabase.getInstance().execute(() -> {
            BankAccountModel account = null;
            Throwable failure = null;
            try {
                BankAccountModel stored = query.call();
                if (stored != null) account = canonical(stored);
            } catch (Throwable throwable) {
                failure = throwable;
            }
            synchronized (this) {
                loading.remove(uuid);
            }
            if (failure == null) future.complete(account);
            else future.completeExceptionally(failure);
        });
        return future;
    }

    public synchronized void forget(UUID uuid) {
        entries.remove(uuid);
    }

    public synchronized List<BankAccountModel> all() {
        return entries.values().stream().map(entry -> entry.reference.get()).filter(Objects::nonNull).toList();
    }

    public synchronized void releaseIdle() {
        long now = System.currentTimeMillis();
        entries.values().removeIf(entry -> {
            if (entry.kept != null && now - entry.usedAt > KEEP_MS) {
                if (entry.kept.getSaver().isChanged()) entry.kept.save();
                else entry.kept = null;
            }
            return entry.reference.get() == null;
        });
    }

    private static final class Entry {
        private final WeakReference<BankAccountModel> reference;
        private BankAccountModel kept;
        private long usedAt;

        private Entry(BankAccountModel account) {
            this.reference = new WeakReference<>(account);
            keep(account);
        }

        private void keep(BankAccountModel account) {
            this.kept = account;
            this.usedAt = System.currentTimeMillis();
        }
    }
}
