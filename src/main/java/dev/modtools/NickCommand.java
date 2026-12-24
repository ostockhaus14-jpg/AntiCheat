package dev.modtools;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

/** /nick schaltet den Nick um, /nick neu würfelt einen neuen Namen. */
public final class NickCommand implements CommandExecutor, TabCompleter {

    private final NickManager nicks;

    public NickCommand(NickManager nicks) {
        this.nicks = nicks;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Msg.err("Dieser Befehl ist nur für Spieler."));
            return true;
        }

        boolean nicked = nicks.isNicked(p.getUniqueId());
        // Wer genickt ist, darf immer zurueck - auch wenn "member" das Recht nicht hat
        if (!nicked && !p.hasPermission("modtools.nick")) {
            p.sendMessage(Msg.err("Keine Berechtigung."));
            return true;
        }
        boolean reroll = nicked && args.length == 1 && args[0].equalsIgnoreCase("neu");

        // Nick ausschalten
        if (nicked && !reroll) {
            String real = nicks.realName(p);
            boolean restored = nicks.disable(p);
            p.sendMessage(restored
                    ? Msg.ok("Nick deaktiviert. Du bist wieder " + real + ".")
                    : Msg.warn("Nick deaktiviert. Verbinde dich neu, damit dein echter Name überall erscheint."));
            return true;
        }

        // Nick einschalten bzw. neu würfeln
        p.sendMessage(Msg.info("Suche einen Namen ..."));
        boolean started = nicks.assignNew(p, data -> {
            if (data == null) {
                p.sendMessage(Msg.err("Es wurde kein passender, vergebener Name gefunden. Versuche es gleich noch einmal."));
                return;
            }
            p.sendMessage(Msg.ok("Du bist jetzt " + data.name() + " (echter Name: " + nicks.realName(p)
                    + "). Mit /nick schaltest du den Nick aus, mit /nick neu bekommst du einen anderen."));
        });
        if (!started) {
            p.sendMessage(Msg.err("Die Namenssuche läuft bereits."));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && sender instanceof Player p && nicks.isNicked(p.getUniqueId())
                && "neu".startsWith(args[0].toLowerCase())) {
            return List.of("neu");
        }
        return List.of();
    }
}
