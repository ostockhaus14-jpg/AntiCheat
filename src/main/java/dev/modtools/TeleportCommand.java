package dev.modtools;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

/** /tp <Spieler> (here = false) und /tphere <Spieler> (here = true). */
public final class TeleportCommand implements CommandExecutor, TabCompleter {

    private final boolean here;

    public TeleportCommand(boolean here) {
        this.here = here;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player me)) {
            sender.sendMessage(Msg.err("Dieser Befehl ist nur für Spieler."));
            return true;
        }
        if (args.length != 1) {
            sender.sendMessage(Msg.err("Verwendung: /" + label + " <Spieler>"));
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null || !VanishManager.canSee(sender, target)) {
            sender.sendMessage(Msg.err("Spieler '" + args[0] + "' ist nicht online."));
            return true;
        }
        if (target.equals(me)) {
            sender.sendMessage(Msg.err("Du kannst dich nicht zu dir selbst teleportieren."));
            return true;
        }

        if (here) {
            target.teleportAsync(me.getLocation()).thenAccept(success -> {
                if (success) {
                    me.sendMessage(Msg.ok(target.getName() + " wurde zu dir teleportiert."));
                    target.sendMessage(Msg.info("Du wurdest zu " + me.getName() + " teleportiert."));
                } else {
                    me.sendMessage(Msg.err("Teleport fehlgeschlagen."));
                }
            });
        } else {
            me.teleportAsync(target.getLocation()).thenAccept(success -> {
                if (success) {
                    me.sendMessage(Msg.ok("Du wurdest zu " + target.getName() + " teleportiert."));
                } else {
                    me.sendMessage(Msg.err("Teleport fehlgeschlagen."));
                }
            });
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? Msg.online(args[0]) : List.of();
    }
}
