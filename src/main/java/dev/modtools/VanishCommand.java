package dev.modtools;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** /vanish und /supervanish (je ein Toggle für die jeweilige Stufe). */
public final class VanishCommand implements CommandExecutor {

    private final VanishManager vanish;
    private final VanishManager.Level level;

    public VanishCommand(VanishManager vanish, VanishManager.Level level) {
        this.vanish = vanish;
        this.level = level;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Msg.err("Dieser Befehl ist nur für Spieler."));
            return true;
        }

        VanishManager.Level current = vanish.level(p.getUniqueId());

        if (current == VanishManager.Level.NONE) {
            vanish.set(p, level);
            p.sendMessage(Msg.ok("Du bist nun im " + level.display + "."));
        } else if (current == level) {
            vanish.set(p, VanishManager.Level.NONE);
            p.sendMessage(Msg.ok("Du bist nun nicht mehr im " + level.display + "."));
        } else {
            p.sendMessage(Msg.err("Du bist im " + current.display + ". Beende ihn zuerst mit /" + current.command + "."));
        }
        return true;
    }
}
