package dev.modtools;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.net.InetSocketAddress;

public final class IpListener implements Listener {

    private final IpLog ipLog;

    public IpListener(IpLog ipLog) {
        this.ipLog = ipLog;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        InetSocketAddress addr = p.getAddress();
        if (addr == null || addr.getAddress() == null) {
            return;
        }
        ipLog.record(p.getUniqueId(), p.getName(), addr.getAddress().getHostAddress());
    }
}
