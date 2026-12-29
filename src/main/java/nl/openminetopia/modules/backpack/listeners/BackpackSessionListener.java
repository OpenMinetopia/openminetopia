package nl.openminetopia.modules.backpack.listeners;

import nl.openminetopia.OpenMinetopia;
import nl.openminetopia.modules.backpack.item.BackpackItem;
import nl.openminetopia.modules.backpack.BackpackModule;
import nl.openminetopia.modules.backpack.session.BackpackSessionManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.UUID;

public class BackpackSessionListener implements Listener {

    private BackpackSessionManager manager() {
        BackpackModule module = OpenMinetopia.getModuleManager().get(BackpackModule.class);
        return module == null ? null : module.getSessionManager();
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        BackpackSessionManager mgr = manager();
        if (mgr == null) return;

        // Don't let anyone move a bag that's currently open.
        if (matchesAnyOpen(event.getCurrentItem(), mgr) || matchesAnyOpen(event.getCursor(), mgr)) {
            event.setCancelled(true);
            return;
        }

        if (!(event.getWhoClicked() instanceof Player player)) return;

        if (event.getClick() == ClickType.SWAP_OFFHAND && matchesAnyOpen(player.getInventory().getItemInOffHand(), mgr)) {
            event.setCancelled(true);
            return;
        }

        // Block 1-9 hotbar swaps that would yoink an open bag out of its slot.
        if (event.getAction() == InventoryAction.HOTBAR_SWAP || event.getClick().isKeyboardClick()) {
            int hotbar = event.getHotbarButton();
            if (hotbar >= 0) {
                ItemStack swapping = player.getInventory().getItem(hotbar);
                if (matchesAnyOpen(swapping, mgr)) {
                    event.setCancelled(true);
                }
            }
        }
    }

    // Right-click a backpack inside another player's inventory (e.g. during /bodysearch) to open it.
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSearchClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player viewer)) return;

        Inventory clicked = event.getClickedInventory();
        if (!(clicked instanceof PlayerInventory pi)) return;

        if (!(pi.getHolder() instanceof Player owner) || owner.getUniqueId().equals(viewer.getUniqueId())) return;

        ClickType click = event.getClick();
        if (click != ClickType.RIGHT && click != ClickType.SHIFT_RIGHT) return;

        ItemStack item = event.getCurrentItem();
        if (!BackpackItem.isBackpack(item)) return;

        event.setCancelled(true);

        BackpackSessionManager mgr = manager();
        if (mgr == null) return;

        int slot = event.getSlot();
        ItemStack expected = item.clone();
        Bukkit.getScheduler().runTask(OpenMinetopia.getInstance(), () -> {
            viewer.closeInventory();
            if (!viewer.isOnline() || !owner.isOnline()) return;
            if (!expected.equals(owner.getInventory().getItem(slot))) return;
            mgr.open(viewer, owner, slot);
        });
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        BackpackSessionManager mgr = manager();
        if (mgr == null) return;

        if (matchesAnyOpen(event.getOldCursor(), mgr)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        BackpackSessionManager mgr = manager();
        if (mgr == null) return;

        ItemStack stack = event.getItemDrop().getItemStack();
        UUID id = BackpackItem.getId(stack);
        if (id == null) return;

        if (mgr.isOpen(id)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent event) {
        BackpackSessionManager mgr = manager();
        if (mgr == null) return;

        UUID id = BackpackItem.getId(event.getItem().getItemStack());
        if (id == null) return;

        if (mgr.isOpen(id)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        BackpackSessionManager mgr = manager();
        if (mgr != null) mgr.endAll(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent event) {
        BackpackSessionManager mgr = manager();
        if (mgr != null) mgr.endAll(event.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onForcedClose(InventoryCloseEvent event) {
        if (event.getReason() != InventoryCloseEvent.Reason.PLUGIN) return;
        BackpackSessionManager mgr = manager();
        if (mgr != null && event.getPlayer() instanceof Player player) mgr.endAll(player);
    }

    private boolean matchesAnyOpen(ItemStack stack, BackpackSessionManager mgr) {
        if (stack == null) return false;
        UUID id = BackpackItem.getId(stack);
        return id != null && mgr.isOpen(id);
    }
}