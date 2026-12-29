package nl.openminetopia.modules.backpack.menus;

import nl.openminetopia.OpenMinetopia;
import nl.openminetopia.configuration.MessageConfiguration;
import nl.openminetopia.modules.backpack.item.BackpackItem;
import nl.openminetopia.modules.backpack.session.BackpackSession;
import nl.openminetopia.modules.backpack.session.BackpackSessionManager;
import nl.openminetopia.utils.menu.Menu;
import org.bukkit.Bukkit;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;

public class BackpackMenu extends Menu {

    private final BackpackSessionManager manager;
    private final BackpackSession session;

    public BackpackMenu(BackpackSessionManager manager, BackpackSession session, ItemStack[] contents) {
        super(resolveTitle(session), session.getRows());
        this.manager = manager;
        this.session = session;

        gui.enableAllInteractions();

        int size = gui.getInventory().getSize();
        for (int i = 0; i < contents.length && i < size; i++) {
            if (contents[i] != null) gui.getInventory().setItem(i, contents[i]);
        }

        gui.setDefaultClickAction(event -> {
            if (!manager.isUsable(session)) {
                event.setCancelled(true);
                closeLater();
                return;
            }

            ItemStack moving = event.getCurrentItem();
            ItemStack cursor = event.getCursor();

            if (BackpackItem.isBackpack(moving) || BackpackItem.isBackpack(cursor)) {
                event.setCancelled(true);
                return;
            }

            manager.scheduleSave(session);
        });

        gui.setDragAction(event -> {
            if (!manager.isUsable(session)) {
                event.setCancelled(true);
                closeLater();
                return;
            }

            ItemStack dragged = event.getOldCursor();
            if (BackpackItem.isBackpack(dragged)) {
                event.setCancelled(true);
                return;
            }
            manager.scheduleSave(session);
        });

        gui.setCloseGuiAction(event -> manager.close(session));
    }

    @Override
    public void open(Player player) {
        Bukkit.getScheduler().runTask(OpenMinetopia.getInstance(), () -> {
            if (!manager.isActive(session)) return;
            if (player.openInventory(gui.getInventory()) == null) manager.close(session);
        });
    }

    private void closeLater() {
        Bukkit.getScheduler().runTask(OpenMinetopia.getInstance(), () -> {
            manager.close(session);
            for (HumanEntity viewer : List.copyOf(gui.getInventory().getViewers())) viewer.closeInventory();
        });
    }

    private static String resolveTitle(BackpackSession session) {
        String custom = session.getTitle();
        if (custom != null && !custom.isEmpty()) return custom;
        return MessageConfiguration.message("backpack_menu_title");
    }
}