package de.anticheat;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/** Clears cached anti-cheat state on lifecycle boundaries. */
public final class StateListener implements Listener {
    private final AntiCheatPlugin plugin;
    public StateListener(AntiCheatPlugin plugin) { this.plugin = plugin; }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { plugin.remove(e.getPlayer().getUniqueId()); }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent e) {
        PlayerData data = plugin.data(e.getPlayer());
        data.clearCheckStates();
        data.hoverTicks = 0;
        data.flyExemptUntil = System.currentTimeMillis() + 1000L;
    }
}
