package de.anticheat;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

/** Server-tick and PacketEvents-derived telemetry; never trusts client timestamps. */
public final class PacketTelemetry {
    private static final int WINDOW = 40;
    private final long[] bucketTicks = new long[WINDOW];
    private final int[] movementCounts = new int[WINDOW];
    private final ArrayDeque<AttackSample> attacks = new ArrayDeque<>();
    private final Map<Long, Long> outstandingKeepAlives = new HashMap<>();
    private final ArrayDeque<Double> rttSamples = new ArrayDeque<>();

    private long lastMovementPacketTick = Long.MIN_VALUE;
    private long lastPositionPacketTick = Long.MIN_VALUE;
    private long lastPositionGapTicks;
    private long lastRotationTick = Long.MIN_VALUE;
    private long lastSlotChangeTick = Long.MIN_VALUE;
    private long lastDigPacketTick = Long.MIN_VALUE;
    private int digPacketsThisTick;
    private int lastSlot = -1;
    private int invalidSlot = -1;
    private String pendingBadPacket;
    private int lastAttackEntityId = -1;
    private long lastAttackTick = Long.MIN_VALUE;
    private float yaw;
    private float pitch;
    private float yawDelta;
    private float pitchDelta;
    private boolean hasRotation;
    private boolean forward, backward, left, right, jump, sneak, sprint;
    private long lastInputTick = Long.MIN_VALUE;
    private volatile double latestRttMillis = -1.0;

    public synchronized void recordMovement(long tick, boolean positionChanged, boolean rotationChanged,
                                             float newYaw, float newPitch) {
        int index = Math.floorMod(tick, WINDOW);
        if (bucketTicks[index] != tick) {
            bucketTicks[index] = tick;
            movementCounts[index] = 0;
        }
        movementCounts[index]++;
        lastMovementPacketTick = tick;

        if (positionChanged) {
            if (lastPositionPacketTick != Long.MIN_VALUE) {
                lastPositionGapTicks = Math.max(0L, tick - lastPositionPacketTick);
            }
            lastPositionPacketTick = tick;
        }
        if (rotationChanged) {
            yawDelta = hasRotation ? wrap(newYaw - yaw) : 0.0F;
            pitchDelta = hasRotation ? newPitch - pitch : 0.0F;
            yaw = newYaw;
            pitch = newPitch;
            hasRotation = true;
            lastRotationTick = tick;
            if (newPitch > 90.01F || newPitch < -90.01F || !Float.isFinite(newPitch)
                    || !Float.isFinite(newYaw)) {
                pendingBadPacket = "invalid rotation yaw=" + newYaw + " pitch=" + newPitch;
            }
        }
    }

    public synchronized int movementPackets(long currentTick, int tickWindow) {
        int total = 0;
        int window = Math.max(1, Math.min(WINDOW, tickWindow));
        for (long tick = currentTick - window + 1; tick <= currentTick; tick++) {
            int index = Math.floorMod(tick, WINDOW);
            if (bucketTicks[index] == tick) total += movementCounts[index];
        }
        return total;
    }

    public synchronized void recordAttack(long tick, int entityId) {
        lastAttackTick = tick;
        lastAttackEntityId = entityId;
        attacks.addLast(new AttackSample(tick, entityId));
        while (!attacks.isEmpty() && tick - attacks.peekFirst().tick > 4) attacks.removeFirst();
    }

    public synchronized int distinctAttackTargets(long currentTick, int tickWindow) {
        Set<Integer> targets = new HashSet<>();
        for (AttackSample sample : attacks) {
            if (currentTick - sample.tick < tickWindow) targets.add(sample.entityId);
        }
        return targets.size();
    }

    public synchronized int attacksThisTick(long tick) {
        int count = 0;
        for (AttackSample sample : attacks) if (sample.tick == tick) count++;
        return count;
    }

    public synchronized void recordSlotChange(long tick, int slot) {
        lastSlotChangeTick = tick;
        lastSlot = slot;
        if (slot < 0 || slot > 8) {
            invalidSlot = slot;
            pendingBadPacket = "invalid hotbar slot=" + slot;
        }
    }

    public synchronized void recordDigPacket(long tick) {
        if (lastDigPacketTick != tick) {
            lastDigPacketTick = tick;
            digPacketsThisTick = 0;
        }
        digPacketsThisTick++;
    }

