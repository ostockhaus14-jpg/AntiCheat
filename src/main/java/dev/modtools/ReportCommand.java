package dev.modtools;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** /report <Spieler> <Grund> */
public final class ReportCommand implements CommandExecutor, TabCompleter {

    private final ModTools plugin;
    private final ReportManager reports;
    private final Map<UUID, Long> lastReport = new ConcurrentHashMap<>();

    public ReportCommand(ModTools plugin, ReportManager reports) {
        this.plugin = plugin;
        this.reports = reports;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Msg.err("Dieser Befehl ist nur für Spieler."));
            return true;
        }
        if (args.length < 2) {
            p.sendMessage(Msg.err("Verwendung: /report <Spieler> <Grund>"));
            return true;
        }

        OfflinePlayer target = MuteManager.findPlayer(args[0]);
        Player onlineTarget = target == null ? null : target.getPlayer();
        if (target == null || (onlineTarget != null && !VanishManager.canSee(p, onlineTarget))) {
            p.sendMessage(Msg.err("Spieler '" + args[0] + "' wurde nicht gefunden."));
            return true;
        }
        if (target.getUniqueId().equals(p.getUniqueId())) {
            p.sendMessage(Msg.err("Du kannst dich nicht selbst reporten."));
            return true;
        }

        String reason = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
        int maxLen = Math.max(10, plugin.getConfig().getInt("report.max-reason-length", 200));
        if (reason.length() > maxLen) {
            p.sendMessage(Msg.err("Der Grund ist zu lang (maximal " + maxLen + " Zeichen)."));
            return true;
        }

        long cooldownMs = Math.max(0, plugin.getConfig().getLong("report.cooldown-seconds", 60L)) * 1000L;
        Long last = lastReport.get(p.getUniqueId());
        long now = System.currentTimeMillis();
        if (last != null && now - last < cooldownMs) {
            long wait = (cooldownMs - (now - last) + 999) / 1000;
            p.sendMessage(Msg.err("Bitte warte noch " + wait + " Sekunde(n), bevor du erneut reportest."));
            return true;
        }
        if (reports.hasOpen(p.getUniqueId(), target.getUniqueId())) {
            p.sendMessage(Msg.err("Du hast diesen Spieler bereits reportet, der Fall ist noch offen."));
            return true;
        }

        String targetName = target.getName() != null ? target.getName() : args[0];
        reports.add(target.getUniqueId(), targetName, p.getUniqueId(), p.getName(), reason);
        lastReport.put(p.getUniqueId(), now);

        p.sendMessage(Msg.ok("Dein Report gegen " + targetName + " wurde an das Team gesendet."));
        plugin.getLogger().info("Report: " + targetName + " wurde von " + p.getName() + " reportet: " + reason);

        // Nachricht an alle mit reportdash.use
        Component msg = Msg.prefix()
                .append(Component.text(targetName, NamedTextColor.YELLOW))
                .append(Component.text(" wurde von ", NamedTextColor.GRAY))
                .append(Component.text(p.getName(), NamedTextColor.YELLOW))
                .append(Component.text(" reportet mit dem Grund: ", NamedTextColor.GRAY))
                .append(Component.text(reason, NamedTextColor.WHITE))
                .hoverEvent(HoverEvent.showText(Component.text("Klicken: /reportdash öffnen", NamedTextColor.GRAY)))
                .clickEvent(ClickEvent.runCommand("/reportdash"));
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.hasPermission("reportdash.use")) {
                staff.sendMessage(msg);
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? Msg.online(args[0]) : List.of();
    }
}
