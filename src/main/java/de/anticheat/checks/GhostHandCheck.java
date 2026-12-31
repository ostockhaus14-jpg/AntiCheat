package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

public final class GhostHandCheck extends CheckBase {
    public GhostHandCheck(AntiCheatPlugin plugin){super(plugin,"ghosthand");}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void interact(PlayerInteractEvent e){
        Player p=e.getPlayer();Block target=e.getClickedBlock();
        if(!enabled(p)||networkUnstable(p)||target==null||(e.getAction()!=Action.RIGHT_CLICK_BLOCK&&e.getAction()!=Action.LEFT_CLICK_BLOCK))return;
        if(!isSensitiveTarget(target.getType()))return;
        Vector eye=p.getEyeLocation().toVector(),to=target.getLocation().add(0.5,0.5,0.5).toVector().subtract(eye);
        double distance=to.length();if(distance<0.01)return;
        RayTraceResult hit=p.getWorld().rayTraceBlocks(p.getEyeLocation(),to.normalize(),distance,FluidCollisionMode.NEVER,true);
        if(hit==null||hit.getHitBlock()==null||hit.getHitBlock().equals(target))return;
        Material obstruction=hit.getHitBlock().getType();
        if(isPassableOrPartial(obstruction))return;
        boolean cancel=flag(p,"interacted with "+target.getType()+" through "+obstruction);
        if(cancel)e.setCancelled(true);
    }
    private static boolean isSensitiveTarget(Material m){return m.name().contains("CHEST")||m==Material.BARREL||m.name().contains("SHULKER_BOX")||m==Material.HOPPER||m.name().contains("FURNACE")||m.name().contains("BUTTON")||m.name().contains("LEVER");}
    private static boolean isPassableOrPartial(Material m){String n=m.name();return m.isAir()||n.contains("SLAB")||n.contains("STAIRS")||n.contains("DOOR")||n.contains("TRAPDOOR")||n.contains("FENCE")||n.contains("PANE")||n.contains("CARPET")||n.contains("SIGN")||n.contains("PRESSURE_PLATE")||n.contains("BUTTON")||n.contains("LEVER")||n.contains("GLASS_PANE");}
    @EventHandler public void quit(PlayerQuitEvent e){plugin.data(e.getPlayer()).clearState("ghosthand");}
    @EventHandler public void teleport(PlayerTeleportEvent e){plugin.data(e.getPlayer()).clearState("ghosthand");}
}
