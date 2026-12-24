package de.anticheat;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class AcCommand implements TabExecutor {

    private static final String PREFIX = "&e[GlowAC] &7";
    private final AntiCheatPlugin plugin;

    public AcCommand(AntiCheatPlugin plugin) {
        this.plugin = plugin;
    }

    private static void msg(CommandSender s, String text) {
        s.sendMessage(LegacyComponentSerializer.legacyAmpersand().deserialize(PREFIX + text));
    }

    private void help(CommandSender s) {
        msg(s, "&e/ac alerts &8- &7Alerts an/aus");
        msg(s, "&e/ac info <Spieler> &8- &7Violation Level anzeigen");
        msg(s, "&e/ac reset <Spieler> &8- &7Violations zuruecksetzen");
        msg(s, "&e/ac reload &8- &7Config neu laden");
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (a.length == 0) {
            help(s);
            return true;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "alerts" -> {
                if (!(s instanceof Player p)) {
                    msg(s, "&cNur fuer Spieler.");
                    return true;
                }
                PlayerData d = plugin.data(p);
                d.alerts = !d.alerts;
                msg(s, d.alerts ? "&aAlerts aktiviert." : "&cAlerts deaktiviert.");
            }
            case "info" -> {
                if (a.length < 2) {
                    msg(s, "&cNutzung: /ac info <Spieler>");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null) {
                    msg(s, "&cSpieler nicht gefunden.");
                    return true;
                }
                Map<String, Double> vl = plugin.data(t).vl;
                if (vl.isEmpty()) {
                    msg(s, "&a" + t.getName() + " hat keine Violations.");
                } else {
                    msg(s, "&fViolations von &e" + t.getName() + "&f:");
                    vl.forEach((check, v) -> msg(s, "&8- &e" + check + " &7" + String.format(Locale.ROOT, "%.1f", v)));
                }
            }
            case "reset" -> {
                if (!s.hasPermission("anticheat.admin")) {
                    msg(s, "&cKeine Berechtigung.");
                    return true;
                }
                if (a.length < 2) {
                    msg(s, "&cNutzung: /ac reset <Spieler>");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null) {
                    msg(s, "&cSpieler nicht gefunden.");
                    return true;
                }
                PlayerData d = plugin.data(t);
                d.vl.clear();
                plugin.violations().resetCounts(t);
                msg(s, "&aViolations von " + t.getName() + " zurueckgesetzt.");
            }
            case "reload" -> {
                if (!s.hasPermission("anticheat.admin")) {
                    msg(s, "&cKeine Berechtigung.");
                    return true;
                }
                plugin.reload();
                msg(s, "&aConfig neu geladen.");
            }
            default -> help(s);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String alias, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            for (String o : List.of("alerts", "info", "reset", "reload")) {
                if (o.startsWith(a[0].toLowerCase(Locale.ROOT))) out.add(o);
            }
        } else if (a.length == 2 && (a[0].equalsIgnoreCase("info") || a[0].equalsIgnoreCase("reset"))) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(a[1].toLowerCase(Locale.ROOT))) out.add(p.getName());
            }
        }
        return out;
    }
}
