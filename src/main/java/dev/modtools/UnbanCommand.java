package dev.modtools;

import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.List;
import java.util.UUID;

public final class UnbanCommand implements CommandExecutor, TabCompleter {

    private final BanManager bans;

    public UnbanCommand(BanManager bans) {
        this.bans = bans;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) {
            sender.sendMessage(Msg.err("Verwendung: /unban <Spieler>"));
            return true;
        }

        UUID id = bans.idByName(args[0]);
        if (id == null) {
            OfflinePlayer target = MuteManager.findPlayer(args[0]);
            if (target != null) {
                id = target.getUniqueId();
            }
        }

        BanManager.Ban removed = id == null ? null : bans.remove(id);
        if (removed == null) {
            sender.sendMessage(Msg.err("'" + args[0] + "' ist nicht gebannt."));
            return true;
        }
        sender.sendMessage(Msg.ok(removed.name() + " wurde entbannt."));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? bans.bannedNames(args[0]) : List.of();
    }
}
