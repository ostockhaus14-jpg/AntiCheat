package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

public final class AutoArmorCheck extends CheckBase {
    public AutoArmorCheck(AntiCheatPlugin plugin){super(plugin,"autoarmor");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void click(InventoryClickEvent e){
        if(!(e.getWhoClicked() instanceof Player p)||!enabled(p)||networkUnstable(p)
                ||e.getSlotType()!=InventoryType.SlotType.ARMOR)return;
        var item=e.getCursor();
        if(item==null||item.getType().isAir())item=e.getCurrentItem();
        if(item==null||!isArmor(item.getType().name()))return;
        if(!p.isSprinting()&&p.getVelocity().length()<0.08
                &&plugin.serverTick()-plugin.data(p).lastAttack>plugin.num(checkName,"combat-window-ticks",8))return;
        long tick=plugin.serverTick();
        recordEquip(p);
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void interact(PlayerInteractEvent e) {
        Player p=e.getPlayer();
        if(!enabled(p)||networkUnstable(p)
                ||(e.getAction()!=Action.RIGHT_CLICK_AIR&&e.getAction()!=Action.RIGHT_CLICK_BLOCK))return;
        ItemStack item=e.getItem();
        if(item==null||!isArmor(item.getType().name()))return;
        org.bukkit.Bukkit.getScheduler().runTask(plugin,()->{
            if(p.isOnline()&&hasEquipped(p,item.getType().name()))recordEquip(p);
        });
    }

    private void recordEquip(Player p) {
        long tick=plugin.serverTick();
        State s=plugin.data(p).state("autoarmor",State::new);
        if(tick-s.firstTick>3){s.firstTick=tick;s.pieces=0;}
        s.pieces++;
        if(s.pieces>=3){
            flag(p,"three or more armor-slot changes within "+(tick-s.firstTick)+" ticks while active");
            s.pieces=0;s.firstTick=tick;
        }
    }

    private static boolean hasEquipped(Player p,String itemName) {
        for(ItemStack item:p.getInventory().getArmorContents()) {
            if(item!=null&&!item.getType().isAir()&&item.getType().name().equals(itemName))return true;
        }
        return false;
    }
    private static boolean isArmor(String name){
        return name.endsWith("_HELMET")||name.endsWith("_CHESTPLATE")
                ||name.endsWith("_LEGGINGS")||name.endsWith("_BOOTS")
                ||name.equals("TURTLE_HELMET");
    }
    private static final class State{long firstTick=-1;int pieces;}
}
