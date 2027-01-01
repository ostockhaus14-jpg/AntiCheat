package de.anticheat;

import com.github.retrooper.packetevents.PacketEvents;
import de.anticheat.checks.*;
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

public abstract class AntiCheatPlugin extends JavaPlugin {
    private final Map<UUID, PlayerData> data = new ConcurrentHashMap<>();
    private ViolationManager violations;
    private PacketTelemetryListener packetTelemetryListener;
    private BedrockSupport bedrockSupport;
    private volatile long serverTick;
    private long lastTick;
    private long lastStall;

    protected void enableAntiCheat() {
        if (getServer().getPluginManager().getPlugin("packetevents") == null) {
            throw new IllegalStateException("PacketEvents is required. Install PacketEvents 2.15.1 before GlowAC.");
        }
        getConfig().options().copyDefaults(true);
        saveConfig();
        violations = new ViolationManager(this);
        violations.start();

        packetTelemetryListener = new PacketTelemetryListener(this);
        PacketEvents.getAPI().getEventManager().registerListener(packetTelemetryListener);

        PluginManager pm = getServer().getPluginManager();
        bedrockSupport = new BedrockSupport(this);
        pm.registerEvents(bedrockSupport, this);
        pm.registerEvents(new StateListener(this), this);
        pm.registerEvents(new CombatListener(this), this);
        pm.registerEvents(new AutoTotemListener(this), this);

        pm.registerEvents(new ReachCheck(this), this);
        pm.registerEvents(new KillAuraCheck(this), this);
        pm.registerEvents(new NoFallCheck(this), this);
        SpeedCheck speed = new SpeedCheck(this);
        pm.registerEvents(speed, this);
        Bukkit.getScheduler().runTaskTimer(this, speed, 1L, 1L);
        pm.registerEvents(new ScaffoldCheck(this), this);
        pm.registerEvents(new VelocityCheck(this), this);
        pm.registerEvents(new AutoClickerCheck(this), this);
        pm.registerEvents(new SpiderCheck(this), this);
        pm.registerEvents(new JesusCheck(this), this);
        pm.registerEvents(new FastPlaceCheck(this), this);
        pm.registerEvents(new CriticalsCheck(this), this);
        TimerCheck timer = new TimerCheck(this);
        pm.registerEvents(timer, this);
        Bukkit.getScheduler().runTaskTimer(this, timer, 1L, 1L);
        pm.registerEvents(new InventoryMoveCheck(this), this);
        pm.registerEvents(new AimAssistCheck(this), this);
        pm.registerEvents(new MacroMovementCheck(this), this);
        pm.registerEvents(new InputMacroCheck(this), this);

        // GlowAC 1.8 behavioral checks retained.
        pm.registerEvents(new AutoCrystalCheck(this), this);
        pm.registerEvents(new AnchorAuraCheck(this), this);
        pm.registerEvents(new AutoConsumeCheck(this), this);
        pm.registerEvents(new NoSlowdownCheck(this), this);
        pm.registerEvents(new NoWebCheck(this), this);
        pm.registerEvents(new AirStrafeCheck(this), this);
        pm.registerEvents(new BoatFlyCheck(this), this);
        pm.registerEvents(new KeepSprintCheck(this), this);
        pm.registerEvents(new FastBowCheck(this), this);
        pm.registerEvents(new GhostHandCheck(this), this);

        // GlowAC 2.0.0: combat, movement, world and automation expansion.
        pm.registerEvents(new AimSnapCheck(this), this);
        pm.registerEvents(new KillAuraAngleCheck(this), this);
        pm.registerEvents(new KillAuraMultiCheck(this), this);
        pm.registerEvents(new BacktrackCheck(this), this);
        pm.registerEvents(new AutoShieldCheck(this), this);

        pm.registerEvents(new ElytraFlyCheck(this), this);
        pm.registerEvents(new StepCheck(this), this);
        pm.registerEvents(new FastLadderCheck(this), this);
        pm.registerEvents(new OmniSprintCheck(this), this);
        pm.registerEvents(new PhaseCheck(this), this);
        pm.registerEvents(new BlinkCheck(this), this);
        pm.registerEvents(new HighJumpCheck(this), this);
        pm.registerEvents(new JesusLavaCheck(this), this);

        pm.registerEvents(new ScaffoldAngleCheck(this), this);
        pm.registerEvents(new ScaffoldRhythmCheck(this), this);
        pm.registerEvents(new NukerCheck(this), this);
        pm.registerEvents(new AutoArmorCheck(this), this);
        pm.registerEvents(new AutoToolCheck(this), this);
        pm.registerEvents(new RoboticMovementCheck(this), this);
        BadPacketsCheck badPackets = new BadPacketsCheck(this);
        pm.registerEvents(badPackets, this);
        Bukkit.getScheduler().runTaskTimer(this, badPackets, 1L, 1L);

        FlyCheck fly = new FlyCheck(this);
        pm.registerEvents(fly, this);
        Bukkit.getScheduler().runTaskTimer(this, fly, 1L, 1L);

        PluginCommand cmd = getCommand("anticheat");
        if (cmd != null) {
            AcCommand handler = new AcCommand(this);
            cmd.setExecutor(handler);
            cmd.setTabCompleter(handler);
        }

        Bukkit.getScheduler().runTaskTimer(this, () -> {
            serverTick++;
            long n = System.currentTimeMillis();
            if (lastTick != 0 && n - lastTick > 100) lastStall = n;
            lastTick = n;
        }, 1L, 1L);
        getLogger().info("AntiCheat aktiviert (GlowAC 2.1.0; PacketEvents packet telemetry active).");
        getLogger().info("Bedrock detection: " + (bedrockSupport == null ? "unavailable" : bedrockSupport.status()));
    }

