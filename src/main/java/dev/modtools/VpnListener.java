package dev.modtools;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

import java.net.InetAddress;
import java.util.UUID;

/** Prüft beim Login, ob der Spieler ein VPN/Proxy nutzt. */
public final class VpnListener implements Listener {

    private final ModTools plugin;
    private final VpnDetector detector;
    private final IpLog ipLog;

    public VpnListener(ModTools plugin, VpnDetector detector, IpLog ipLog) {
        this.plugin = plugin;
        this.detector = detector;
        this.ipLog = ipLog;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        FileConfiguration cfg = plugin.getConfig();
        if (!cfg.getBoolean("vpn.enabled", true)) {
            return;
        }
        // schon abgelehnt (z. B. gebannt)? Dann nichts mehr prüfen
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            return;
        }
        InetAddress addr = event.getAddress();
        if (addr.isAnyLocalAddress() || addr.isLoopbackAddress()
                || addr.isSiteLocalAddress() || addr.isLinkLocalAddress()) {
            return;
        }

        String name = event.getName();
        UUID uuid = event.getUniqueId();
        for (String exempt : cfg.getStringList("vpn.exempt-players")) {
            if (exempt.equalsIgnoreCase(name) || exempt.equalsIgnoreCase(uuid.toString())) {
                return;
            }
        }

        String ip = addr.getHostAddress();
        Boolean vpn = detector.check(ip);
        if (vpn == null) {
            if (!cfg.getBoolean("vpn.fail-open", true)) {
                event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                        Component.text("Die VPN-Prüfung ist fehlgeschlagen. Bitte versuche es später erneut.",
                                NamedTextColor.RED));
            }
            return;
        }

        ipLog.setVpn(ip, vpn);
        if (!vpn) {
            return;
        }

        boolean known = Bukkit.getOfflinePlayer(uuid).hasPlayedBefore();
        boolean wantKick = cfg.getString("vpn.action", "kick").equalsIgnoreCase("kick");
        boolean spareKnown = cfg.getBoolean("vpn.only-new-accounts", true) && known;
        boolean kick = wantKick && !spareKnown;

        String msg = kick
                ? name + " wurde abgewiesen (VPN/Proxy erkannt)."
                : name + " nutzt vermutlich ein VPN/Proxy.";
        plugin.getLogger().warning(msg);
        Bukkit.getScheduler().runTask(plugin, () -> Bukkit.broadcast(Msg.warn(msg), "modtools.vpn.notify"));

        if (kick) {
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                    Component.text(cfg.getString("vpn.kick-message",
                            "VPN/Proxy erkannt. Bitte schalte dein VPN aus und verbinde dich neu."),
                            NamedTextColor.RED));
        }
    }
}
