package dev.modtools;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class UserinfoCommand implements CommandExecutor, TabCompleter {

    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ZoneId.systemDefault());

    private final MuteManager mutes;
    private final BanManager bans;
    private final IpLog ipLog;

    public UserinfoCommand(MuteManager mutes, BanManager bans, IpLog ipLog) {
        this.mutes = mutes;
        this.bans = bans;
        this.ipLog = ipLog;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) {
            sender.sendMessage(Msg.err("Verwendung: /userinfo <Spieler>"));
            return true;
        }

        OfflinePlayer target = MuteManager.findPlayer(args[0]);
        if (target == null || (!target.isOnline() && !target.hasPlayedBefore())) {
            sender.sendMessage(Msg.err("Spieler '" + args[0] + "' wurde nicht gefunden (war noch nie auf dem Server)."));
            return true;
        }

        UUID id = target.getUniqueId();
        String name = target.getName() != null ? target.getName() : args[0];
        long now = System.currentTimeMillis();

        sender.sendMessage(Msg.prefix()
                .append(Component.text("--- Userinfo: " + name + " ---", NamedTextColor.AQUA))
                .hoverEvent(HoverEvent.showText(banHover(id))));
        sender.sendMessage(line("UUID", id.toString()));

        long first = target.getFirstPlayed();
        if (first > 0) {
            sender.sendMessage(line("Zuerst auf dem Server",
                    DATE.format(Instant.ofEpochMilli(first)) + " (vor " + TimeUtil.format(now - first) + ")"));
        } else {
            sender.sendMessage(line("Zuerst auf dem Server", "unbekannt"));
        }

        boolean visibleOnline = target.isOnline() && VanishManager.canSee(sender, target.getPlayer());
        if (visibleOnline) {
            sender.sendMessage(line("Status", "Jetzt online"));
        } else if (target.isOnline()) {
            // im Vanish und für den Absender unsichtbar: keine Hinweise geben
            sender.sendMessage(line("Zuletzt online", "unbekannt"));
        } else {
            long last = target.getLastPlayed();
            sender.sendMessage(line("Zuletzt online", last > 0 ? DATE.format(Instant.ofEpochMilli(last)) : "unbekannt"));
        }

        sender.sendMessage(line("Mute", muteText(id)));
        sender.sendMessage(line("Bann", banText(id)));

        // IPs
        Set<String> ips = ipLog.ips(id);
        if (ips.isEmpty()) {
            sender.sendMessage(line("IP-Daten", "keine (Spieler war seit der Plugin-Installation nicht online)"));
            return true;
        }
        long vpnCount = ips.stream().filter(ipLog::isVpn).count();
        sender.sendMessage(line("IPs", ips.size() + " bekannt (werden nicht angezeigt)"));
        sender.sendMessage(line("VPN/Proxy", vpnCount > 0
                ? "ja, erkannt bei " + vpnCount + " von " + ips.size() + " IPs"
                : "nicht erkannt"));

        if (vpnCount == ips.size()) {
            sender.sendMessage(Component.text(
                    "Zweitaccount-Abgleich nicht möglich: Es sind nur VPN-/Proxy-IPs bekannt.", NamedTextColor.GOLD));
            return true;
        }

        // mögliche Zweitaccounts
        List<IpLog.Alt> alts = ipLog.alts(id);
        if (alts.isEmpty()) {
            sender.sendMessage(Component.text("Mögliche Zweitaccounts: ", NamedTextColor.GRAY)
                    .append(Component.text("keine gefunden", NamedTextColor.GREEN)));
            return true;
        }
        sender.sendMessage(Component.text("Mögliche Zweitaccounts [" + alts.size() + "]:", NamedTextColor.GOLD));
        for (IpLog.Alt alt : alts) {
            boolean banned = bans.get(alt.uuid()) != null;
            Player altPlayer = Bukkit.getPlayer(alt.uuid());
            boolean online = altPlayer != null && VanishManager.canSee(sender, altPlayer);
            boolean muted = mutes.get(alt.uuid()) != null;

            // rot = gebannt, grün = online, grau = existiert, ist aber offline
            NamedTextColor color = banned ? NamedTextColor.RED
                    : online ? NamedTextColor.GREEN
                    : NamedTextColor.GRAY;

            List<String> flags = new ArrayList<>();
            flags.add(online ? "online" : "offline");
            if (banned) flags.add("gebannt");
            if (muted) flags.add("gemutet");

            // Maus drüber: wie lange der Account noch gebannt ist (oder "Nicht gebannt")
            sender.sendMessage(Component.text("  - " + alt.name(), color)
                    .append(Component.text(" (" + String.join(", ", flags) + ")", NamedTextColor.DARK_GRAY))
                    .hoverEvent(HoverEvent.showText(banHover(alt.uuid()))));
        }
        sender.sendMessage(Component.text("Rot = gebannt, grün = online, grau = offline.", NamedTextColor.DARK_GRAY));
        sender.sendMessage(Component.text("Hinweis: Gleiche IP kann auch Familie oder WLAN-Teilen bedeuten. VPN-/Proxy-IPs werden beim Abgleich ignoriert.",
                NamedTextColor.DARK_GRAY));
        return true;
    }

    /** Text für den Hover: Restdauer des Banns oder "Nicht gebannt". */
    private Component banHover(UUID id) {
        BanManager.Ban b = bans.get(id);
        if (b == null) {
            return Component.text("Nicht gebannt", NamedTextColor.GREEN);
        }
        return Component.text(b.permanent()
                ? "Permanent gebannt"
                : "Noch gebannt: " + TimeUtil.format(b.remaining()), NamedTextColor.RED);
    }

    private String muteText(UUID id) {
        MuteManager.Mute m = mutes.get(id);
        if (m == null) {
            return "nicht gemutet";
        }
        String time = m.permanent() ? "permanent" : "noch " + TimeUtil.format(m.remaining());
        return "gemutet (" + time + ") - " + reasonText(m.reason());
    }

    private String banText(UUID id) {
        BanManager.Ban b = bans.get(id);
        if (b == null) {
            return "nicht gebannt";
        }
        String time = b.permanent() ? "permanent" : "noch " + TimeUtil.format(b.remaining());
        return "gebannt (" + time + ") - " + reasonText(b.reason());
    }

    private static String reasonText(String reason) {
        return reason.isBlank() ? "Kein Grund angegeben" : reason;
    }

    private static Component line(String label, String value) {
        return Component.text(label + ": ", NamedTextColor.GRAY)
                .append(Component.text(value, NamedTextColor.WHITE));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? Msg.online(args[0]) : List.of();
    }
}
