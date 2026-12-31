package dev.modtools;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import de.anticheat.AntiCheatPlugin;

import java.util.List;
import java.util.Map;

public final class ModTools extends AntiCheatPlugin {

    private MuteManager muteManager;
    private BanManager banManager;
    private IpLog ipLog;
    private FreezeManager freezeManager;
    private NickManager nickManager;
    private VanishManager vanishManager;
    private ReportManager reportManager;
    private ModDetectorManager modDetectorManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        muteManager = new MuteManager(this);
        muteManager.load();

        banManager = new BanManager(this);
        banManager.load();

        ipLog = new IpLog(this);
        ipLog.load();

        freezeManager = new FreezeManager(this);
        freezeManager.load();

        nickManager = new NickManager(this);
        nickManager.load();

        vanishManager = new VanishManager(this);
        vanishManager.load();

        reportManager = new ReportManager(this);
        reportManager.load();
        ReportGui reportGui = new ReportGui(this, reportManager);

        register("pop", new PopCommand(this));
        register("tp", new TeleportCommand(false));
        register("tphere", new TeleportCommand(true));
        register("mute", new MuteCommand(muteManager));
        register("unmute", new UnmuteCommand(muteManager));
        register("ban", new BanCommand(this, banManager));
        register("unban", new UnbanCommand(banManager));
        register("masban", new MasbanCommand(this, banManager, ipLog));
        register("editban", new EditbanCommand(banManager));
        register("userinfo", new UserinfoCommand(muteManager, banManager, ipLog));
        register("freeze", new FreezeCommand(freezeManager));
        register("admin", new AdminCommand(this));
        register("nick", new NickCommand(nickManager));
        register("vanish", new VanishCommand(vanishManager, VanishManager.Level.VANISH));
        register("supervanish", new VanishCommand(vanishManager, VanishManager.Level.SUPER));
        register("report", new ReportCommand(this, reportManager));
        register("reportdash", new ReportdashCommand(reportGui));

        modDetectorManager = new ModDetectorManager(this);
        modDetectorManager.start();
        register("moddetector", new ModDetectorCommand(modDetectorManager));

        getServer().getPluginManager().registerEvents(new MuteListener(this, muteManager), this);
        getServer().getPluginManager().registerEvents(new BanListener(banManager), this);
        getServer().getPluginManager().registerEvents(new VpnListener(this, new VpnDetector(this), ipLog), this);
        getServer().getPluginManager().registerEvents(new IpListener(ipLog), this);
        getServer().getPluginManager().registerEvents(new FreezeListener(this, freezeManager), this);
        freezeManager.start();
        getServer().getPluginManager().registerEvents(new NickListener(this, nickManager), this);
        getServer().getPluginManager().registerEvents(new VanishListener(vanishManager), this);
        vanishManager.start();
        getServer().getPluginManager().registerEvents(reportGui, this);
        getServer().getPluginManager().registerEvents(new VanillaTpBlocker(this), this);

        enableAntiCheat();

        // Simple Voice Chat: gemutete Spieler können nicht mehr sprechen
        if (getServer().getPluginManager().getPlugin("voicechat") != null) {
            try {
                VoicechatIntegration.register(this, muteManager);
                getLogger().info("Simple Voice Chat gefunden: Mute sperrt auch das Sprechen.");
            } catch (Throwable t) {
                getLogger().warning("Voicechat-Anbindung fehlgeschlagen: " + t);
            }
        } else {
            getLogger().info("Simple Voice Chat nicht gefunden: Mute gilt nur für den Chat.");
        }

        // Erst nach dem kompletten Serverstart, damit alle Befehle registriert sind
        getServer().getScheduler().runTask(this, this::removeVanillaTp);

        getLogger().info("ModTools aktiviert.");
    }

    @Override
    public void onDisable() {
        if (modDetectorManager != null) {
            modDetectorManager.stop();
        }
        disableAntiCheat();
        if (muteManager != null) {
            muteManager.save();
        }
        if (banManager != null) {
            banManager.save();
        }
        if (ipLog != null) {
            ipLog.save();
        }
        if (freezeManager != null) {
            freezeManager.save();
        }
        if (nickManager != null) {
            nickManager.save();
        }
        if (vanishManager != null) {
            vanishManager.save();
        }
        if (reportManager != null) {
            reportManager.save();
        }
    }

    @Override
    public List<String> clientInfoLines(Player player) {
        return modDetectorManager != null
                ? modDetectorManager.infoLines(player)
                : List.of("&7ModDetector wurde noch nicht gestartet.");
    }

    @Override
    public String nameOf(Player p) {
        return nickManager != null ? nickManager.realName(p) : p.getName();
    }

    /** Entfernt das Vanilla-/tp und /teleport aus der Command-Map. */
    private void removeVanillaTp() {
        if (!getConfig().getBoolean("remove-vanilla-tp", true)) {
            return;
        }
        Map<String, Command> known = getServer().getCommandMap().getKnownCommands();
        for (String key : List.of("minecraft:tp", "minecraft:teleport", "teleport")) {
            Command c = known.get(key);
            if (c != null && !(c instanceof PluginCommand)) {
                known.remove(key);
            }
        }
        // Sicherstellen, dass "tp" auf unseren Befehl zeigt
        PluginCommand ours = getCommand("tp");
        Command current = known.get("tp");
        if (ours != null && !(current instanceof PluginCommand)) {
            known.put("tp", ours);
        }
        getServer().getOnlinePlayers().forEach(Player::updateCommands);
    }

    private void register(String name, CommandExecutor executor) {
        PluginCommand cmd = getCommand(name);
        if (cmd == null) {
            getLogger().severe("Befehl '" + name + "' fehlt in der plugin.yml!");
            return;
        }
        cmd.setExecutor(executor);
        if (executor instanceof TabCompleter tc) {
            cmd.setTabCompleter(tc);
        }
    }
}
