package de.anticheat.checks;

import de.anticheat.AntiCheatPlugin;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.potion.PotionEffectType;

public final class HighJumpCheck extends CheckBase {
    public HighJumpCheck(AntiCheatPlugin plugin){super(plugin,"highjump");}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void move(PlayerMoveEvent e){
        Player p=e.getPlayer();
        if(e.getTo()==null||!enabled(p)||networkUnstable(p)||MovementCheckUtil.exempt(p,plugin)
                ||MovementCheckUtil.jumpBoost(p)||p.hasPotionEffect(PotionEffectType.LEVITATION))return;
        State s=plugin.data(p).state("highjump",State::new);
        double dy=e.getTo().getY()-e.getFrom().getY();
        boolean groundedAtStart=e.getFrom().clone().subtract(0,0.06,0).getBlock().getType().isSolid();
        if(!s.jumping&&groundedAtStart&&dy>0.15){
            s.takeoffY=e.getFrom().getY();s.peakY=e.getTo().getY();s.jumping=true;
            return;
        }
        if(!s.jumping)return;
        s.peakY=Math.max(s.peakY,e.getTo().getY());
        if(e.getTo().getY()<=s.takeoffY+0.05&&p.isOnGround()){
            double height=s.peakY-s.takeoffY;
            Material below=e.getFrom().clone().subtract(0,0.1,0).getBlock().getType();
            boolean special=below==Material.SLIME_BLOCK||below==Material.HONEY_BLOCK
                    ||below==Material.WATER||below==Material.BUBBLE_COLUMN;
            if(!special&&height>plugin.num(checkName,"max-vanilla-jump-height",1.48)){
                if(++s.evidence>=Math.max(2,(int)plugin.num(checkName,"buffer",3))){
                    flag(p,"jump apex height="+String.format(java.util.Locale.ROOT,"%.3f",height));
                    s.evidence=0;
                }
            }else s.evidence=Math.max(0,s.evidence-1);
            s.jumping=false;
        }
    }
    private static final class State{boolean jumping;double takeoffY,peakY;int evidence;}
}
