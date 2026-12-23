package de.anticheat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.Locale;

public final class ViolationManager {

    private final AntiCheatPlugin plugin;
    private BukkitTask task;

    public ViolationManager(AntiCheatPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        long interval = Math.max(1, plugin.getConfig().getLong("settings.vl-decay-interval-seconds", 30)) * 20L;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::decay, interval, interval);
    }

    public void stop() {
        if (task != null) task.cancel();
        task = null;
    }

    private void decay() {
        double amount = plugin.getConfig().getDouble("settings.vl-decay-amount", 1.0);
        for (PlayerData d : plugin.all()) {
            d.vl.replaceAll((k, v) -> v - amount);
            d.vl.values().removeIf(v -> v <= 0);
        }
    }

    /** Erhoeht den Buffer und meldet erst ab threshold. true = Event abbrechen (Setback). */
    public boolean hit(Player p, PlayerData d, String check, double add, double threshold,
                       double vlAmount, String info) {
        double b = d.addBuffer(check, add);
        if (b < threshold) return false;
        d.setBuffer(check, Math.max(0, threshold - 1));
        return flag(p, check, vlAmount, info);
    }

    public void ok(PlayerData d, String check, double decay) {
        d.decayBuffer(check, decay);
    }

    /** Sendet eine reine Info-Meldung (ohne VL) an alle Teammitglieder mit anticheat.alerts. */
    public void notifyStaff(String legacyText) {
        Component msg = LegacyComponentSerializer.legacyAmpersand().deserialize(legacyText);
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.hasPermission("anticheat.alerts") && plugin.data(staff).alerts) {
                staff.sendMessage(msg);
            }
        }
        if (plugin.getConfig().getBoolean("settings.log-to-console", true)) {
            plugin.getLogger().info(LegacyComponentSerializer.legacyAmpersand().serialize(msg)
                    .replaceAll("&[0-9a-fk-or]", ""));
        }
    }

    /** Meldet einen Verstoss. Gibt zurueck, ob ein Setback/Abbruch gewuenscht ist. */
    public boolean flag(Player p, String check, double amount, String info) {
        FileConfiguration cfg = plugin.getConfig();
        PlayerData d = plugin.data(p);
        double vl = d.vl.merge(check, amount, Double::sum);
        long now = System.currentTimeMillis();

        Long last = d.lastAlert.get(check);
        if (last == null || now - last >= cfg.getLong("settings.alert-cooldown-ms", 400)) {
            d.lastAlert.put(check, now);
            String vlText = String.format(Locale.ROOT, "%.1f", vl);
            String text = cfg.getString("settings.alert-format",
                            "&8[&cAC&8] &f%player% &7> &e%check% &8(&cVL %vl%&8) &7%info%")
                    .replace("%player%", p.getName())
                    .replace("%check%", check)
                    .replace("%vl%", vlText)
                    .replace("%info%", info);
            Component msg = LegacyComponentSerializer.legacyAmpersand().deserialize(text);
            for (Player staff : Bukkit.getOnlinePlayers()) {
                if (staff.hasPermission("anticheat.alerts") && plugin.data(staff).alerts) {
                    staff.sendMessage(msg);
                }
            }
            if (cfg.getBoolean("settings.log-to-console", true)) {
                plugin.getLogger().info(p.getName() + " -> " + check + " (VL " + vlText + ") " + info);
            }
        }

        double max = plugin.num(check, "max-vl", 20);
        if (cfg.getBoolean("punishment.enabled", true) && vl >= max) {
            d.vl.remove(check);
            for (String cmd : cfg.getStringList("punishment.commands")) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd
                        .replace("%player%", p.getName())
                        .replace("%check%", check)
                        .replace("%vl%", String.format(Locale.ROOT, "%.1f", vl)));
            }
        }
        return cfg.getBoolean("settings.setback", true);
    }
}
