package nl.openminetopia.modules.banking;

import nl.openminetopia.api.stattop.StatTopTypes;
import nl.openminetopia.modules.banking.stattop.BalanceStatTopType;
import com.craftmend.storm.api.enums.Where;
import nl.openminetopia.modules.banking.listeners.PinTerminalInteractionListener;
import nl.openminetopia.modules.banking.manager.AccountSaver;
import nl.openminetopia.modules.banking.manager.LoadedAccounts;
import nl.openminetopia.modules.banking.manager.OfflineDeposits;
import nl.openminetopia.modules.banking.manager.PinTerminalManager;
import nl.openminetopia.utils.modules.ExtendedSpigotModule;
import com.jazzkuh.modulemanager.spigot.SpigotModuleManager;
import lombok.Getter;
import lombok.Setter;
import net.milkbowl.vault.economy.Economy;
import nl.openminetopia.OpenMinetopia;
import nl.openminetopia.api.player.PlayerManager;
import nl.openminetopia.modules.banking.commands.BankingCommand;
import nl.openminetopia.modules.banking.commands.subcommands.*;
import nl.openminetopia.modules.banking.configuration.BankingConfiguration;
import nl.openminetopia.modules.banking.enums.AccountPermission;
import nl.openminetopia.modules.banking.enums.AccountType;
import nl.openminetopia.modules.banking.listeners.BankingInteractionListener;
import nl.openminetopia.modules.banking.listeners.PlayerLoginListener;
import nl.openminetopia.modules.banking.models.BankAccountModel;
import nl.openminetopia.modules.banking.models.BankPermissionModel;
import nl.openminetopia.modules.banking.tasks.WagePaymentTask;
import nl.openminetopia.modules.banking.vault.VaultEconomyHandler;
import nl.openminetopia.modules.data.DataModule;
import nl.openminetopia.modules.data.storm.StormDatabase;
import nl.openminetopia.modules.data.utils.StormUtils;
import nl.openminetopia.modules.player.PlayerModule;
import nl.openminetopia.modules.transactions.TransactionsModule;
import org.bukkit.Bukkit;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

import java.sql.SQLException;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

@Getter
public class BankingModule extends ExtendedSpigotModule {

    public BankingModule(SpigotModuleManager<@NotNull OpenMinetopia> moduleManager, DataModule dataModule, TransactionsModule transactionsModule) {
        super(moduleManager);
    }

    private DecimalFormat decimalFormat;
    private final Collection<BankAccountModel> bankAccountModels = new CopyOnWriteArrayList<>();
    private final LoadedAccounts loadedAccounts = new LoadedAccounts();
    private final OfflineDeposits offlineDeposits = new OfflineDeposits(this);
    private BukkitTask accountUpkeepTask;
    private @Getter @Setter BankingConfiguration configuration;
    private WagePaymentTask wagePaymentTask;
    private PinTerminalManager pinTerminalManager;

    @Override
    public void onEnable() {
        configuration = new BankingConfiguration(OpenMinetopia.getInstance().getDataFolder());
        configuration.saveConfiguration();

        decimalFormat = new DecimalFormat(configuration.getEconomyFormat());
        decimalFormat.setDecimalFormatSymbols(DecimalFormatSymbols.getInstance(Locale.GERMAN));

        OpenMinetopia.getInstance().getLogger().info("Loading bank accounts..");
        this.getBankAccounts().whenComplete((accounts, accountThrowable) -> {
            if (accountThrowable != null) {
                OpenMinetopia.getInstance().getLogger().severe("Something went wrong while trying to load all bank accounts: " + accountThrowable.getMessage());
                return;
            }

            List<BankAccountModel> loaded = accounts.stream().filter(account -> getAccountById(account.getUniqueId()) == null).toList();
            bankAccountModels.addAll(loaded);
            loaded.forEach(BankAccountModel::initSavingTask);

            OpenMinetopia.getInstance().getLogger().info("Loaded a total of " + bankAccountModels.size() + " accounts.");

            this.getBankPermissions().whenComplete((permissions, throwable) -> {
                if (throwable != null) {
                    OpenMinetopia.getInstance().getLogger().severe("Something went wrong while trying to load all bank permissions: " + throwable.getMessage());
                    return;
                }

                permissions.forEach(permission -> {
                    BankAccountModel accountModel = getAccountById(permission.getAccount());
                    if (accountModel == null) {
                            /*
                            todo: remove permission from db?
                             dataModule.getAdapter().deleteBankPermission(permission.getAccount(), permission.getUuid());
                             */
                        return;
                    }
                    accountModel.getUsers().put(permission.getUuid(), permission.getPermission());
                });
                OpenMinetopia.getInstance().getLogger().info("Found and applied " + permissions.size() + " bank permissions.");
            });
        });

        OpenMinetopia.getCommandManager().getCommandCompletions().registerCompletion("accountNames", context -> bankAccountModels.stream().map(BankAccountModel::getName).collect(Collectors.toList()));

        registerComponent(new BankingCommand());
        registerComponent(new BankingCreateCommand());
        registerComponent(new BankingDeleteCommand());
        registerComponent(new BankingUsersCommand());
        registerComponent(new BankingOpenCommand());
        registerComponent(new BankingFreezeCommand());
        registerComponent(new BankingInfoCommand());
        registerComponent(new BankingBalanceCommand());
        registerComponent(new BankingListCommand());

        registerComponent(new PlayerLoginListener());
        registerComponent(new BankingInteractionListener());
        registerComponent(new PinTerminalInteractionListener());

        StatTopTypes.register(new BalanceStatTopType(this));

        wagePaymentTask = new WagePaymentTask(OpenMinetopia.getModuleManager().get(PlayerModule.class)::getConfiguration, PlayerManager.getInstance(), 5000L, 50, 30 * 1000L, () -> new ArrayList<>(PlayerManager.getInstance().getOnlinePlayers().keySet()));
        OpenMinetopia.getInstance().registerDirtyPlayerRunnable(wagePaymentTask, 20L);

        pinTerminalManager = new PinTerminalManager();

        accountUpkeepTask = Bukkit.getScheduler().runTaskTimer(OpenMinetopia.getInstance(), () -> {
            AccountSaver.retryUnsaved();
            offlineDeposits.retry();
            loadedAccounts.releaseIdle();
        }, 20L * 30, 20L * 30);

        if (Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            Bukkit.getServicesManager().register(Economy.class, new VaultEconomyHandler(), OpenMinetopia.getInstance(), ServicePriority.Normal);
            OpenMinetopia.getInstance().getLogger().info("Registered Vault economy handler.");
        }
    }

