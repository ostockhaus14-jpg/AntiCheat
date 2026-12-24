package dev.modtools;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * /masban <Spieler> [Grund] [Zeit]: bannt den Spieler und alle bekannten Zweitaccounts
 * (Accounts, die mindestens eine Nicht-VPN-IP mit ihm teilen). Ohne Zeit permanent.
 */
public final class MasbanCommand implements CommandExecutor, TabCompleter {

    private final ModTools plugin;
    private final BanManager bans;
    private final IpLog ipLog;

    public MasbanCommand(ModTools plugin, BanManager bans, IpLog ipLog) {
        this.plugin = plugin;
        this.bans = bans;
        this.ipLog = ipLog;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length < 1) {
            sender.sendMessage(Msg.err("Verwendung: /masban <Spieler> [Grund] [Zeit]"));
            sender.sendMessage(Msg.info("Bannt den Spieler und alle bekannten Zweitaccounts. Ohne Zeit = permanent. "
                    + "Auf Zeit: /masban <Spieler> <Grund> <Zeit> (z. B. 12h, 1d, 7d, 2w)"));
            return true;
        }

        OfflinePlayer target = MuteManager.findPlayer(args[0]);
        if (target == null) {
            sender.sendMessage(Msg.err("Spieler '" + args[0] + "' wurde nicht gefunden (war noch nie auf dem Server)."));
            return true;
        }

        BanArgs.Parsed parsed = BanArgs.parse(args);
        if (plugin.getConfig().getBoolean("ban.require-reason", false) && parsed.reason().isBlank()) {
            sender.sendMessage(Msg.err("Ein Grund ist Pflicht: /masban <Spieler> <Grund> [Zeit]"));
            return true;
        }

        long until = parsed.permanent() ? -1L : System.currentTimeMillis() + parsed.duration();

        // Ziel + alle Zweitaccounts sammeln (ohne den ausführenden Spieler selbst)
        UUID senderId = sender instanceof Player sp ? sp.getUniqueId() : null;
        Map<UUID, String> accounts = new LinkedHashMap<>();
        accounts.put(target.getUniqueId(), target.getName() != null ? target.getName() : args[0]);
        List<IpLog.Alt> alts = ipLog.alts(target.getUniqueId());
        for (IpLog.Alt alt : alts) {
            accounts.put(alt.uuid(), alt.name());
        }
        if (senderId != null && accounts.containsKey(senderId)) {
            if (senderId.equals(target.getUniqueId())) {
                sender.sendMessage(Msg.err("Du kannst dich nicht selbst bannen."));
                return true;
            }
            accounts.remove(senderId);
        }

        List<String> banned = new ArrayList<>();
        List<String> alreadyBanned = new ArrayList<>();
        for (Map.Entry<UUID, String> e : accounts.entrySet()) {
            UUID id = e.getKey();
            String name = e.getValue();
            if (bans.get(id) != null) {
                alreadyBanned.add(name);
                continue;
            }
            BanManager.Ban ban = new BanManager.Ban(id, name, until, parsed.reason(), sender.getName());
            bans.add(ban);
            banned.add(name);

            Player online = Bukkit.getPlayer(id);
            if (online != null) {
                online.kick(BanManager.kickMessage(ban));
            }
        }

        String lengthText = parsed.permanent() ? "permanent" : TimeUtil.format(parsed.duration());
        String reasonText = parsed.reason().isBlank() ? "Kein Grund angegeben" : parsed.reason();

        sender.sendMessage(Msg.ok("Masban (" + lengthText + ", Grund: " + reasonText + "): "
                + banned.size() + " Account(s) gebannt: " + String.join(", ", banned)));
        if (!alreadyBanned.isEmpty()) {
            sender.sendMessage(Msg.info("Bereits gebannt (übersprungen): " + String.join(", ", alreadyBanned)));
        }
        if (alts.isEmpty()) {
            sender.sendMessage(Msg.info("Keine Zweitaccounts bekannt, es wurde nur der Spieler selbst gebannt."));
        }
        plugin.getLogger().info(sender.getName() + " hat per /masban " + banned.size()
                + " Account(s) gebannt: " + String.join(", ", banned));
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
