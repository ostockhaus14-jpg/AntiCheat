package de.anticheat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class ViolationManager {

    private final AntiCheatPlugin plugin;
    private BukkitTask task;
    /** Zaehler pro Spieler und Vergehen; bleibt bis zum Neustart oder /ac reset. */
    private final Map<String, Integer> counts = new HashMap<>();

    private static final String LINE = "&e[GlowAC] &c%player% &e(%action%) [%count%x]";
    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("autototem", "AutoTotem"),
            Map.entry("fly", "Fly"),
            Map.entry("stunslam", "Stunslam"),
            Map.entry("cobweb-hit", "Cobweb-Hit"),
            Map.entry("reach", "Reach"),
            Map.entry("killaura", "KillAura"),
            Map.entry("nofall", "NoFall"),
            Map.entry("speed", "Speed"),
            Map.entry("scaffold", "Scaffold"),
            Map.entry("velocity", "Velocity"),
            Map.entry("autoclicker", "AutoClicker"),
            Map.entry("spider", "Spider"),
            Map.entry("jesus", "Jesus"),
            Map.entry("fastplace", "FastPlace"),
            Map.entry("criticals", "Criticals"),
            Map.entry("timer", "Timer"),
            Map.entry("inventorymove", "InventoryMove"),
            Map.entry("aimassist", "AimAssist"),
            Map.entry("macromovement", "RoboticMovement"),
            Map.entry("inputmacro", "InputMacro"),
            Map.entry("autocrystal", "AutoCrystal"),
            Map.entry("anchoraura", "AnchorAura"),
            Map.entry("autoconsume", "AutoConsume"),
            Map.entry("noslowdown", "NoSlowdown"),
            Map.entry("noweb", "NoWeb"),
            Map.entry("airstrafe", "AirStrafe"),
            Map.entry("boatfly", "BoatFly"),
            Map.entry("keepsprint", "KeepSprint"),
            Map.entry("fastbow", "FastBow"),
            Map.entry("ghosthand", "GhostHand"),
            Map.entry("aimsnap", "AimSnap"),
            Map.entry("killauraangle", "KillAuraAngle"),
            Map.entry("killauramulti", "KillAuraMulti"),
            Map.entry("backtrack", "Backtrack"),
            Map.entry("autoshield", "AutoShield"),
            Map.entry("elytrafly", "ElytraFly"),
            Map.entry("step", "Step"),
            Map.entry("fastladder", "FastLadder"),
            Map.entry("omnisprint", "OmniSprint"),
            Map.entry("phase", "Phase"),
            Map.entry("blink", "Blink"),
            Map.entry("highjump", "HighJump"),
            Map.entry("jesuslava", "JesusLava"),
            Map.entry("scaffoldangle", "ScaffoldAngle"),
            Map.entry("scaffoldrhythm", "ScaffoldRhythm"),
            Map.entry("nuker", "Nuker"),
            Map.entry("autoarmor", "AutoArmor"),
            Map.entry("autotool", "AutoTool"),
            Map.entry("roboticmovement", "RoboticMovement"),
            Map.entry("badpackets", "BadPackets"));

    public ViolationManager(AntiCheatPlugin plugin) {
        this.plugin = plugin;
    }

    private String line(Player p, String check, int count) {
        return plugin.getConfig().getString("settings.message-format", LINE)
                .replace("%player%", plugin.nameOf(p))
                .replace("%action%", NAMES.getOrDefault(check, check))
                .replace("%count%", String.valueOf(count));
    }

    private int count(Player p, String key) {
        return counts.merge(p.getUniqueId() + ":" + key, 1, Integer::sum);
    }

    public void notifyCounted(Player p, String check) {
        if (plugin.isBypassed(p)) return;
        notifyStaff(check, line(p, check, count(p, check)));
    }

    public void resetCounts(Player p) {
        counts.keySet().removeIf(k -> k.startsWith(p.getUniqueId() + ":"));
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

    /** Sendet eine reine Info-Meldung (ohne VL) an alle mit glowac.report.<check>. */
    public void notifyStaff(String check, String legacyText) {
        Component msg = LegacyComponentSerializer.legacyAmpersand().deserialize(legacyText);
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.hasPermission("glowac.report." + check) && plugin.data(staff).alerts) {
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
        if (plugin.isBypassed(p)) return false;

        FileConfiguration cfg = plugin.getConfig();
        boolean bedrock = plugin.isBedrock(p);
        if (bedrock) {
            amount *= Math.max(0.0, cfg.getDouble("bedrock.violation-multiplier", 0.75));
        }
        if (!Double.isFinite(amount) || amount <= 0.0) return false;

        PlayerData d = plugin.data(p);
        double vl = d.vl.merge(check, amount, Double::sum);
        long now = System.currentTimeMillis();

        int count = count(p, check);
        Long last = d.lastAlert.get(check);
        if (last == null || now - last >= cfg.getLong("settings.alert-cooldown-ms", 400)) {
            d.lastAlert.put(check, now);
            String vlText = String.format(Locale.ROOT, "%.1f", vl);
            String text = line(p, check, count);
            Component msg = LegacyComponentSerializer.legacyAmpersand().deserialize(text);
            for (Player staff : Bukkit.getOnlinePlayers()) {
                if (staff.hasPermission("glowac.report." + check) && plugin.data(staff).alerts) {
                    staff.sendMessage(msg);
                }
            }
            if (cfg.getBoolean("settings.log-to-console", true)) {
                plugin.getLogger().info(p.getName() + " -> " + check + " (VL " + vlText + ") " + info);
            }
        }

        double max = plugin.num(check, "max-vl", 20);
        boolean kickOnMaxVl = cfg.getBoolean("checks." + check + ".kick-on-max-vl",
                cfg.getBoolean("punishment.enabled", true));
        boolean bedrockPunishments = cfg.getBoolean("bedrock.punishments.enabled", false);
        if (kickOnMaxVl && (!bedrock || bedrockPunishments) && vl >= max) {
            d.vl.remove(check);
            for (String cmd : cfg.getStringList("punishment.commands")) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd
                        .replace("%player%", p.getName())
                        .replace("%check%", check)
                        .replace("%vl%", String.format(Locale.ROOT, "%.1f", vl)));
            }
        }
        boolean cancelAction = cfg.getBoolean("checks." + check + ".cancel-action",
                cfg.getBoolean("settings.setback", true));
        if (bedrock && !cfg.getBoolean("bedrock.cancel-actions", false)) return false;
        return cancelAction;
    }
}