    @Override
    public void onDisable() {
        if (accountUpkeepTask != null) accountUpkeepTask.cancel();
        offlineDeposits.finishAll();
        bankAccountModels.forEach(accountModel -> {
            accountModel.stopSavingTask();
            accountModel.save();
        });
        loadedAccounts.all().stream()
                .filter(accountModel -> getAccountById(accountModel.getUniqueId()) == null)
                .forEach(BankAccountModel::save);
        OpenMinetopia.getInstance().unregisterDirtyPlayerRunnable(wagePaymentTask);
    }

    public List<BankAccountModel> getAccountsFromPlayer(UUID uuid) {
        return bankAccountModels.stream().filter(account -> account.getUsers().containsKey(uuid)).collect(Collectors.toList());
    }

    public BankAccountModel getAccountByName(String name) {
        return bankAccountModels.stream().filter(account -> account.getName().equals(name)).findAny().orElse(null);
    }

    public CompletableFuture<BankAccountModel> getAccountByNameAsync(String name) {
        CompletableFuture<BankAccountModel> completableFuture = new CompletableFuture<>();

        if (this.getAccountByName(name) != null) {
            completableFuture.complete(this.getAccountByName(name));
            return completableFuture;
        }

        StormDatabase.getExecutorService().submit(() -> {
            try {
                Collection<BankAccountModel> accountModels = StormDatabase.getInstance().getStorm().buildQuery(BankAccountModel.class)
                        .where("name", Where.EQUAL, name)
                        .execute().join();
                completableFuture.complete(accountModels.stream().findFirst().map(loadedAccounts::canonical).orElse(null));
            } catch (Exception e) {
                completableFuture.completeExceptionally(e);
            }
        });

        return completableFuture;
    }

    public BankAccountModel getAccountById(UUID uuid) {
        return bankAccountModels.stream().filter(account -> account.getUniqueId().equals(uuid)).findAny().orElse(null);
    }

    public CompletableFuture<BankAccountModel> getAccountByIdAsync(UUID uuid) {
        BankAccountModel online = getAccountById(uuid);
        if (online != null) return CompletableFuture.completedFuture(online);

        return loadedAccounts.load(uuid, () -> StormDatabase.getInstance().getStorm().buildQuery(BankAccountModel.class)
                .where("uuid", Where.EQUAL, uuid.toString())
                .execute().join().stream().findFirst().orElse(null));
    }

    public CompletableFuture<BankAccountModel> getOrCreatePrivateAccount(UUID owner, String name) {
        return getAccountByIdAsync(owner).thenCompose(stored -> {
            if (stored != null) return CompletableFuture.completedFuture(stored);
            return loadedAccounts.load(owner, () -> {
                BankAccountModel accountModel = newAccount(owner, AccountType.PRIVATE, configuration.getStartingBalance(), name, false);
                StormDatabase.getInstance().getStorm().save(accountModel);
                return accountModel;
            });
        });
    }