    public synchronized void recordKeepAliveSent(long id, long nanoTime) {
        outstandingKeepAlives.put(id, nanoTime);
        if (outstandingKeepAlives.size() > 8) {
            Iterator<Long> iterator = outstandingKeepAlives.keySet().iterator();
            if (iterator.hasNext()) {
                iterator.next();
                iterator.remove();
            }
        }
    }

    public synchronized void recordKeepAliveResponse(long id, long nanoTime) {
        Long sent = outstandingKeepAlives.remove(id);
        if (sent == null || nanoTime < sent) return;
        double millis = (nanoTime - sent) / 1_000_000.0;
        if (!Double.isFinite(millis) || millis < 0.0 || millis > 30_000.0) return;
        latestRttMillis = millis;
        rttSamples.addLast(millis);
        while (rttSamples.size() > 60) rttSamples.removeFirst();
    }

    public synchronized double latestRttMillis() { return latestRttMillis; }

    public synchronized double medianRttMillis() {
        if (rttSamples.isEmpty()) return -1.0;
        double[] values = rttSamples.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        return values[values.length / 2];
    }

    public synchronized void recordInput(long tick, boolean forward, boolean backward,
                                         boolean left, boolean right, boolean jump,
                                         boolean sneak, boolean sprint) {
        this.forward = forward;
        this.backward = backward;
        this.left = left;
        this.right = right;
        this.jump = jump;
        this.sneak = sneak;
        this.sprint = sprint;
        this.lastInputTick = tick;
    }

    public synchronized void recordSelfAttack(long entityId) {
        pendingBadPacket = "self-attack entity-id=" + entityId;
    }

    public synchronized String consumeBadPacket() {
        String result = pendingBadPacket;
        pendingBadPacket = null;
        return result;
    }

    public synchronized int invalidSlot() { return invalidSlot; }
    public synchronized int lastSlot() { return lastSlot; }
    public synchronized long lastSlotChangeTick() { return lastSlotChangeTick; }
    public synchronized long lastMovementPacketTick() { return lastMovementPacketTick; }
    public synchronized long lastPositionPacketTick() { return lastPositionPacketTick; }
    public synchronized long lastPositionGapTicks() { return lastPositionGapTicks; }
    public synchronized long lastRotationTick() { return lastRotationTick; }
    public synchronized float yaw() { return yaw; }
    public synchronized float pitch() { return pitch; }
    public synchronized float yawDelta() { return yawDelta; }
    public synchronized float pitchDelta() { return pitchDelta; }
    public synchronized boolean hasRotation() { return hasRotation; }
    public synchronized long lastAttackTick() { return lastAttackTick; }
    public synchronized int lastAttackEntityId() { return lastAttackEntityId; }
    public synchronized long lastDigPacketTick() { return lastDigPacketTick; }
    public synchronized int digPacketsThisTick() { return digPacketsThisTick; }
    public synchronized long lastInputTick() { return lastInputTick; }
    public synchronized boolean isForward() { return forward; }
    public synchronized boolean isBackward() { return backward; }
    public synchronized boolean isLeft() { return left; }
    public synchronized boolean isRight() { return right; }
    public synchronized boolean isJump() { return jump; }
    public synchronized boolean isSneak() { return sneak; }
    public synchronized boolean isSprint() { return sprint; }

    public synchronized void reset() {
        Arrays.fill(bucketTicks, Long.MIN_VALUE);
        Arrays.fill(movementCounts, 0);
        attacks.clear();
        outstandingKeepAlives.clear();
        rttSamples.clear();
        latestRttMillis = -1.0;
        lastMovementPacketTick = Long.MIN_VALUE;
        lastPositionPacketTick = Long.MIN_VALUE;
        lastPositionGapTicks = 0;
        lastRotationTick = Long.MIN_VALUE;
        lastSlotChangeTick = Long.MIN_VALUE;
        lastDigPacketTick = Long.MIN_VALUE;
        digPacketsThisTick = 0;
        lastSlot = -1;
        invalidSlot = -1;
        pendingBadPacket = null;
        lastAttackEntityId = -1;
        lastAttackTick = Long.MIN_VALUE;
        hasRotation = false;
        yaw = pitch = yawDelta = pitchDelta = 0.0F;
        forward = backward = left = right = jump = sneak = sprint = false;
        lastInputTick = Long.MIN_VALUE;
    }

    private static float wrap(float value) {
        value %= 360.0F;
        if (value >= 180.0F) value -= 360.0F;
        if (value < -180.0F) value += 360.0F;
        return value;
    }

    private record AttackSample(long tick, int entityId) { }
}
