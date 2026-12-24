package de.anticheat;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.GameMode;
import org.bukkit.Input;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * Meldet Inventar-Klicks, die mit offenem Inventar unmoeglich sind:
 * gleichzeitig W/A/S/D druecken, Hotbar-Slot wechseln, angreifen oder Haende tauschen.
 * Blocken mit dem Schild wird bewusst NICHT gewertet (geht auch mit offenem Inventar).
 */
public final class AutoTotemListener implements Listener {

    private static final String CHECK = "autototem";

    private final AntiCheatPlugin plugin;

    public AutoTotemListener(AntiCheatPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || skip(p)) return;
        PlayerData d = plugin.data(p);
        long now = System.nanoTime();
        String action = describe(e);
        d.lastInvClick = now;
        d.lastClickAction = action;

        // Tasten, nicht Position: Fallen, Knockback, Wasser und Eis zaehlen nicht.
        Input in = p.getCurrentInput();
        String reason = null;
        if (in.isForward() || in.isBackward() || in.isLeft() || in.isRight()) {
            reason = "beim Laufen";
        } else if (sameTick(d.lastSlotChange, now)) {
            reason = "beim Slotwechsel";
        } else if (sameTick(d.lastAttack, now)) {
            reason = "beim Angreifen";
        }
        if (reason != null && report(p, action, reason)) e.setCancelled(true);
    }

    // Die folgenden Handler decken die umgekehrte Reihenfolge ab: erst Klick, dann Aktion.

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSlot(PlayerItemHeldEvent e) {
        Player p = e.getPlayer();
        if (skip(p)) return;
        PlayerData d = plugin.data(p);
        long now = System.nanoTime();
        d.lastSlotChange = now;
        if (sameTick(d.lastInvClick, now) && report(p, d.lastClickAction, "beim Slotwechsel")) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttack(PrePlayerAttackEntityEvent e) {
        Player p = e.getPlayer();
        if (skip(p)) return;
        PlayerData d = plugin.data(p);
        long now = System.nanoTime();
        d.lastAttack = now;
        if (sameTick(d.lastInvClick, now) && report(p, d.lastClickAction, "beim Angreifen")) {
            e.setCancelled(true);
        }
    }

    /** F ausserhalb des Inventars. (F im Inventar kommt als InventoryClickEvent an.) */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (skip(p)) return;
        PlayerData d = plugin.data(p);
        if (sameTick(d.lastInvClick, System.nanoTime())
                && report(p, d.lastClickAction, "beim Händetausch")) {
            e.setCancelled(true);
        }
    }

    private boolean skip(Player p) {
        GameMode gm = p.getGameMode();
        return !plugin.enabled(CHECK) || p.hasPermission("glowac.imune")
                || gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR;
    }

    private boolean sameTick(long then, long now) {
        // Nach einem Serverlag kommen Pakete gebuendelt an -> nicht werten.
        if (then == 0 || System.currentTimeMillis() - plugin.lastStall() < 1500) return false;
        return now - then <= (long) (plugin.num(CHECK, "window-ms", 50) * 1_000_000L);
    }

    private boolean report(Player p, String action, String reason) {
        String text = action + " " + reason;
        return plugin.violations().flag(p, CHECK, 1, text);
    }

    /** Beschreibt, was der Klick bewirkt. */
    private static String describe(InventoryClickEvent e) {
        ItemStack clicked = e.getCurrentItem();
        ItemStack cursor = e.getCursor();
        ClickType click = e.getClick();

        if (click == ClickType.SWAP_OFFHAND && is(clicked, Material.TOTEM_OF_UNDYING)) {
            return "Totem in die Offhand gelegt";
        }
        if (e.getClickedInventory() instanceof PlayerInventory inv) {
            int slot = e.getSlot();
            if (slot == 40 && is(cursor, Material.TOTEM_OF_UNDYING)) {
                return "Totem in die Offhand gelegt";
            }
            if (slot >= 36 && slot <= 39) {
                if (is(cursor, Material.ELYTRA)) return "Elytra angezogen";
                if (is(clicked, Material.ELYTRA)) return "Elytra ausgezogen";
                return "Rüstung gewechselt";
            }
            // Shift-Klick zieht Ruestung nur im eigenen Inventar an, wenn der Platz frei ist
            if (click.isShiftClick() && clicked != null
                    && e.getView().getTopInventory().getType() == InventoryType.CRAFTING) {
                EquipmentSlot target = clicked.getType().getEquipmentSlot();
                boolean armor = target == EquipmentSlot.HEAD || target == EquipmentSlot.CHEST
                        || target == EquipmentSlot.LEGS || target == EquipmentSlot.FEET;
                if (armor && inv.getItem(target).getType() == Material.AIR) {
                    return clicked.getType() == Material.ELYTRA ? "Elytra angezogen" : "Rüstung angezogen";
                }
            }
        }
        return "Inventar benutzt";
    }

    private static boolean is(ItemStack item, Material type) {
        return item != null && item.getType() == type;
    }
}
