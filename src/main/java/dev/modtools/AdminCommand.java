package dev.modtools;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

import java.util.List;
import java.util.Locale;

/** /admin nick lp <Rolle>: legt die LuckPerms-Gruppe fuer /nick fest (nur OP). */
public final class AdminCommand implements TabExecutor {

    private final ModTools plugin;

    public AdminCommand(ModTools plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.isOp()) {
            sender.sendMessage(Msg.err("Nur Operatoren dürfen diesen Befehl benutzen."));
            return true;
        }
        if (args.length != 3 || !args[0].equalsIgnoreCase("nick") || !args[1].equalsIgnoreCase("lp")) {
            sender.sendMessage(Msg.err("Nutzung: /admin nick lp <Rolle>"));
            return true;
        }
        if (!hasLuckPerms()) {
            sender.sendMessage(Msg.err("LuckPerms ist nicht installiert."));
            return true;
        }
        String rank = args[2].toLowerCase(Locale.ROOT);
        if (!NickRanks.groups().contains(rank)) {
            sender.sendMessage(Msg.err("Die LuckPerms-Gruppe '" + rank + "' gibt es nicht."));
            return true;
        }
        plugin.getConfig().set("nick.rank", rank);
        plugin.saveConfig();
        sender.sendMessage(Msg.ok("/nick benutzt jetzt die Rolle '" + rank + "'."));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.isOp()) {
            return List.of();
        }
        List<String> options = switch (args.length) {
            case 1 -> List.of("nick");
            case 2 -> List.of("lp");
            case 3 -> hasLuckPerms() ? NickRanks.groups() : List.of();
            default -> List.of();
        };
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(o -> o.startsWith(typed)).toList();
    }

    private static boolean hasLuckPerms() {
        return Bukkit.getPluginManager().getPlugin("LuckPerms") != null;
    }
}
