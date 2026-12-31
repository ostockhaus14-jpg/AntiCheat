package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

public final class AutoCrystalCheck extends CheckBase {
    public AutoCrystalCheck(AntiCheatPlugin plugin) { super(plugin, "autocrystal"); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(PlayerInteractEvent e) {
        Player p=e.getPlayer();
        if (!enabled(p) || networkUnstable(p) || e.getAction()!=Action.RIGHT_CLICK_BLOCK || e.getClickedBlock()==null) return;
        Material m=e.getClickedBlock().getType();
        if (m!=Material.OBSIDIAN && m!=Material.BEDROCK) return;
        State s=state(p); s.lastBaseTick=Bukkit.getCurrentTick(); s.base=e.getClickedBlock().getLocation();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrystalDamage(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof EnderCrystal)
                || !enabled(p) || networkUnstable(p)) return;
        State s=state(p);
        int elapsed=Bukkit.getCurrentTick()-s.lastBaseTick;
        if (s.lastBaseTick>0 && elapsed>=0 && elapsed<=plugin.num(checkName,"minimum-place-detonate-ticks",1)) {
            s.fastStreak++;
        } else s.fastStreak=Math.max(0,s.fastStreak-1);
        int required=Math.max(2,(int)plugin.num(checkName,"evidence-buffer",4));
        if (s.fastStreak>=required) {
            boolean cancel=flag(p,"repeated fast crystal place/detonate sequence ticks="+elapsed);
            if(cancel) e.setCancelled(true);
            s.fastStreak=0;
        }
        s.lastBaseTick=0;
    }
    private State state(Player p) { return plugin.data(p).state("autocrystal",State::new); }
    @EventHandler public void quit(PlayerQuitEvent e){plugin.data(e.getPlayer()).clearState("autocrystal");}
    @EventHandler public void teleport(PlayerTeleportEvent e){plugin.data(e.getPlayer()).clearState("autocrystal");}
    private static final class State { int lastBaseTick; int fastStreak; org.bukkit.Location base; }
}
