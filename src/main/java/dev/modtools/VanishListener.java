package dev.modtools;

import com.destroystokyo.paper.event.server.PaperServerListPingEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.server.TabCompleteEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class VanishListener implements Listener {

    private final VanishManager vanish;

    public VanishListener(VanishManager vanish) {
        this.vanish = vanish;
    }

    private boolean vanished(Object entity) {
        return entity instanceof Player p && vanish.level(p.getUniqueId()) != VanishManager.Level.NONE;
    }

    // ---- Join / Quit ----

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        VanishManager.Level l = vanish.level(p.getUniqueId());
        if (l != VanishManager.Level.NONE) {
            if (p.hasPermission(l.permission)) {
                e.joinMessage(null);
                vanish.onJoinVanished(p);
                p.sendMessage(Msg.info("Du bist weiterhin im " + l.display + "."));
            } else {
                vanish.clearSilently(p);
            }
        }
        // der Beitretende darf Vanish-Spieler ohne passendes Recht nicht sehen
        vanish.hideVanishedFrom(p);
        vanish.scheduleEnforce();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (vanished(p)) {
            e.quitMessage(null);
        }
        vanish.onQuit(p.getUniqueId());
    }

    // ---- Kein Schaden in Vanish und Supervanish ----

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamageEarly(EntityDamageEvent e) {
        protect(e);
    }

    /** Zweites Mal ganz am Ende, falls ein anderes Plugin den Abbruch aufgehoben hat. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamageLate(EntityDamageEvent e) {
        protect(e);
        if (e.getEntity() instanceof Player p && e.getCause() == EntityDamageEvent.DamageCause.FALL
                && vanish.useFallProtection(p.getUniqueId())) {
            e.setCancelled(true);
        }
    }

    private void protect(EntityDamageEvent e) {
        if (vanished(e.getEntity())) {
            e.setCancelled(true);
        }
    }

    // ---- Alles, was den Spieler verraten könnte, verhindern ----

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        if (vanished(e.getPlayer())) {
            e.deathMessage(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAdvancement(PlayerAdvancementDoneEvent e) {
        if (vanished(e.getPlayer())) {
            e.message(null);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetEvent e) {
        if (vanished(e.getTarget())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (vanished(e.getEntity())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPhysical(PlayerInteractEvent e) {
        if (e.getAction() == Action.PHYSICAL && vanished(e.getPlayer())) {
            e.setCancelled(true);
        }
    }

    // ---- Sichtbarkeit nach Ereignissen sofort wieder durchsetzen (Bug-Schutz) ----

    @EventHandler(priority = EventPriority.MONITOR)
    public void onGameMode(PlayerGameModeChangeEvent e) {
        vanish.scheduleEnforce();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        vanish.scheduleEnforce();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) {
        vanish.scheduleEnforce();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTeleport(PlayerTeleportEvent e) {
        vanish.scheduleEnforce();
    }

    // ---- Tab-Vervollständigung: versteckte Namen nicht vorschlagen ----

    @EventHandler
    public void onTab(TabCompleteEvent e) {
        if (!(e.getSender() instanceof Player viewer)) {
            return;
        }
        Set<String> hidden = new HashSet<>();
        for (Player t : Bukkit.getOnlinePlayers()) {
            if (!t.equals(viewer) && !vanish.shouldSee(viewer, t)) {
                hidden.add(t.getName().toLowerCase(Locale.ROOT));
            }
        }
        if (hidden.isEmpty()) {
            return;
        }
        List<String> filtered = new ArrayList<>(e.getCompletions());
        filtered.removeIf(c -> hidden.contains(c.toLowerCase(Locale.ROOT)));
        e.setCompletions(filtered);
    }

    // ---- Serverliste: Spielerzahl und Namen ohne Vanish-Spieler ----

    @EventHandler
    public void onPing(PaperServerListPingEvent e) {
        Set<UUID> hidden = vanish.onlineVanishedIds();
        if (hidden.isEmpty()) {
            return;
        }
        e.setNumPlayers(Math.max(0, e.getNumPlayers() - hidden.size()));
        e.getListedPlayers().removeIf(info -> hidden.contains(info.id()));
    }
}
