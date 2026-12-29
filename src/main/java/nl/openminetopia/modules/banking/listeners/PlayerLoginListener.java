package nl.openminetopia.modules.banking.listeners;

import nl.openminetopia.OpenMinetopia;
import nl.openminetopia.configuration.MessageConfiguration;
import nl.openminetopia.modules.banking.BankingModule;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.UUID;

public class PlayerLoginListener implements Listener {

    @EventHandler(priority = EventPriority.MONITOR)
    public void loadAccount(final AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        OpenMinetopia.getModuleManager().get(BankingModule.class).getAccountByIdAsync(event.getUniqueId());
    }

    @EventHandler
    public void playerPreLogin(final PlayerJoinEvent event) {
        BankingModule bankingModule = OpenMinetopia.getModuleManager().get(BankingModule.class);
        UUID uuid = event.getPlayer().getUniqueId();
        String name = event.getPlayer().getName();

        bankingModule.getOrCreatePrivateAccount(uuid, name).whenComplete((accountModel, throwable) -> bankingModule.onMain(() -> {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || bankingModule.getAccountById(uuid) != null) return;

            if (throwable != null || accountModel == null) {
                OpenMinetopia.getInstance().getLogger().severe("Couldn't load or create the bank account of " + name + ": "
                        + (throwable == null ? "not found" : throwable.getMessage()));
                player.kick(MessageConfiguration.component("player_bank_data_not_loaded"));
                return;
            }

            bankingModule.registerPrivateAccount(uuid, accountModel);
            OpenMinetopia.getInstance().getLogger().info("Bank account for " + name + " was loaded.");
        }));
    }
}
