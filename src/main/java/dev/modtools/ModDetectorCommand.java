package dev.modtools;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ModDetectorCommand implements TabExecutor {

    private static final String PREFIX = "&e[GlowAC] &7";
    private final ModDetectorManager detector;

    public ModDetectorCommand(ModDetectorManager detector) {
        this.detector = detector;
    }

    private static void send(CommandSender sender, String message) {
        sender.sendMessage(LegacyComponentSerializer.legacyAmpersand().deserialize(PREFIX + message));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            help(sender);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "alerts" -> {
                if (!(sender instanceof Player player)) {
                    send(sender, "&cDieser Befehl ist nur fuer Spieler.");
                    return true;
                }
                if (!player.hasPermission("moddetector.alerts")) {
                    send(sender, "&cKeine Berechtigung.");
                    return true;
                }
                boolean enabled = detector.toggleAlerts(player);
                send(sender, enabled ? "&aModDetector-Meldungen aktiviert." : "&cModDetector-Meldungen deaktiviert.");
            }
            case "info" -> {
                if (!sender.hasPermission("moddetector.admin")) {
                    send(sender, "&cKeine Berechtigung.");
                    return true;
                }
                if (args.length < 2) {
                    send(sender, "&cNutzung: /" + label + " info <Spieler>");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    send(sender, "&cSpieler ist nicht online.");
                    return true;
                }
                send(sender, "&fPassive Mod-Erkennung fuer &e" + target.getName() + "&f:");
                for (String line : detector.infoLines(target)) {
                    sender.sendMessage(LegacyComponentSerializer.legacyAmpersand().deserialize(PREFIX + line));
                }
            }
            case "reload" -> {
                if (!sender.hasPermission("moddetector.admin")) {
                    send(sender, "&cKeine Berechtigung.");
                    return true;
                }
                detector.reload();
                send(sender, "&aModDetector-Datenbank neu geladen.");
            }
            default -> help(sender);
        }
        return true;
    }

    private void help(CommandSender sender) {
        send(sender, "&e/moddetector alerts &8- &7Meldungen an/aus");
        send(sender, "&e/moddetector info <Spieler> &8- &7Passive Signale anzeigen");
        send(sender, "&e/moddetector reload &8- &7Datenbank neu laden");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> suggestions = new ArrayList<>();
        if (args.length == 1) {
            for (String option : List.of("alerts", "info", "reload")) {
                if (option.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    suggestions.add(option);
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("info")
                && sender.hasPermission("moddetector.admin")) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getName().toLowerCase(Locale.ROOT)
                        .startsWith(args[1].toLowerCase(Locale.ROOT))) {
                    suggestions.add(player.getName());
                }
            }
        }
        return suggestions;
    }
}
