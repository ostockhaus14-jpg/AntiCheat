package dev.modtools;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** /freeze <Spieler> schaltet den Freeze um, /unfreeze <Spieler> hebt ihn auf. */
public final class FreezeCommand implements CommandExecutor, TabCompleter {

    private final FreezeManager freeze;

    public FreezeCommand(FreezeManager freeze) {
        this.freeze = freeze;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) {
            sender.sendMessage(Msg.err("Verwendung: /" + label + " <Spieler>"));
            return true;
        }

        OfflinePlayer target = MuteManager.findPlayer(args[0]);
        if (target == null) {
            sender.sendMessage(Msg.err("Spieler '" + args[0] + "' wurde nicht gefunden."));
            return true;
        }
        UUID id = target.getUniqueId();
        String name = target.getName() != null ? target.getName() : args[0];
        boolean unfreezeOnly = label.equalsIgnoreCase("unfreeze");

        // Ist der Spieler schon eingefroren, wird er aufgetaut (auch wenn er offline ist)
        if (freeze.isFrozen(id)) {
            freeze.unfreeze(id);
            sender.sendMessage(Msg.ok(name + " wurde aufgetaut."));
            Player online = target.getPlayer();
            if (online != null) {
                online.sendMessage(Msg.ok("Du wurdest aufgetaut."));
            }
            return true;
        }
        if (unfreezeOnly) {
            sender.sendMessage(Msg.err(name + " ist nicht eingefroren."));
            return true;
        }

        Player player = target.getPlayer();
        if (player == null || !VanishManager.canSee(sender, player)) {
            sender.sendMessage(Msg.err(name + " ist nicht online."));
            return true;
        }
        if (sender instanceof Player p && p.getUniqueId().equals(id)) {
            sender.sendMessage(Msg.err("Du kannst dich nicht selbst einfrieren."));
            return true;
        }
        if (player.hasPermission("modtools.freeze.exempt")) {
            sender.sendMessage(Msg.err(name + " kann nicht eingefroren werden."));
            return true;
        }

        freeze.freeze(player);
        sender.sendMessage(Msg.ok(name + " wurde eingefroren. Mit /freeze " + name + " wieder auftauen."));

        player.sendMessage(Msg.err("Du wurdest eingefroren! Bewege dich nicht und folge den Anweisungen des Teams."));
        player.sendMessage(Msg.info("Du kannst weiterhin schreiben und im Voicechat sprechen."));
        player.showTitle(Title.title(
                Component.text("Eingefroren", NamedTextColor.RED),
                Component.text("Bitte melde dich im Voicechat", NamedTextColor.GRAY)));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) {
            return List.of();
        }
        List<String> result = new ArrayList<>(Msg.online(args[0]));
        for (String n : freeze.frozenNames(args[0])) {
            if (!result.contains(n)) {
                result.add(n);
            }
        }
        return result;
    }
}
