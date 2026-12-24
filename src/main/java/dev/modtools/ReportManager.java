package dev.modtools;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/** Speichert alle Reports (reports.yml). Gelöste Reports bleiben als Verlauf erhalten. */
public final class ReportManager {

    public static final class Report {
        final int id;
        final UUID targetId;
        final String targetName;
        final UUID reporterId;
        final String reporterName;
        final String reason;
        final long time;
        volatile boolean solved;
        volatile String solvedBy = "";
        volatile long solvedAt;

        Report(int id, UUID targetId, String targetName, UUID reporterId, String reporterName,
               String reason, long time) {
            this.id = id;
            this.targetId = targetId;
            this.targetName = targetName;
            this.reporterId = reporterId;
            this.reporterName = reporterName;
            this.reason = reason;
            this.time = time;
        }
    }

    private final ModTools plugin;
    private final File file;
    private final List<Report> reports = new CopyOnWriteArrayList<>();
    private int nextId = 1;

    public ReportManager(ModTools plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "reports.yml");
    }

    public void load() {
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        nextId = Math.max(1, y.getInt("next-id", 1));
        ConfigurationSection sec = y.getConfigurationSection("reports");
        if (sec == null) {
            return;
        }
        for (String key : sec.getKeys(false)) {
            ConfigurationSection c = sec.getConfigurationSection(key);
            if (c == null) {
                continue;
            }
            try {
                Report r = new Report(Integer.parseInt(key),
                        UUID.fromString(c.getString("target", "")), c.getString("target-name", "?"),
                        UUID.fromString(c.getString("reporter", "")), c.getString("reporter-name", "?"),
                        c.getString("reason", ""), c.getLong("time", 0L));
                r.solved = c.getBoolean("solved", false);
                r.solvedBy = c.getString("solved-by", "");
                r.solvedAt = c.getLong("solved-at", 0L);
                reports.add(r);
                nextId = Math.max(nextId, r.id + 1);
            } catch (IllegalArgumentException ignored) {
                // kaputten Eintrag überspringen
            }
        }
    }

    public synchronized void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("next-id", nextId);
        for (Report r : reports) {
            String p = "reports." + r.id;
            y.set(p + ".target", r.targetId.toString());
            y.set(p + ".target-name", r.targetName);
            y.set(p + ".reporter", r.reporterId.toString());
            y.set(p + ".reporter-name", r.reporterName);
            y.set(p + ".reason", r.reason);
            y.set(p + ".time", r.time);
            y.set(p + ".solved", r.solved);
            y.set(p + ".solved-by", r.solvedBy);
            y.set(p + ".solved-at", r.solvedAt);
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("reports.yml konnte nicht gespeichert werden: " + e.getMessage());
        }
    }

    public synchronized Report add(UUID targetId, String targetName, UUID reporterId, String reporterName, String reason) {
        Report r = new Report(nextId++, targetId, targetName, reporterId, reporterName, reason, System.currentTimeMillis());
        reports.add(r);
        save();
        return r;
    }

    /** Offene Reports gegen einen Spieler, neueste zuerst. */
    public List<Report> openFor(UUID target) {
        List<Report> list = new ArrayList<>();
        for (Report r : reports) {
            if (!r.solved && r.targetId.equals(target)) {
                list.add(r);
            }
        }
        list.sort(Comparator.comparingLong((Report r) -> r.time).reversed());
        return list;
    }

    /** Offene Reports pro gemeldetem Spieler; der Spieler mit dem neuesten Report steht vorne. */
    public Map<UUID, List<Report>> openByTarget() {
        List<Report> open = new ArrayList<>();
        for (Report r : reports) {
            if (!r.solved) {
                open.add(r);
            }
        }
        open.sort(Comparator.comparingLong((Report r) -> r.time).reversed());
        Map<UUID, List<Report>> grouped = new LinkedHashMap<>();
        for (Report r : open) {
            grouped.computeIfAbsent(r.targetId, k -> new ArrayList<>()).add(r);
        }
        return grouped;
    }

    public boolean hasOpen(UUID reporter, UUID target) {
        for (Report r : reports) {
            if (!r.solved && r.reporterId.equals(reporter) && r.targetId.equals(target)) {
                return true;
            }
        }
        return false;
    }

    /** Markiert alle offenen Reports gegen den Spieler als gelöst. */
    public synchronized int solveCase(UUID target, String by) {
        int count = 0;
        long now = System.currentTimeMillis();
        for (Report r : reports) {
            if (!r.solved && r.targetId.equals(target)) {
                r.solved = true;
                r.solvedBy = by;
                r.solvedAt = now;
                count++;
            }
        }
        if (count > 0) {
            save();
        }
        return count;
    }
}