    public void registerPrivateAccount(UUID owner, BankAccountModel accountModel) {
        if (getAccountById(accountModel.getUniqueId()) != null) return;
        accountModel.getUsers().put(owner, AccountPermission.ADMIN);
        accountModel.initSavingTask();
        bankAccountModels.add(accountModel);
    }

    public BankAccountModel unregisterAccount(UUID uuid) {
        BankAccountModel accountModel = getAccountById(uuid);
        if (accountModel == null) return null;
        bankAccountModels.removeIf(account -> account.getUniqueId().equals(uuid));
        accountModel.stopSavingTask();
        return accountModel;
    }

    public void onMain(Runnable task) {
        if (Bukkit.isPrimaryThread()) {
            task.run();
            return;
        }
        if (OpenMinetopia.getInstance().isEnabled()) Bukkit.getScheduler().runTask(OpenMinetopia.getInstance(), task);
    }

    public CompletableFuture<Collection<BankAccountModel>> getBankAccounts() {
        CompletableFuture<Collection<BankAccountModel>> completableFuture = new CompletableFuture<>();

        StormDatabase.getExecutorService().submit(() -> {
            try {
                Collection<BankAccountModel> accountModels = StormDatabase.getInstance().getStorm().buildQuery(BankAccountModel.class)
                        .where("type", Where.NOT_EQUAL, AccountType.PRIVATE.toString())
                        .execute().join();
                completableFuture.complete(accountModels.stream().map(loadedAccounts::canonical).toList());
            } catch (Exception e) {
                completableFuture.completeExceptionally(e);
            }
        });

        return completableFuture;
    }

    public CompletableFuture<Collection<BankPermissionModel>> getBankPermissions() {
        CompletableFuture<Collection<BankPermissionModel>> completableFuture = new CompletableFuture<>();

        StormDatabase.getExecutorService().submit(() -> {
            try {
                Collection<BankPermissionModel> permissionModels = StormDatabase.getInstance().getStorm().buildQuery(BankPermissionModel.class)
                        .execute().join();
                completableFuture.complete(permissionModels);
            } catch (Exception e) {
                completableFuture.completeExceptionally(e);
            }
        });

        return completableFuture;
    }

    public CompletableFuture<BankAccountModel> createBankAccount(UUID uuid, AccountType type, double balance, String name, boolean frozen) {
        BankAccountModel accountModel = newAccount(uuid, type, balance, name, frozen);
        return StormDatabase.getInstance().saveStormModel(accountModel).thenApply(id -> loadedAccounts.canonical(accountModel));
    }

    private BankAccountModel newAccount(UUID uuid, AccountType type, double balance, String name, boolean frozen) {
        BankAccountModel accountModel = new BankAccountModel();
        accountModel.setUniqueId(uuid);
        accountModel.setType(type);
        accountModel.setBalance(balance);
        accountModel.setName(name);
        accountModel.setFrozen(frozen);
        return accountModel;
    }

    public CompletableFuture<Void> deleteBankAccount(UUID accountUuid) {
        return StormUtils.deleteModelData(BankAccountModel.class,
                query -> query.where("uuid", Where.EQUAL, accountUuid.toString())
        ).thenCompose(unused -> {
            loadedAccounts.forget(accountUuid);
            return StormUtils.deleteModelData(BankPermissionModel.class,
                    query -> query.where("account", Where.EQUAL, accountUuid.toString()));
        });
    }

    public CompletableFuture<BankPermissionModel> createBankPermission(UUID player, UUID accountId, AccountPermission permission) {
        CompletableFuture<BankPermissionModel> completableFuture = new CompletableFuture<>();

        StormDatabase.getExecutorService().submit(() -> {
            BankPermissionModel permissionModel = new BankPermissionModel();
            permissionModel.setUuid(player);
            permissionModel.setAccount(accountId);
            permissionModel.setPermission(permission);

            StormDatabase.getInstance().saveStormModel(permissionModel);
            completableFuture.complete(permissionModel);
        });

        return completableFuture;
    }

    public CompletableFuture<Void> deleteBankPermission(UUID accountUuid, UUID playerUuid) {
        return StormUtils.deleteModelData(BankPermissionModel.class, query -> {
            query.where("uuid", Where.EQUAL, playerUuid.toString());
            query.where("account", Where.EQUAL, accountUuid.toString());
        });
    }

    public CompletableFuture<BankAccountModel> getAccountModel(UUID accountId) {
        return getAccountByIdAsync(accountId);
    }

    public void createPermissions(BankPermissionModel permissionModel) throws SQLException {
        BankAccountModel accountModel = getAccountById(permissionModel.getAccount());
        accountModel.getUsers().put(permissionModel.getUuid(), permissionModel.getPermission());
        StormDatabase.getInstance().getStorm().save(permissionModel);
    }

    public String format(double amount) {
        return "€" + decimalFormat.format(amount);
    }

}
