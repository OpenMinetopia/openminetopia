package nl.openminetopia.modules.data.storm;

import com.craftmend.storm.Storm;
import com.craftmend.storm.api.StormModel;
import lombok.Getter;
import lombok.Setter;
import lombok.SneakyThrows;
import nl.openminetopia.OpenMinetopia;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

@Setter
public class StormDatabase {
    private static StormDatabase instance;
    private @Getter Storm storm;
    private final static @Getter ExecutorService executorService = Executors.newFixedThreadPool(10);

    private StormDatabase() {
        // Private constructor to prevent instantiation
    }

    public static StormDatabase getInstance() {
        if (instance == null) {
            instance = new StormDatabase();
        }
        return instance;
    }

    @SneakyThrows
    public void registerModel(StormModel model) {
        storm.registerModel(model);
        storm.runMigrations();
    }

    public CompletableFuture<Integer> saveStormModel(StormModel stormModel) {
        CompletableFuture<Integer> completableFuture = new CompletableFuture<>();

        Runnable task = () -> {
            try {
                completableFuture.complete(storm.save(stormModel));
            } catch (Exception exception) {
                OpenMinetopia.getInstance().getLogger().severe("Failed to save " + stormModel.getClass().getSimpleName()
                        + " (id " + stormModel.getId() + "): " + exception.getMessage());
                completableFuture.completeExceptionally(exception);
            }
        };

        execute(task);

        return completableFuture;
    }

    public void execute(Runnable task) {
        try {
            executorService.submit(task);
        } catch (RejectedExecutionException exception) {
            task.run();
        }
    }

    public void drain(long timeout, TimeUnit unit) {
        executorService.shutdown();
        try {
            if (!executorService.awaitTermination(timeout, unit)) {
                int dropped = executorService.shutdownNow().size();
                OpenMinetopia.getInstance().getLogger().severe("Database queue did not finish within " + timeout + " "
                        + unit.name().toLowerCase() + "; " + dropped + " queued tasks were dropped.");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}