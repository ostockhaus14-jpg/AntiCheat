package dev.modtools;

import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

public final class BanCommand implements CommandExecutor, TabCompleter {

    private final ModTools plugin;
    private final BanManager bans;

    public BanCommand(ModTools plugin, BanManager bans) {
        this.plugin = plugin;
        this.bans = bans;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length < 1) {
            sender.sendMessage(Msg.err("Verwendung: /ban <Spieler> [Grund] [Zeit]"));
            sender.sendMessage(Msg.info("Ohne Zeit = permanent. Auf Zeit: /ban <Spieler> <Grund> <Zeit> (z. B. 12h, 1d, 7d, 2w)"));
            return true;
        }

        OfflinePlayer target = MuteManager.findPlayer(args[0]);
        if (target == null) {
            sender.sendMessage(Msg.err("Spieler '" + args[0] + "' wurde nicht gefunden (war noch nie auf dem Server)."));
            return true;
        }
        if (sender instanceof Player p && p.getUniqueId().equals(target.getUniqueId())) {
            sender.sendMessage(Msg.err("Du kannst dich nicht selbst bannen."));
            return true;
        }

        BanArgs.Parsed parsed = BanArgs.parse(args);
        if (plugin.getConfig().getBoolean("ban.require-reason", false) && parsed.reason().isBlank()) {
            sender.sendMessage(Msg.err("Ein Grund ist Pflicht: /ban <Spieler> <Grund> [Zeit]"));
            return true;
        }

        long until = parsed.permanent() ? -1L : System.currentTimeMillis() + parsed.duration();
        String name = target.getName() != null ? target.getName() : args[0];

        BanManager.Ban ban = new BanManager.Ban(target.getUniqueId(), name, until, parsed.reason(), sender.getName());
        bans.add(ban);

        String lengthText = parsed.permanent() ? "permanent" : TimeUtil.format(parsed.duration());
        String reasonText = parsed.reason().isBlank() ? "Kein Grund angegeben" : parsed.reason();
        sender.sendMessage(Msg.ok(name + " wurde gebannt (" + lengthText + "). Grund: " + reasonText));

        Player online = target.getPlayer();
        if (online != null) {
            online.kick(BanManager.kickMessage(ban));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return Msg.online(args[0]);
        }
        if (args.length >= 3) {
            return List.of("12h", "1d", "7d", "2w", "perm").stream()
                    .filter(s -> s.startsWith(args[args.length - 1].toLowerCase()))
                    .toList();
        }
        return List.of();
    }
}
