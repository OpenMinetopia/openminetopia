package nl.openminetopia.modules.data.adapters;

import com.craftmend.storm.Storm;
import com.craftmend.storm.api.StormModel;
import com.craftmend.storm.connection.hikaricp.HikariDriver;
import com.craftmend.storm.parser.ModelParser;
import com.craftmend.storm.parser.objects.ParsedField;
import com.craftmend.storm.parser.types.TypeRegistry;
import com.zaxxer.hikari.HikariConfig;
import nl.openminetopia.OpenMinetopia;
import nl.openminetopia.api.player.fitness.FitnessStatisticType;
import nl.openminetopia.configuration.DefaultConfiguration;
import nl.openminetopia.modules.banking.enums.AccountPermission;
import nl.openminetopia.modules.banking.enums.AccountType;
import nl.openminetopia.modules.banking.models.BankAccountModel;
import nl.openminetopia.modules.banking.models.BankPermissionModel;
import nl.openminetopia.modules.color.enums.OwnableColorType;
import nl.openminetopia.modules.color.models.ColorModel;
import nl.openminetopia.modules.currencies.models.CurrencyModel;
import nl.openminetopia.modules.data.storm.StormDatabase;
import nl.openminetopia.modules.data.storm.adapters.*;
import nl.openminetopia.modules.fitness.models.FitnessBoosterModel;
import nl.openminetopia.modules.fitness.models.FitnessStatisticModel;
import nl.openminetopia.modules.places.models.CityModel;
import nl.openminetopia.modules.places.models.WorldModel;
import nl.openminetopia.modules.player.models.PlayerModel;
import nl.openminetopia.modules.police.models.CriminalRecordModel;
import nl.openminetopia.modules.police.models.VogModel;
import nl.openminetopia.modules.prefix.models.PrefixModel;
import nl.openminetopia.modules.transactions.adapter.TransactionTypeAdapter;
import nl.openminetopia.modules.transactions.enums.TransactionType;
import nl.openminetopia.modules.transactions.objects.TransactionModel;

import java.util.ArrayList;
import java.util.List;

public class MySQLAdapter implements DatabaseAdapter {

    private final List<StormModel> models = new ArrayList<>();

    @Override
    public void connect() {
        DefaultConfiguration configuration = OpenMinetopia.getDefaultConfiguration();
        String host = configuration.getDatabaseHost();
        int port = configuration.getDatabasePort();
        String name = configuration.getDatabaseName();
        String username = configuration.getDatabaseUsername();
        String password = configuration.getDatabasePassword();

        try {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl("jdbc:mysql://" + host + ":" + port + "/" + name);
            config.setUsername(username);
            config.setPassword(password);
            config.setMaximumPoolSize(16);
            config.addDataSourceProperty("cachePrepStmts", "true");
            config.addDataSourceProperty("prepStmtCacheSize", "250");
            config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");

            StormDatabase.getInstance().setStorm(new Storm(new HikariDriver(config)));
            registerStormModels();
            widenLongColumns();
        } catch (Exception e) {
            OpenMinetopia.getInstance().getLogger().severe("Failed to connect to MySQL database: " + e.getMessage());
            OpenMinetopia.getInstance().getLogger().severe("Disabling the plugin...");
            OpenMinetopia.getInstance().getServer().getPluginManager().disablePlugin(OpenMinetopia.getInstance());
        }
    }

    @Override
    public void disconnect() {
        StormDatabase.getInstance().getStorm().getDriver().close();
    }

    public void registerStormModels() {
        TypeRegistry.registerAdapter(AccountType.class, new AccountTypeAdapter());
        TypeRegistry.registerAdapter(AccountPermission.class, new AccountPermissionAdapter());
        TypeRegistry.registerAdapter(OwnableColorType.class, new OwnableColorTypeAdapter());
        TypeRegistry.registerAdapter(FitnessStatisticType.class, new FitnessStatisticTypeAdapter());
        TypeRegistry.registerAdapter(Boolean.class, new FixedBooleanAdapter());
        TypeRegistry.registerAdapter(TransactionType.class, new TransactionTypeAdapter());
        TypeRegistry.registerAdapter(Long.class, new LongTypeAdapter());

        registerStormModel(new BankAccountModel());
        registerStormModel(new BankPermissionModel());
        registerStormModel(new PlayerModel());
        registerStormModel(new FitnessBoosterModel());
        registerStormModel(new FitnessStatisticModel());
        registerStormModel(new PrefixModel());
        registerStormModel(new ColorModel());
        registerStormModel(new WorldModel());
        registerStormModel(new CityModel());
        registerStormModel(new CriminalRecordModel());
        registerStormModel(new VogModel());
        registerStormModel(new TransactionModel());
        registerStormModel(new CurrencyModel());
    }

    private void registerStormModel(StormModel model) {
        models.add(model);
        StormDatabase.getInstance().registerModel(model);
    }

    private void widenLongColumns() {
        Storm storm = StormDatabase.getInstance().getStorm();
        for (StormModel model : models) {
            ModelParser<? extends StormModel> parser = model.parsed(storm);
            for (ParsedField<?> field : parser.getParsedFields()) {
                if (field.getType() != Long.class) continue;
                String table = parser.getTableName();
                String column = field.getColumnName();
                try {
                    String[] found = new String[3];
                    storm.getDriver().executeQuery("SELECT DATA_TYPE, COLUMN_DEFAULT, IS_NULLABLE FROM information_schema.COLUMNS "
                            + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?", resultSet -> {
                        if (resultSet.next()) {
                            found[0] = resultSet.getString("DATA_TYPE");
                            found[1] = resultSet.getString("COLUMN_DEFAULT");
                            found[2] = resultSet.getString("IS_NULLABLE");
                        }
                    }, table, column);
                    if (found[0] == null || found[0].equalsIgnoreCase("bigint")) continue;
                    if (!found[0].equalsIgnoreCase("int") && !found[0].equalsIgnoreCase("integer")
                            && !found[0].equalsIgnoreCase("mediumint") && !found[0].equalsIgnoreCase("smallint")
                            && !found[0].equalsIgnoreCase("tinyint")) continue;

                    StringBuilder definition = new StringBuilder("BIGINT");
                    if ("NO".equalsIgnoreCase(found[2])) definition.append(" NOT NULL");
                    if (found[1] != null && found[1].matches("-?\\d+")) definition.append(" DEFAULT ").append(found[1]);
                    storm.getDriver().execute("ALTER TABLE `" + table + "` MODIFY `" + column + "` " + definition + ";");
                    OpenMinetopia.getInstance().getLogger().info("Widened " + table + "." + column + " from " + found[0] + " to BIGINT.");
                } catch (Exception exception) {
                    OpenMinetopia.getInstance().getLogger().severe("Could not widen " + table + "." + column + " to BIGINT: " + exception.getMessage());
                }
            }
        }
    }
}