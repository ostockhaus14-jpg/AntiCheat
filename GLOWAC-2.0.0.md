# GlowAC 2.0.0 – Installation and verification

## Runtime requirement

GlowAC 2.0.0 uses the PacketEvents API for inbound packet telemetry. PacketEvents is a separate server plugin and is deliberately not shaded into the ModTools JAR.

Install exactly one compatible PacketEvents Bukkit/Spigot build on the server. GlowAC 2.0.0 is built against PacketEvents 2.15.1 and Paper 1.21.x. The server plugin descriptor declares `packetevents` as a hard dependency, so Paper will load PacketEvents before ModTools/GlowAC.

After installing PacketEvents, install `ModTools-2.0.0.jar` as usual and restart the server. GlowAC deliberately fails fast during startup if the required plugin is missing. Do not copy PacketEvents classes into the GlowAC JAR or install duplicate PacketEvents instances.

## Packet telemetry

PacketEvents supplies server-observed data for:
- movement and rotation packet counts, timestamped with the server tick;
- attack target entity IDs;
- hotbar slot changes and digging packet activity;
- server-measured keepalive round-trip samples.

Client-provided wall-clock timestamps are not used. Telemetry is reset on quit and teleport. The plugin also applies a short exemption window after server-observed velocity and known 1.21 impulse interactions.

## Check safety

All new 2.0.0 checks are enabled by default, but their `kick-on-max-vl` defaults are false. Keep automatic punishments disabled while calibrating thresholds against normal gameplay, Bedrock/ViaVersion clients, high latency, and server load. A successful CI build verifies compilation and packaged classes; it does not establish that every heuristic is free of false positives.

## Build

The GitHub Actions build uses Java 21 and produces `target/ModTools-2.0.0.jar`. CI verifies the JAR contains the PacketEvents telemetry classes, all newly introduced checks, and the expected plugin dependency metadata.
