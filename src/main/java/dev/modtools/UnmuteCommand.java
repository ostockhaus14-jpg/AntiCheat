package dev.modtools;

import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

public final class UnmuteCommand implements CommandExecutor, TabCompleter {

    private final MuteManager mutes;

    public UnmuteCommand(MuteManager mutes) {
        this.mutes = mutes;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) {
            sender.sendMessage(Msg.err("Verwendung: /unmute <Spieler>"));
            return true;
        }

        UUID id = mutes.idByName(args[0]);
        if (id == null) {
            OfflinePlayer target = MuteManager.findPlayer(args[0]);
            if (target != null) {
                id = target.getUniqueId();
            }
        }

        MuteManager.Mute removed = id == null ? null : mutes.remove(id);
        if (removed == null) {
            sender.sendMessage(Msg.err("'" + args[0] + "' ist nicht gemutet."));
            return true;
        }

        sender.sendMessage(Msg.ok(removed.name() + " wurde entmutet."));
        Player online = org.bukkit.Bukkit.getPlayer(removed.uuid());
        if (online != null) {
            online.sendMessage(Msg.ok("Du wurdest entmutet."));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? mutes.mutedNames(args[0]) : List.of();
    }
}
