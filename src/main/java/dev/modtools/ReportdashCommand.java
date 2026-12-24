package dev.modtools;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** /reportdash öffnet das Report-Dashboard. */
public final class ReportdashCommand implements CommandExecutor {

    private final ReportGui gui;

    public ReportdashCommand(ReportGui gui) {
        this.gui = gui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Msg.err("Dieser Befehl ist nur für Spieler."));
            return true;
        }
        gui.openOverview(p, 0);
        return true;
    }
}