    protected void disableAntiCheat() {
        if (packetTelemetryListener != null && PacketEvents.getAPI() != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(packetTelemetryListener);
            packetTelemetryListener = null;
        }
        if (violations != null) violations.stop();
        if (bedrockSupport != null) bedrockSupport.clear();
    }

    public String nameOf(Player p) { return p.getName(); }
    public boolean isBypassed(Player p) { return p.hasPermission("glowac.bypass") || p.hasPermission("glowac.imune"); }
    public boolean isBedrock(Player player) {
        return bedrockSupport != null && bedrockSupport.isBedrock(player);
    }
    public boolean checkEnabledFor(String check, Player player) {
        if (player == null || !enabled(check)) return false;
        if (!isBedrock(player)) return true;
        return getConfig().getStringList("bedrock.disabled-checks").stream()
                .noneMatch(value -> value.equalsIgnoreCase(check));
    }
    public boolean flag(Player player, String check, double amount, String info) {
        double adjusted = amount;
        if (isBedrock(player)) {
            adjusted *= Math.max(0.0, getConfig().getDouble("bedrock.violation-multiplier", 0.75));
        }
        if (!Double.isFinite(adjusted) || adjusted <= 0.0) return false;
        return violations().flag(player, check, adjusted, info);
    }
    public PlayerData data(Player p) { return data.computeIfAbsent(p.getUniqueId(), PlayerData::new); }
    public void remove(UUID id) { data.remove(id); }
    public Collection<PlayerData> all() { return data.values(); }
    public ViolationManager violations() { return violations; }
    public boolean enabled(String check) { return getConfig().getBoolean("checks." + check + ".enabled", true); }
    public double num(String check, String key, double def) { return getConfig().getDouble("checks." + check + "." + key, def); }
    public List<String> clientInfoLines(Player player) { return List.of("&7ModDetector-Informationen sind nicht verfuegbar."); }
    public long lastStall() { return lastStall; }
    public long serverTick() { return serverTick; }

    public void reload() {
        violations.stop();
        reloadConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();
        violations.start();
    }
}
