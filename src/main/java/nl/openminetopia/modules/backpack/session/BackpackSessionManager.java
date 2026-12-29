package nl.openminetopia.modules.backpack.session;

import nl.openminetopia.OpenMinetopia;
import nl.openminetopia.configuration.MessageConfiguration;
import nl.openminetopia.modules.backpack.item.BackpackItem;
import nl.openminetopia.modules.backpack.menus.BackpackMenu;
import nl.openminetopia.utils.ChatUtils;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class BackpackSessionManager {

    private static final int MISSING = -1;
    private static final int CURSOR = -2;
    private static final int OFFHAND = 40;

    private final Map<UUID, BackpackSession> sessionsByBackpack = new HashMap<>();
    private final Map<UUID, BackpackSession> sessionsByViewer = new HashMap<>();

    public void open(Player player, Player owner, int slot) {
        ItemStack stack = owner.getInventory().getItem(slot);
        if (!BackpackItem.isBackpack(stack)) return;

        if (sessionsByViewer.containsKey(player.getUniqueId())) return;

        if (stack.getAmount() != 1) {
            ChatUtils.sendMessage(player, MessageConfiguration.message("backpack_must_be_single"));
            return;
        }

        int rows = BackpackItem.getRows(stack);
        if (rows < 1 || rows > 6) {
            ChatUtils.sendMessage(player, MessageConfiguration.message("backpack_invalid_row_count"));
            return;
        }

        UUID id = BackpackItem.getId(stack);
        if (id == null) {
            id = BackpackItem.assignFreshId(stack);
            owner.getInventory().setItem(slot, stack);
        } else if (sessionsByBackpack.containsKey(id)) {
            ChatUtils.sendMessage(player, MessageConfiguration.message("backpack_already_open"));
            return;
        } else {
            int removed = removeInventoryDuplicates(owner, slot, id);
            if (removed > 0) {
                ChatUtils.sendMessage(player, MessageConfiguration.message("backpack_duplicates_removed")
                        .replace("<count>", String.valueOf(removed)));
            }
        }

        ItemStack[] contents;
        try {
            contents = BackpackItem.getContents(stack, rows);
        } catch (IllegalStateException ex) {
            ChatUtils.sendMessage(player, MessageConfiguration.message("backpack_load_failed"));
            OpenMinetopia.getInstance().getLogger().warning("Failed to deserialize backpack " + id + ": " + ex.getMessage());
            return;
        }

        BackpackSession session = new BackpackSession(player.getUniqueId(), owner.getUniqueId(), id, BackpackItem.getTitle(stack), rows);
        BackpackMenu menu = new BackpackMenu(this, session, contents);
        session.attachMenu(menu);

        sessionsByBackpack.put(id, session);
        sessionsByViewer.put(player.getUniqueId(), session);

        menu.open(player);
    }

    public boolean isActive(BackpackSession session) {
        return sessionsByBackpack.get(session.getBackpackId()) == session;
    }

    public boolean isUsable(BackpackSession session) {
        return isActive(session) && findSlot(session) != MISSING;
    }

    public void saveSnapshot(BackpackSession session) {
        if (session.getMenu() == null || !isActive(session)) return;

        int slot = findSlot(session);
        if (slot == MISSING) {
            OpenMinetopia.getInstance().getLogger().warning("Backpack " + session.getBackpackId() + " is no longer in the inventory of "
                    + session.getOwner() + ", its last changes were not saved.");
            return;
        }

        ItemStack[] live = session.getMenu().gui.getInventory().getContents();
        ItemStack[] snapshot = new ItemStack[session.getRows() * 9];
        int copy = Math.min(live.length, snapshot.length);
        System.arraycopy(live, 0, snapshot, 0, copy);

        Player owner = Bukkit.getPlayer(session.getOwner());
        ItemStack stack = slot == CURSOR ? owner.getItemOnCursor() : owner.getInventory().getItem(slot);
        BackpackItem.setContents(stack, snapshot);
        if (slot == CURSOR) owner.setItemOnCursor(stack);
        else owner.getInventory().setItem(slot, stack);
    }

    private int findSlot(BackpackSession session) {
        Player owner = Bukkit.getPlayer(session.getOwner());
        if (owner == null) return MISSING;

        PlayerInventory inventory = owner.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item != null && session.getBackpackId().equals(BackpackItem.getId(item))) return slot;
        }
        return session.getBackpackId().equals(BackpackItem.getId(owner.getItemOnCursor())) ? CURSOR : MISSING;
    }

    public void close(BackpackSession session) {
        if (!isActive(session)) return;
        try {
            saveSnapshot(session);
        } finally {
            sessionsByBackpack.remove(session.getBackpackId());
            sessionsByViewer.remove(session.getViewer());
        }
    }

    public void end(BackpackSession session) {
        if (!isActive(session)) return;
        close(session);

        Player viewer = Bukkit.getPlayer(session.getViewer());
        if (viewer == null) return;
        if (session.getMenu().gui.getInventory().equals(viewer.getOpenInventory().getTopInventory())) viewer.closeInventory();
    }

    public void endAll(Player player) {
        for (BackpackSession session : List.copyOf(sessionsByBackpack.values())) {
            if (session.getViewer().equals(player.getUniqueId())) close(session);
            else if (session.getOwner().equals(player.getUniqueId())) end(session);
        }
    }

    @Nullable
    public BackpackSession getSession(UUID backpackId) {
        return sessionsByBackpack.get(backpackId);
    }

    @Nullable
    public BackpackSession getSessionByViewer(UUID viewer) {
        return sessionsByViewer.get(viewer);
    }

    public boolean isOpen(UUID backpackId) {
        return sessionsByBackpack.containsKey(backpackId);
    }

    public void scheduleSave(BackpackSession session) {
        Bukkit.getScheduler().runTask(OpenMinetopia.getInstance(), () -> {
            if (isActive(session)) {
                saveSnapshot(session);
            }
        });
    }

    private int removeInventoryDuplicates(Player player, int keepSlot, UUID id) {
        PlayerInventory inv = player.getInventory();
        int removed = 0;

        for (int i = 0; i < 36; i++) {
            if (i == keepSlot) continue;
            ItemStack item = inv.getItem(i);
            if (item == null) continue;
            if (id.equals(BackpackItem.getId(item))) {
                inv.setItem(i, null);
                removed++;
            }
        }

        ItemStack offhand = inv.getItemInOffHand();
        if (keepSlot != OFFHAND && id.equals(BackpackItem.getId(offhand))) {
            inv.setItemInOffHand(null);
            removed++;
        }

        return removed;
    }

    public void closeAll() {
        List.copyOf(sessionsByBackpack.values()).forEach(this::end);
        sessionsByBackpack.clear();
        sessionsByViewer.clear();
    }
}