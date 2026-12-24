package de.anticheat;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/** Raeumt Spielerdaten beim Verlassen auf. */
public final class StateListener implements Listener {

    private final AntiCheatPlugin plugin;

    public StateListener(AntiCheatPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.remove(e.getPlayer().getUniqueId());
    }
}
