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

        executorService.submit(() -> {
            try {
                completableFuture.complete(storm.save(stormModel));
            } catch (Exception exception) {
                OpenMinetopia.getInstance().getLogger().severe("Failed to save " + stormModel.getClass().getSimpleName()
                        + " (id " + stormModel.getId() + "): " + exception.getMessage());
                completableFuture.completeExceptionally(exception);
            }
        });

        return completableFuture;
    }
}