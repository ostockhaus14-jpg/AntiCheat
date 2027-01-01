package de.anticheat;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.event.block.Action;

/** Clears cached anti-cheat state and marks legitimate external impulses. */
public final class StateListener implements Listener {
    private final AntiCheatPlugin plugin;
    public StateListener(AntiCheatPlugin plugin) { this.plugin = plugin; }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { plugin.remove(e.getPlayer().getUniqueId()); }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent e) {
        PlayerData data = plugin.data(e.getPlayer());
        data.clearAllTransient();
        data.lastTeleportTick = plugin.serverTick();
        data.hoverTicks = 0;
        data.flyExemptUntil = System.currentTimeMillis() + 1000L;
        data.impulseExemptUntilTick = plugin.serverTick() + 20;
    }

    @EventHandler
    public void onVelocity(PlayerVelocityEvent e) {
        PlayerData data=plugin.data(e.getPlayer());
        data.impulseExemptUntilTick=Math.max(data.impulseExemptUntilTick,plugin.serverTick()+10);
    }

    @EventHandler
    public void onSpecialItem(PlayerInteractEvent e) {
        Player p=e.getPlayer();
        if(e.getAction()!=Action.RIGHT_CLICK_AIR&&e.getAction()!=Action.RIGHT_CLICK_BLOCK)return;
        var item=e.getItem();
        if(item==null)return;
        Material type=item.getType();
        if(type==Material.WIND_CHARGE) {
            plugin.data(p).impulseExemptUntilTick=plugin.serverTick()+25;
        } else if(type==Material.TRIDENT&&item.getEnchantments().keySet().stream()
                .anyMatch(enchantment->enchantment.getKey().getKey().equals("riptide"))) {
            plugin.data(p).impulseExemptUntilTick=plugin.serverTick()+40;
        }
    }

    @EventHandler
    public void onMaceCombat(EntityDamageByEntityEvent e) {
        if(e.getDamager() instanceof Player p
                &&p.getInventory().getItemInMainHand().getType()==Material.MACE) {
            plugin.data(p).impulseExemptUntilTick=Math.max(plugin.data(p).impulseExemptUntilTick,
                    plugin.serverTick()+8);
            if(e.getEntity() instanceof Player victim) {
                PlayerData targetData=plugin.data(victim);
                targetData.impulseExemptUntilTick=Math.max(targetData.impulseExemptUntilTick,
                        plugin.serverTick()+8);
            }
        }
    }
}
