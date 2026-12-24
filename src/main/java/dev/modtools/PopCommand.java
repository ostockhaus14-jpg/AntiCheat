package dev.modtools;

import org.bukkit.Bukkit;
import org.bukkit.EntityEffect;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.List;
import java.util.UUID;

/**
 * /pop <Spieler>: Spielt die Totem-Animation ab und verbraucht ein Totem aus der Offhand,
 * sonst aus der Main Hand. Danach wird beobachtet, wie schnell der Spieler ein neues
 * Totem in die Offhand legt. Extrem schnelles Nachlegen deutet auf AutoTotem hin.
 */
public final class PopCommand implements CommandExecutor, TabCompleter {

    private final ModTools plugin;

    public PopCommand(ModTools plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) {
            sender.sendMessage(Msg.err("Verwendung: /pop <Spieler>"));
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null || !VanishManager.canSee(sender, target)) {
            sender.sendMessage(Msg.err("Spieler '" + args[0] + "' ist nicht online."));
            return true;
        }

        // Erst Offhand, dann Main Hand; ohne Totem in der Hand passiert nichts
        PlayerInventory inv = target.getInventory();
        EquipmentSlot hand;
        if (inv.getItemInOffHand().getType() == Material.TOTEM_OF_UNDYING) {
            hand = EquipmentSlot.OFF_HAND;
        } else if (inv.getItemInMainHand().getType() == Material.TOTEM_OF_UNDYING) {
            hand = EquipmentSlot.HAND;
        } else {
            sender.sendMessage(Msg.err("Dieser Spieler hat kein Totem in der Hand."));
            return true;
        }

        // Totem-Effekt für alle sichtbar
        target.playEffect(EntityEffect.TOTEM_RESURRECT);
        target.getWorld().playSound(target.getLocation(), Sound.ITEM_TOTEM_USE, SoundCategory.PLAYERS, 1f, 1f);
        target.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING,
                target.getLocation().add(0, 1, 0), 40, 0.4, 0.6, 0.4, 0.4);

        // Genau ein Totem aus dieser Hand verbrauchen, wie bei einem echten Pop
        ItemStack totem = inv.getItem(hand);
        totem.setAmount(totem.getAmount() - 1);
        inv.setItem(hand, totem);

        sender.sendMessage(Msg.ok("Totem von " + target.getName() + " gepoppt ("
                + (hand == EquipmentSlot.OFF_HAND ? "Offhand" : "Main Hand") + ")."));

        if (!inv.contains(Material.TOTEM_OF_UNDYING)) {
            sender.sendMessage(Msg.info("Kein Ersatz-Totem im Inventar: AutoTotem-Check nicht möglich."));
            return true;
        }

        startCheck(sender, target.getUniqueId(), target.getName());
        return true;
    }

    private void startCheck(CommandSender sender, UUID uuid, String name) {
        int window = Math.max(1, plugin.getConfig().getInt("pop.check-window-ticks", 40));
        int threshold = Math.max(0, plugin.getConfig().getInt("pop.autototem-threshold-ticks", 2));

        sender.sendMessage(Msg.info("Prüfe auf AutoTotem (" + (window * 50) + " ms Beobachtungszeit) ..."));

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                Player p = Bukkit.getPlayer(uuid);
                if (p == null) {
                    cancel();
                    sender.sendMessage(Msg.warn(name + " hat den Server während des Checks verlassen."));
                    return;
                }
                ticks++;

                if (p.getInventory().getItemInOffHand().getType() == Material.TOTEM_OF_UNDYING) {
                    cancel();
                    long ms = ticks * 50L;
                    String text = name + " hat nach " + ticks + " Tick(s) (~" + ms + " ms) ein Totem in der Offhand.";
                    if (ticks <= threshold) {
                        sender.sendMessage(Msg.warn("VERDACHT AUTOTOTEM: " + text));
                        plugin.getLogger().warning("AutoTotem-Verdacht: " + text + " (Prüfung durch " + sender.getName() + ")");
                    } else {
                        sender.sendMessage(Msg.ok("Unauffällig: " + text));
                    }
                    return;
                }

                if (ticks >= window) {
                    cancel();
                    sender.sendMessage(Msg.ok(name + " hat innerhalb von " + (window * 50)
                            + " ms kein Totem in die Offhand gelegt (kein AutoTotem)."));
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? Msg.online(args[0]) : List.of();
    }
}
