package de.anticheat;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class AcCommand implements TabExecutor {

    private static final String PREFIX = "&e[GlowAC] &7";
    private static final String ADMIN_PERMISSION = "anticheat.admin";
    private static final List<CheckEntry> CHECKS = List.of(
            new CheckEntry("autototem", "AutoTotem", List.of("auto-totem")),
            new CheckEntry("stunslam", "StunSlam", List.of("stun-slam")),
            new CheckEntry("fly", "Fly", List.of()),
            new CheckEntry("reach", "Reach", List.of()),
            new CheckEntry("killaura", "KillAura", List.of("kill-aura")),
            new CheckEntry("nofall", "NoFall", List.of("no-fall")),
            new CheckEntry("speed", "Speed", List.of()),
            new CheckEntry("scaffold", "Scaffold", List.of()),
            new CheckEntry("velocity", "Velocity", List.of()),
            new CheckEntry("autoclicker", "Autoclicker", List.of("auto-clicker")),
            new CheckEntry("spider", "Spider", List.of()),
            new CheckEntry("jesus", "Jesus", List.of("waterwalk", "water-walk")),
            new CheckEntry("fastplace", "FastPlace", List.of("fast-place")),
            new CheckEntry("criticals", "Criticals", List.of("critical")),
            new CheckEntry("timer", "Timer", List.of()),
            new CheckEntry("inventorymove", "InventoryMove", List.of("inventory-move")),
            new CheckEntry("aimassist", "AimAssist", List.of("aim-assist")),
            new CheckEntry("macromovement", "RoboticMovement",
                    List.of("roboticmovement", "robotic-movement", "macro-movement")),
            new CheckEntry("inputmacro", "InputMacro", List.of("input-macro")),
            new CheckEntry("autocrystal", "AutoCrystal", List.of("crystalaura", "crystal-aura")),
            new CheckEntry("anchoraura", "AnchorAura", List.of("autoanchor", "auto-anchor")),
            new CheckEntry("autoconsume", "AutoConsume", List.of("autosoup", "autopot", "fastconsume")),
            new CheckEntry("noslowdown", "NoSlowdown", List.of("no-slowdown")),
            new CheckEntry("noweb", "NoWeb", List.of("no-web")),
            new CheckEntry("airstrafe", "AirStrafe", List.of("strafe", "air-strafe")),
            new CheckEntry("boatfly", "BoatFly", List.of("entityfly", "entity-fly")),
            new CheckEntry("keepsprint", "KeepSprint", List.of("wtap-bot", "keep-sprint")),
            new CheckEntry("fastbow", "FastBow", List.of("shield-bypass")),
            new CheckEntry("ghosthand", "GhostHand", List.of("through-wall", "throughwall")),
            new CheckEntry("aimsnap", "AimSnap", List.of("aim-snap")),
            new CheckEntry("killauraangle", "KillAuraAngle", List.of("killaura-angle")),
            new CheckEntry("killauramulti", "KillAuraMulti", List.of("multiaura", "switchaura")),
            new CheckEntry("backtrack", "Backtrack", List.of()),
            new CheckEntry("autoshield", "AutoShield", List.of("auto-shield")),
            new CheckEntry("elytrafly", "ElytraFly", List.of("elytra-fly")),
            new CheckEntry("step", "Step", List.of("highstep")),
            new CheckEntry("fastladder", "FastLadder", List.of("fast-climb")),
            new CheckEntry("omnisprint", "OmniSprint", List.of("omni-sprint")),
            new CheckEntry("phase", "Phase", List.of("vclip")),
            new CheckEntry("blink", "Blink", List.of()),
            new CheckEntry("highjump", "HighJump", List.of("high-jump")),
            new CheckEntry("jesuslava", "JesusLava", List.of("lavawalk")),
            new CheckEntry("scaffoldangle", "ScaffoldAngle", List.of("scaffold-angle")),
            new CheckEntry("scaffoldrhythm", "ScaffoldRhythm", List.of("sprintbridge")),
            new CheckEntry("nuker", "Nuker", List.of()),
            new CheckEntry("autoarmor", "AutoArmor", List.of("auto-armor")),
            new CheckEntry("autotool", "AutoTool", List.of("auto-tool")),
            new CheckEntry("roboticmovement", "RoboticMovement V2", List.of("robotic-movement-v2")),
            new CheckEntry("badpackets", "BadPackets", List.of("bad-packets"))
    );

    private final AntiCheatPlugin plugin;

    public AcCommand(AntiCheatPlugin plugin) {
        this.plugin = plugin;
    }

    private static void msg(CommandSender sender, String text) {
        sender.sendMessage(LegacyComponentSerializer.legacyAmpersand().deserialize(PREFIX + text));
    }

    private static void help(CommandSender sender) {
        msg(sender, "&e/ac alerts &8- &7Alerts an/aus");
        msg(sender, "&e/ac checks &8- &7Alle registrierten Checks anzeigen");
        msg(sender, "&e/ac toggle <Check> &8- &7Check aktivieren/deaktivieren");
        msg(sender, "&e/ac setvl <Check> <Wert> &8- &7Max-VL setzen");
        msg(sender, "&e/ac info <Spieler> &8- &7VL, Ping und Client-Infos anzeigen");
        msg(sender, "&e/ac reset <Spieler> &8- &7Violations zuruecksetzen");
        msg(sender, "&e/ac reload &8- &7Config neu laden");
    }

    private static boolean requireAdmin(CommandSender sender) {
        if (sender.hasPermission(ADMIN_PERMISSION)) {
            return true;
        }
        msg(sender, "&cKeine Berechtigung. Benoetigt: " + ADMIN_PERMISSION);
        return false;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            help(sender);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "alerts" -> {
                // Keep the existing alerts toggle behavior intact.
                if (!(sender instanceof Player player)) {
                    msg(sender, "&cNur fuer Spieler.");
                    return true;
                }
                PlayerData data = plugin.data(player);
                data.alerts = !data.alerts;
                msg(sender, data.alerts ? "&aAlerts aktiviert." : "&cAlerts deaktiviert.");
            }
            case "checks" -> {
                if (!requireAdmin(sender)) return true;
                listChecks(sender);
            }
            case "toggle" -> {
                if (!requireAdmin(sender)) return true;
                if (args.length < 2) {
                    msg(sender, "&cNutzung: /anticheat toggle <Check>");
                    return true;
                }

                CheckEntry check = findCheck(args[1]);
                if (check == null) {
                    msg(sender, "&cUnbekannter Check. Nutze /anticheat checks.");
                    return true;
                }

                boolean enabled = !plugin.getConfig().getBoolean(
                        "checks." + check.configKey + ".enabled", true);
                plugin.getConfig().set("checks." + check.configKey + ".enabled", enabled);
                plugin.saveConfig();

                msg(sender, "&f" + check.displayName + " ist jetzt "
                        + (enabled ? "&aaktiviert" : "&cdeaktiviert") + "&f. Config gespeichert.");
            }
            case "setvl" -> {
                if (!requireAdmin(sender)) return true;
                if (args.length < 3) {
                    msg(sender, "&cNutzung: /anticheat setvl <Check> <Wert>");
                    return true;
                }

                CheckEntry check = findCheck(args[1]);
                if (check == null) {
                    msg(sender, "&cUnbekannter Check. Nutze /anticheat checks.");
                    return true;
                }

                double amount;
                try {
                    amount = Double.parseDouble(args[2]);
                } catch (NumberFormatException exception) {
                    msg(sender, "&cDer VL-Schwellenwert muss eine Zahl sein.");
                    return true;
                }

                if (!Double.isFinite(amount) || amount <= 0.0 || amount > 100_000.0) {
                    msg(sender, "&cErlaubter Bereich: groesser als 0 bis maximal 100000.");
                    return true;
                }

                plugin.getConfig().set("checks." + check.configKey + ".max-vl", amount);
                plugin.saveConfig();
                msg(sender, "&aMax-VL fuer &f" + check.displayName + " &aauf &e"
                        + String.format(Locale.ROOT, "%.2f", amount) + " &agesetzt.");
            }
            case "info" -> {
                if (!requireAdmin(sender)) return true;
                if (args.length < 2) {
                    msg(sender, "&cNutzung: /anticheat info <Spieler>");
                    return true;
                }

                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    msg(sender, "&cSpieler nicht gefunden oder nicht online.");
                    return true;
                }
                showPlayerInfo(sender, target);
            }
            case "reset" -> {
                if (!requireAdmin(sender)) return true;
                if (args.length < 2) {
                    msg(sender, "&cNutzung: /anticheat reset <Spieler>");
                    return true;
                }

                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    msg(sender, "&cSpieler nicht gefunden.");
                    return true;
                }

                PlayerData data = plugin.data(target);
                data.vl.clear();
                plugin.violations().resetCounts(target);
                msg(sender, "&aViolations von " + target.getName() + " zurueckgesetzt.");
            }
            case "reload" -> {
                if (!requireAdmin(sender)) return true;
                plugin.reload();
                msg(sender, "&aConfig neu geladen. Check-Status und Schwellenwerte sind aktualisiert.");
            }
            default -> help(sender);
        }
        return true;
    }

    private void listChecks(CommandSender sender) {
        msg(sender, "&fRegistrierte Checks (&e" + CHECKS.size() + "&f):");
        for (CheckEntry check : CHECKS) {
            boolean enabled = plugin.getConfig().getBoolean("checks." + check.configKey + ".enabled", true);
            double maxVl = plugin.getConfig().getDouble("checks." + check.configKey + ".max-vl", 20.0);
            String status = enabled ? "&aENABLED" : "&cDISABLED";
            msg(sender, "&8- &f" + check.displayName + " &8» " + status
                    + " &8| &7Max VL: &e" + String.format(Locale.ROOT, "%.2f", maxVl));
        }
    }

    private void showPlayerInfo(CommandSender sender, Player target) {
        msg(sender, "&fSpieler: &e" + target.getName()
                + " &8| &fPing: &e" + Math.max(0, target.getPing()) + " ms");

        Map<String, Double> levels = plugin.data(target).vl;
        msg(sender, "&fViolation Levels:");
        for (CheckEntry check : CHECKS) {
            double vl = levels.getOrDefault(check.configKey, 0.0);
            msg(sender, "&8- &f" + check.displayName + "&7: &e"
                    + String.format(Locale.ROOT, "%.1f", vl));
        }

        msg(sender, "&fPassive Client-/ModDetector-Daten:");
        for (String line : plugin.clientInfoLines(target)) {
            msg(sender, line);
        }
    }

    private static CheckEntry findCheck(String input) {
        String normalized = normalize(input);
        for (CheckEntry check : CHECKS) {
            if (normalize(check.configKey).equals(normalized)
                    || normalize(check.displayName).equals(normalized)) {
                return check;
            }
            for (String alias : check.aliases) {
                if (normalize(alias).equals(normalized)) {
                    return check;
                }
            }
        }
        return null;
    }

    private static String normalize(String value) {
        return value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        boolean admin = sender.hasPermission(ADMIN_PERMISSION);

        if (args.length == 1) {
            List<String> root = admin
                    ? List.of("alerts", "checks", "toggle", "setvl", "info", "reset", "reload")
                    : List.of("alerts");
            for (String option : root) {
                if (option.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    out.add(option);
                }
            }
        } else if (args.length == 2 && admin) {
            if (args[0].equalsIgnoreCase("toggle") || args[0].equalsIgnoreCase("setvl")) {
                for (CheckEntry check : CHECKS) {
                    if (check.displayName.toLowerCase(Locale.ROOT)
                            .startsWith(args[1].toLowerCase(Locale.ROOT))) {
                        out.add(check.displayName);
                    }
                }
            } else if (args[0].equalsIgnoreCase("info") || args[0].equalsIgnoreCase("reset")) {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    if (player.getName().toLowerCase(Locale.ROOT)
                            .startsWith(args[1].toLowerCase(Locale.ROOT))) {
                        out.add(player.getName());
                    }
                }
            }
        } else if (args.length == 3 && admin && args[0].equalsIgnoreCase("setvl")) {
            for (String value : List.of("5", "8", "10", "15", "20", "25", "30")) {
                if (value.startsWith(args[2])) {
                    out.add(value);
                }
            }
        }
        return out;
    }

    private record CheckEntry(String configKey, String displayName, List<String> aliases) {
    }
}
