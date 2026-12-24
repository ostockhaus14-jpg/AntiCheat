package dev.modtools;

import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;

public final class MuteCommand implements CommandExecutor, TabCompleter {

    private static final long MAX_MILLIS = 3650L * 86_400_000L; // ca. 10 Jahre

    private final MuteManager mutes;

    public MuteCommand(MuteManager mutes) {
        this.mutes = mutes;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Msg.err("Verwendung: /mute <Spieler> <Zeit> [Grund]"));
            sender.sendMessage(Msg.info("Zeit z. B. 30s, 10m, 2h, 1d, 1w, 1h30m oder perm"));
            return true;
        }

        OfflinePlayer target = MuteManager.findPlayer(args[0]);
        if (target == null) {
            sender.sendMessage(Msg.err("Spieler '" + args[0] + "' wurde nicht gefunden (war noch nie auf dem Server)."));
            return true;
        }

        Long duration = TimeUtil.parse(args[1]);
        if (duration == null) {
            sender.sendMessage(Msg.err("Ungültige Zeit: '" + args[1] + "'. Beispiele: 30m, 2h, 1d, 1w, 1h30m, perm"));
            return true;
        }

        String reason = args.length > 2 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)) : "";
        boolean permanent = duration == TimeUtil.PERMANENT;
        long length = permanent ? -1L : Math.min(duration, MAX_MILLIS);
        long until = permanent ? -1L : System.currentTimeMillis() + length;
        String name = target.getName() != null ? target.getName() : args[0];

        mutes.add(new MuteManager.Mute(target.getUniqueId(), name, until, reason, sender.getName()));

        String lengthText = permanent ? "permanent" : TimeUtil.format(length);
        String reasonText = reason.isBlank() ? "Kein Grund angegeben" : reason;

        sender.sendMessage(Msg.ok(name + " wurde gemutet (" + lengthText + "). Grund: " + reasonText));

        Player online = target.getPlayer();
        if (online != null) {
            online.sendMessage(Msg.err("Du wurdest gemutet (" + lengthText + "). Grund: " + reasonText));
            online.sendMessage(Msg.info("Du kannst nicht mehr schreiben oder im Voicechat sprechen, hören kannst du weiterhin."));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return Msg.online(args[0]);
        }
        if (args.length == 2) {
            return List.of("10m", "1h", "1d", "7d", "perm").stream()
                    .filter(s -> s.startsWith(args[1].toLowerCase()))
                    .toList();
        }
        return List.of();
    }
}
