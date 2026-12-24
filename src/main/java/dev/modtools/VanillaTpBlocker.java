package dev.modtools;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;

import java.util.Locale;
import java.util.Set;

/**
 * Entfernt das Vanilla-/tp (bzw. /teleport) für Spieler:
 * Die Befehle werden blockiert und aus der Tab-Completion ausgeblendet.
 * Das Plugin-/tp (Label "tp") bleibt davon unberührt.
 */
public final class VanillaTpBlocker implements Listener {

    private static final Set<String> VANILLA = Set.of("teleport", "minecraft:tp", "minecraft:teleport");

    private final ModTools plugin;

    public VanillaTpBlocker(ModTools plugin) {
        this.plugin = plugin;
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("remove-vanilla-tp", true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!enabled()) {
            return;
        }
        String msg = event.getMessage();
        if (msg.startsWith("/")) {
            msg = msg.substring(1);
        }
        String label = msg.split(" ", 2)[0].toLowerCase(Locale.ROOT);
        if (VANILLA.contains(label)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(Msg.err("Dieser Befehl ist deaktiviert."));
        }
    }

    @EventHandler
    public void onCommandSend(PlayerCommandSendEvent event) {
        if (enabled()) {
            event.getCommands().removeAll(VANILLA);
        }
    }
}
