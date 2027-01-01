# GlowAC 2.1.0 - Geyser / Bedrock compatibility

GlowAC 2.1.0 adds optional platform detection and a conservative Bedrock compatibility profile.

## Detection

GlowAC has no hard compile-time dependency on Geyser or Floodgate. It queries their public APIs reflectively:

1. Floodgate API: `FloodgateApi.getInstance().isFloodgatePlayer(uuid)`.
2. Geyser API fallback: `GeyserApi.api().isBedrockPlayer(uuid)`.

This keeps Java-only servers loadable and avoids shipping or shading Geyser/Floodgate classes inside ModTools.

### Geyser on the same Paper server

Install/keep Geyser-Spigot and Floodgate as normal server plugins. GlowAC detects whichever public API is available.

### Geyser/Floodgate on Velocity or BungeeCord

A backend Paper server cannot query a proxy's in-memory Geyser connection directly. For reliable backend detection:

- Install Floodgate on the backend Paper server as well as on the proxy.
- Enable `send-floodgate-data: true` in the proxy Floodgate configuration.
- Use the same Floodgate `key.pem` on the proxy and backend.
- Keep Geyser on the proxy; it does not need to be duplicated on the backend.

If only the proxy has Floodgate and no Floodgate API is available on the Paper backend, GlowAC cannot reliably distinguish forwarded Bedrock players from Java players. It will not guess from usernames or UUID patterns.

## Bedrock profile defaults

The generated `config.yml` contains a `bedrock:` section.

- Java protocol packet cadence, aim, inventory, and placement heuristics are disabled for Bedrock by default through `disabled-checks`.
- Reach receives additional distance tolerance.
- Speed and hover checks use wider allowances.
- The core Scaffold check ignores Java ray-trace angle mismatches for Bedrock, but retains a buffered rapid-bridge signal.
- Remaining violations are weighted by `violation-multiplier`.
- Bedrock is alert/VL-only by default: `cancel-actions: false` and `punishments.enabled: false`.

After testing with actual Bedrock clients on the exact Geyser/Floodgate setup, administrators can remove selected checks from `disabled-checks`, then opt into action cancellation and punishments. Do not enable all checks at once.

## What this does not guarantee

Geyser translates Bedrock traffic into Java protocol behavior. The translated stream is not identical to a native Java client's behavior, and Geyser itself documents that not every feature can work perfectly. A server plugin cannot recover all original Bedrock touch/controller inputs from the translated Java stream.

GlowAC's Bedrock compatibility therefore means:
- reliable detection when a supported Geyser/Floodgate API is available;
- fewer Java-specific false positives;
- conservative defaults and explicit enforcement controls;
- continued checks for server-side movement/combat evidence where it remains meaningful.

It does not mean every one of the 49 checks can safely run unchanged for every Bedrock device, input method, Geyser version, or proxy topology.

## Validation status

CI verifies compilation, resource metadata, and the packaged Bedrock adapter. It does not simulate Geyser, Floodgate, Android/iOS touch input, controller input, or Bedrock combat. Real-client validation is still required before enabling enforcement.
