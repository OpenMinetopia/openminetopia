package nl.openminetopia.modules.banking.models;

import com.craftmend.storm.api.StormModel;
import com.craftmend.storm.api.markers.Column;
import com.craftmend.storm.api.markers.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import nl.openminetopia.OpenMinetopia;
import nl.openminetopia.modules.banking.enums.AccountPermission;
import nl.openminetopia.modules.banking.enums.AccountType;
import nl.openminetopia.modules.banking.manager.AccountSaver;
import nl.openminetopia.modules.banking.tasks.AccountSavingTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Data
@EqualsAndHashCode(callSuper = false, onlyExplicitlyIncluded = true)
@Table(name = "banking_accounts")
public class BankAccountModel extends StormModel {

    @EqualsAndHashCode.Include
    @Column(name = "uuid", unique = true)
    private UUID uniqueId;

    @Column(name = "type", defaultValue = "PRIVATE")
    private AccountType type;

    @Column(name = "balance", defaultValue = "0")
    private Double balance;

    @Column(name = "name", defaultValue = "Rekening")
    private String name;

    @Column(name = "frozen", defaultValue = "false")
    private Boolean frozen;

    private Map<UUID, AccountPermission> users = new HashMap<>();
    private AccountSavingTask savingTask;

    @ToString.Exclude
    private final AccountSaver saver = new AccountSaver(this);

    public boolean hasPermission(UUID uuid, AccountPermission accountPermission) {
        if (!users.containsKey(uuid)) return false;
        AccountPermission currentPermission = users.get(uuid);
        return currentPermission == AccountPermission.ADMIN || currentPermission == accountPermission;
    }

    public void initSavingTask() {
        stopSavingTask();
        this.savingTask = new AccountSavingTask(this);
        this.savingTask.runTaskTimer(OpenMinetopia.getInstance(), (20 * 60 * 2), (20 * 60 * 3));
    }

    public void stopSavingTask() {
        if (savingTask == null) return;
        savingTask.cancel();
        savingTask = null;
    }

    public void save() {
        saveAsync();
    }

    public CompletableFuture<Void> saveAsync() {
        return saver.save();
    }
}
