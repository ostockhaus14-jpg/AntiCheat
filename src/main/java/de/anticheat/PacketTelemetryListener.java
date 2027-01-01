package de.anticheat;

import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientKeepAlive;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerInput;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerKeepAlive;
import org.bukkit.entity.Player;

/** Collects inbound packet evidence; checks consume immutable snapshots on the server thread. */
public final class PacketTelemetryListener extends PacketListenerAbstract {
    private final AntiCheatPlugin plugin;

    public PacketTelemetryListener(AntiCheatPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        Object rawPlayer = event.getPlayer();
        if (!(rawPlayer instanceof Player player)) return;

        PacketTelemetry telemetry = plugin.data(player).packets();
        long tick = plugin.serverTick();
        var type = event.getPacketType();

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            WrapperPlayClientPlayerFlying packet = new WrapperPlayClientPlayerFlying(event);
            var location = packet.getLocation();
            telemetry.recordMovement(tick, packet.hasPositionChanged(), packet.hasRotationChanged(),
                    location.getYaw(), location.getPitch());
            if (packet.hasRotationChanged()
                    && (!Float.isFinite(location.getPitch()) || location.getPitch() > 90.01F
                    || location.getPitch() < -90.01F || !Float.isFinite(location.getYaw()))) {
                event.setCancelled(true);
            }
            return;
        }

        if (type == PacketType.Play.Client.HELD_ITEM_CHANGE) {
            WrapperPlayClientHeldItemChange packet = new WrapperPlayClientHeldItemChange(event);
            telemetry.recordSlotChange(tick, packet.getSlot());
            if ((packet.getSlot() < 0 || packet.getSlot() > 8) && !plugin.isBedrock(player)) {
                event.setCancelled(true);
            }
            return;
        }

        if (type == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity packet = new WrapperPlayClientInteractEntity(event);
            if (packet.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK) {
                if (packet.getEntityId() == player.getEntityId()) {
                    telemetry.recordSelfAttack(packet.getEntityId());
                    if (!plugin.isBedrock(player)) event.setCancelled(true);
                } else {
                    telemetry.recordAttack(tick, packet.getEntityId());
                }
            }
            return;
        }

        if (type == PacketType.Play.Client.PLAYER_DIGGING) {
            telemetry.recordDigPacket(tick);
            return;
        }

        if (type == PacketType.Play.Client.PLAYER_INPUT) {
            WrapperPlayClientPlayerInput packet = new WrapperPlayClientPlayerInput(event);
            telemetry.recordInput(tick, packet.isForward(), packet.isBackward(),
                    packet.isLeft(), packet.isRight(), packet.isJump(),
                    packet.isShift(), packet.isSprint());
            return;
        }

        if (type == PacketType.Play.Client.KEEP_ALIVE) {
            WrapperPlayClientKeepAlive packet = new WrapperPlayClientKeepAlive(event);
            telemetry.recordKeepAliveResponse(packet.getId(), System.nanoTime());
        }
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        Object rawPlayer = event.getPlayer();
        if (!(rawPlayer instanceof Player player)) return;
        if (event.getPacketType() != PacketType.Play.Server.KEEP_ALIVE) return;
        WrapperPlayServerKeepAlive packet = new WrapperPlayServerKeepAlive(event);
        plugin.data(player).packets().recordKeepAliveSent(packet.getId(), System.nanoTime());
    }
}
