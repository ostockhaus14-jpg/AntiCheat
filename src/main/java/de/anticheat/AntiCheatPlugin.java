package de.anticheat;

import de.anticheat.checks.AimAssistCheck;
import de.anticheat.checks.AutoClickerCheck;
import de.anticheat.checks.InputMacroCheck;
import de.anticheat.checks.MacroMovementCheck;
import de.anticheat.checks.CriticalsCheck;
import de.anticheat.checks.FastPlaceCheck;
import de.anticheat.checks.InventoryMoveCheck;
import de.anticheat.checks.JesusCheck;
import de.anticheat.checks.KillAuraCheck;
import de.anticheat.checks.SpiderCheck;
import de.anticheat.checks.TimerCheck;
import de.anticheat.checks.NoFallCheck;
import de.anticheat.checks.ReachCheck;
import de.anticheat.checks.ScaffoldCheck;
import de.anticheat.checks.SpeedCheck;
import de.anticheat.checks.VelocityCheck;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** AntiCheat-Teil; die Plugin-Hauptklasse (ModTools) erbt davon. */
public abstract class AntiCheatPlugin extends JavaPlugin {

    private final Map<UUID, PlayerData> data = new ConcurrentHashMap<>();
    private ViolationManager violations;
    private long lastTick;
    private long lastStall;

    protected void enableAntiCheat() {
        // Merge newly shipped defaults into existing server configs without
        // overwriting values that an administrator has already customized.
        getConfig().options().copyDefaults(true);
        saveConfig();

        violations = new ViolationManager(this);
        violations.start();

        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new StateListener(this), this);
        pm.registerEvents(new CombatListener(this), this);

        pm.registerEvents(new AutoTotemListener(this), this);

        // Modular behavioral checks. Each class shares the ViolationManager pipeline.
        pm.registerEvents(new ReachCheck(this), this);
        pm.registerEvents(new KillAuraCheck(this), this);
        pm.registerEvents(new NoFallCheck(this), this);
        SpeedCheck speed = new SpeedCheck(this);
        pm.registerEvents(speed, this);
        Bukkit.getScheduler().runTaskTimer(this, (Runnable) speed, 1L, 1L);
        pm.registerEvents(new ScaffoldCheck(this), this);
        pm.registerEvents(new VelocityCheck(this), this);
        pm.registerEvents(new AutoClickerCheck(this), this);
        pm.registerEvents(new SpiderCheck(this), this);
        pm.registerEvents(new JesusCheck(this), this);
        pm.registerEvents(new FastPlaceCheck(this), this);
        pm.registerEvents(new CriticalsCheck(this), this);
        pm.registerEvents(new TimerCheck(this), this);
        pm.registerEvents(new InventoryMoveCheck(this), this);
        pm.registerEvents(new AimAssistCheck(this), this);
        pm.registerEvents(new MacroMovementCheck(this), this);
        pm.registerEvents(new InputMacroCheck(this), this);

        FlyCheck fly = new FlyCheck(this);
        pm.registerEvents(fly, this);
        Bukkit.getScheduler().runTaskTimer(this, fly, 1L, 1L);

        PluginCommand cmd = getCommand("anticheat");
        if (cmd != null) {
            AcCommand handler = new AcCommand(this);
            cmd.setExecutor(handler);
            cmd.setTabCompleter(handler);
        }

        // Server-Lag erkennen (fuer das AutoTotem-Zeitfenster)
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            long n = System.currentTimeMillis();
            if (lastTick != 0 && n - lastTick > 100) lastStall = n;
            lastTick = n;
        }, 1L, 1L);

        getLogger().info("AntiCheat aktiviert.");
    }

    protected void disableAntiCheat() {
        if (violations != null) violations.stop();
    }

    /** Name fuer Meldungen ans Team (bei /nick der echte Name). */
    public String nameOf(Player p) {
        return p.getName();
    }

    /**
     * Checks the explicit GlowAC bypass nodes.
     * OP status alone does not grant either node; the legacy typo remains supported.
     */
    public boolean isBypassed(Player player) {
        return player.hasPermission("glowac.bypass") || player.hasPermission("glowac.imune");
    }

    public PlayerData data(Player p) {
        return data.computeIfAbsent(p.getUniqueId(), PlayerData::new);
    }

    public void remove(UUID id) {
        data.remove(id);
    }

    public Collection<PlayerData> all() {
        return data.values();
    }

    public ViolationManager violations() {
        return violations;
    }

    public boolean enabled(String check) {
        return getConfig().getBoolean("checks." + check + ".enabled", true);
    }

    public double num(String check, String key, double def) {
        return getConfig().getDouble("checks." + check + "." + key, def);
    }

    /** Optional extension hook for passive client metadata shown by /ac info. */
    public List<String> clientInfoLines(Player player) {
        return List.of("&7ModDetector-Informationen sind nicht verfuegbar.");
    }

    public long lastStall() {
        return lastStall;
    }

    public void reload() {
        violations.stop();
        reloadConfig();
        // Keep older config.yml files forward-compatible while preserving all
        // existing administrator values.
        getConfig().options().copyDefaults(true);
        saveConfig();
        violations.start();
    }
}
