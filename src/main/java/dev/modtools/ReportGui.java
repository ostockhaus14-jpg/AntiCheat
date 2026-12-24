package dev.modtools;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Report-Dashboard.
 * Übersicht: ein Buch pro gemeldetem Spieler. Klick -> Detailansicht mit je einem Item pro Report
 * (passend zum Grund, benannt nach Grund, Infos in der Beschreibung) und dem Button "Fall gelöst".
 */
public final class ReportGui implements Listener {

    private static final int SIZE = 54;
    private static final int PER_PAGE = 45;
    private static final int SLOT_BACK_OR_PREV = 45;
    private static final int SLOT_CENTER = 49;
    private static final int SLOT_NEXT_OR_INFO = 53;

    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ZoneId.systemDefault());

    static final class Holder implements InventoryHolder {
        final boolean detail;
        final int page;
        final UUID target;
        final UUID[] slotTargets = new UUID[PER_PAGE];
        boolean hasNext;
        private Inventory inventory;

        Holder(boolean detail, int page, UUID target) {
            this.detail = detail;
            this.page = page;
            this.target = target;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final ModTools plugin;
    private final ReportManager reports;

    public ReportGui(ModTools plugin, ReportManager reports) {
        this.plugin = plugin;
        this.reports = reports;
    }

    // ---------- Übersicht ----------

    public void openOverview(Player viewer, int requestedPage) {
        Map<UUID, List<ReportManager.Report>> grouped = reports.openByTarget();
        List<Map.Entry<UUID, List<ReportManager.Report>>> entries = new ArrayList<>(grouped.entrySet());

        int pages = Math.max(1, (entries.size() + PER_PAGE - 1) / PER_PAGE);
        int page = Math.max(0, Math.min(requestedPage, pages - 1));

        Holder holder = new Holder(false, page, null);
        Inventory inv = Bukkit.createInventory(holder, SIZE,
                Component.text("Reports (" + entries.size() + " offen)", NamedTextColor.DARK_RED));
        holder.inventory = inv;

        int from = page * PER_PAGE;
        int to = Math.min(entries.size(), from + PER_PAGE);
        for (int i = from; i < to; i++) {
            Map.Entry<UUID, List<ReportManager.Report>> e = entries.get(i);
            int slot = i - from;
            holder.slotTargets[slot] = e.getKey();
            inv.setItem(slot, bookItem(viewer, e.getKey(), e.getValue()));
        }

        if (entries.isEmpty()) {
            inv.setItem(22, item(Material.EMERALD, "Keine offenen Reports", NamedTextColor.GREEN,
                    List.of(plain("Aktuell gibt es nichts zu tun.", NamedTextColor.GRAY))));
        }

        fillBottom(inv);
        holder.hasNext = page < pages - 1;
        if (page > 0) {
            inv.setItem(SLOT_BACK_OR_PREV, item(Material.ARROW, "Vorherige Seite", NamedTextColor.YELLOW, List.of()));
        }
        if (holder.hasNext) {
            inv.setItem(SLOT_NEXT_OR_INFO, item(Material.ARROW, "Nächste Seite", NamedTextColor.YELLOW, List.of()));
        }
        inv.setItem(SLOT_CENTER, item(Material.PAPER, "Seite " + (page + 1) + "/" + pages, NamedTextColor.GRAY, List.of()));

        viewer.openInventory(inv);
    }

    private ItemStack bookItem(Player viewer, UUID target, List<ReportManager.Report> list) {
        ReportManager.Report latest = list.get(0); // neueste zuerst
        Player online = Bukkit.getPlayer(target);
        boolean isOnline = online != null && VanishManager.canSee(viewer, online);

        List<Component> lore = new ArrayList<>();
        lore.add(line("Offene Reports", String.valueOf(list.size())));
        lore.add(line("Status", isOnline ? "Online" : "Offline"));
        lore.add(line("Letzter Report", "vor " + TimeUtil.format(System.currentTimeMillis() - latest.time)));
        lore.add(line("Zuletzt von", latest.reporterName));
        lore.addAll(wrapped("Grund", latest.reason));
        lore.add(Component.empty());
        lore.add(plain("Klicken: Reports ansehen", NamedTextColor.YELLOW));

        return item(Material.BOOK, latest.targetName, NamedTextColor.GOLD, lore);
    }

    // ---------- Detailansicht ----------

    public void openDetail(Player viewer, UUID target) {
        List<ReportManager.Report> list = reports.openFor(target);
        if (list.isEmpty()) {
            viewer.sendMessage(Msg.info("Für diesen Spieler gibt es keine offenen Reports mehr."));
            openOverview(viewer, 0);
            return;
        }
        String name = list.get(0).targetName;

        Holder holder = new Holder(true, 0, target);
        Inventory inv = Bukkit.createInventory(holder, SIZE,
                Component.text("Reports: " + name, NamedTextColor.DARK_RED));
        holder.inventory = inv;

        int shown = Math.min(PER_PAGE, list.size());
        for (int i = 0; i < shown; i++) {
            inv.setItem(i, reportItem(list.get(i)));
        }

        fillBottom(inv);
        inv.setItem(SLOT_BACK_OR_PREV, item(Material.ARROW, "Zurück zur Übersicht", NamedTextColor.YELLOW, List.of()));
        inv.setItem(SLOT_CENTER, item(Material.EMERALD_BLOCK, "Fall gelöst", NamedTextColor.GREEN, List.of(
                plain("Markiert alle " + list.size() + " offenen Reports", NamedTextColor.GRAY),
                plain("gegen " + name + " als gelöst.", NamedTextColor.GRAY),
                Component.empty(),
                plain("Klicken zum Bestätigen", NamedTextColor.YELLOW))));
        if (list.size() > PER_PAGE) {
            inv.setItem(SLOT_NEXT_OR_INFO, item(Material.PAPER, "+" + (list.size() - PER_PAGE) + " weitere", NamedTextColor.GRAY,
                    List.of(plain("Es werden die neuesten " + PER_PAGE + " Reports angezeigt.", NamedTextColor.GRAY))));
        }

        viewer.openInventory(inv);
    }

    private ItemStack reportItem(ReportManager.Report r) {
        List<Component> lore = new ArrayList<>();
        lore.add(line("Report", "#" + r.id));
        lore.add(line("Gemeldeter Spieler", r.targetName));
        lore.add(line("Gemeldet von", r.reporterName));
        lore.add(line("Zeit", DATE.format(Instant.ofEpochMilli(r.time))));
        lore.add(line("Vor", TimeUtil.format(System.currentTimeMillis() - r.time)));
        lore.addAll(wrapped("Grund", r.reason));

        return item(itemFor(r.reason), "Grund: " + truncate(r.reason, 50), NamedTextColor.RED, lore);
    }

    /** Wählt anhand von Schlüsselwörtern aus der Config ein zum Grund passendes Item. */
    private Material itemFor(String reason) {
        String lower = reason.toLowerCase(Locale.ROOT);
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("report.reason-items");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                if (lower.contains(key.toLowerCase(Locale.ROOT))) {
                    Material m = Material.matchMaterial(sec.getString(key, ""));
                    if (m != null && m.isItem()) {
                        return m;
                    }
                }
            }
        }
        Material def = Material.matchMaterial(plugin.getConfig().getString("report.default-item", "PAPER"));
        return def != null && def.isItem() ? def : Material.PAPER;
    }

    // ---------- Klicks ----------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof Holder h)) {
            return;
        }
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != top) {
            return;
        }
        if (!p.hasPermission("reportdash.use")) {
            Bukkit.getScheduler().runTask(plugin, (Runnable) p::closeInventory);
            return;
        }

        int slot = e.getRawSlot();
        if (!h.detail) {
            if (slot >= 0 && slot < PER_PAGE && h.slotTargets[slot] != null) {
                UUID target = h.slotTargets[slot];
                click(p);
                Bukkit.getScheduler().runTask(plugin, () -> openDetail(p, target));
            } else if (slot == SLOT_BACK_OR_PREV && h.page > 0) {
                click(p);
                Bukkit.getScheduler().runTask(plugin, () -> openOverview(p, h.page - 1));
            } else if (slot == SLOT_NEXT_OR_INFO && h.hasNext) {
                click(p);
                Bukkit.getScheduler().runTask(plugin, () -> openOverview(p, h.page + 1));
            }
        } else {
            if (slot == SLOT_BACK_OR_PREV) {
                click(p);
                Bukkit.getScheduler().runTask(plugin, () -> openOverview(p, 0));
            } else if (slot == SLOT_CENTER) {
                Bukkit.getScheduler().runTask(plugin, () -> solve(p, h.target));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
    }

    private void solve(Player staff, UUID target) {
        String name = Bukkit.getOfflinePlayer(target).getName();
        int count = reports.solveCase(target, staff.getName());
        if (count == 0) {
            staff.sendMessage(Msg.err("Dieser Fall wurde bereits gelöst."));
        } else {
            String shown = name != null ? name : "dem Spieler";
            staff.playSound(staff.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.2f);
            staff.sendMessage(Msg.ok("Fall gegen " + shown + " gelöst (" + count + " Report" + (count == 1 ? "" : "s") + ")."));
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (!other.equals(staff) && other.hasPermission("reportdash.use")) {
                    other.sendMessage(Msg.info(staff.getName() + " hat den Fall gegen " + shown + " gelöst."));
                }
            }
        }
        openOverview(staff, 0);
    }

    private void click(Player p) {
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1f);
    }

    // ---------- Item-Helfer ----------

    private static void fillBottom(Inventory inv) {
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        pane.editMeta(meta -> meta.displayName(Component.text(" ").decoration(TextDecoration.ITALIC, false)));
        for (int slot = PER_PAGE; slot < SIZE; slot++) {
            inv.setItem(slot, pane);
        }
    }

    private static ItemStack item(Material material, String name, NamedTextColor color, List<Component> lore) {
        ItemStack stack = new ItemStack(material);
        stack.editMeta(meta -> {
            meta.displayName(plain(name, color));
            if (!lore.isEmpty()) {
                meta.lore(lore);
            }
        });
        return stack;
    }

    private static Component plain(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private static Component line(String label, String value) {
        return Component.text(label + ": ", NamedTextColor.GRAY)
                .append(Component.text(value, NamedTextColor.WHITE))
                .decoration(TextDecoration.ITALIC, false);
    }

    /** "Label: Text" mit Zeilenumbruch, damit lange Gründe in die Item-Beschreibung passen. */
    private static List<Component> wrapped(String label, String text) {
        List<Component> result = new ArrayList<>();
        List<String> lines = wrap(text, 38);
        for (int i = 0; i < lines.size(); i++) {
            if (i == 0) {
                result.add(line(label, lines.get(0)));
            } else {
                result.add(plain(lines.get(i), NamedTextColor.WHITE));
            }
        }
        return result;
    }

    private static List<String> wrap(String text, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : text.split("\\s+")) {
            while (word.length() > width) { // sehr lange Wörter hart trennen
                if (current.length() > 0) {
                    lines.add(current.toString());
                    current.setLength(0);
                }
                lines.add(word.substring(0, width));
                word = word.substring(width);
            }
            if (current.length() > 0 && current.length() + 1 + word.length() > width) {
                lines.add(current.toString());
                current.setLength(0);
            }
            if (current.length() > 0) {
                current.append(' ');
            }
            current.append(word);
        }
        if (current.length() > 0 || lines.isEmpty()) {
            lines.add(current.toString());
        }
        return lines;
    }

    private static String truncate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 3) + "...";
    }
}
