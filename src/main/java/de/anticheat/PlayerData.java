package de.anticheat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PlayerData {

    public final UUID uuid;
    public final Map<String, Double> vl = new ConcurrentHashMap<>();
    public final Map<String, Long> lastAlert = new ConcurrentHashMap<>();

    public boolean alerts = true;

    // AutoTotem (System.nanoTime, 0 = noch nie)
    public long lastInvClick;
    public long lastSlotChange;
    public long lastAttack;
    public String lastClickAction;

    // StunSlam
    public long shieldBreakTime;
    public UUID shieldVictim;

    // Fly
    public double hoverY;
    public int hoverTicks;
    public long flyExemptUntil;

    public PlayerData(UUID uuid) {
        this.uuid = uuid;
    }
}
