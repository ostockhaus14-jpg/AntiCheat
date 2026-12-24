package dev.modtools;

import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.List;
import java.util.UUID;

/** /editban <Spieler> <Zeit>: ändert die Dauer eines bestehenden Banns (ab jetzt gerechnet). */
public final class EditbanCommand implements CommandExecutor, TabCompleter {

    private final BanManager bans;

    public EditbanCommand(BanManager bans) {
        this.bans = bans;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 2) {
            sender.sendMessage(Msg.err("Verwendung: /editban <Spieler> <Zeit>"));
            sender.sendMessage(Msg.info("Setzt die Bann-Dauer neu (ab jetzt gerechnet). Zeit z. B. 12h, 1d, 7d, 2w oder perm"));
            return true;
        }

        UUID id = bans.idByName(args[0]);
        if (id == null) {
            OfflinePlayer target = MuteManager.findPlayer(args[0]);
            if (target != null) {
                id = target.getUniqueId();
            }
        }
        BanManager.Ban old = id == null ? null : bans.get(id);
        if (old == null) {
            sender.sendMessage(Msg.err("'" + args[0] + "' ist nicht gebannt."));
            return true;
        }

        Long duration = TimeUtil.parse(args[1]);
        if (duration == null) {
            sender.sendMessage(Msg.err("Ungültige Zeit: '" + args[1] + "'. Beispiele: 12h, 1d, 7d, 2w, perm"));
            return true;
        }

        boolean permanent = duration == TimeUtil.PERMANENT;
        long length = permanent ? -1L : Math.min(duration, BanArgs.MAX_MILLIS);
        long until = permanent ? -1L : System.currentTimeMillis() + length;

        String before = old.permanent() ? "permanent" : "noch " + TimeUtil.format(old.remaining());
        String after = permanent ? "permanent" : TimeUtil.format(length);

        // Grund und ursprünglicher Ersteller bleiben erhalten
        bans.add(new BanManager.Ban(old.uuid(), old.name(), until, old.reason(), old.by()));

        sender.sendMessage(Msg.ok("Bann von " + old.name() + " geändert: " + before + " -> " + after + "."));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return bans.bannedNames(args[0]);
        }
        if (args.length == 2) {
            return List.of("12h", "1d", "7d", "2w", "perm").stream()
                    .filter(s -> s.startsWith(args[1].toLowerCase()))
                    .toList();
        }
        return List.of();
    }
}
