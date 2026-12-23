# AntiCheat

Server-side anti-cheat plugin for Paper 1.21.10.

## Build

The GitHub Actions workflow builds the plugin with Java 21 and Maven. The resulting `AntiCheat.jar` is published as a workflow artifact.

To build locally, run:

```bash
mvn --batch-mode clean package
```

The JAR is written to `target/AntiCheat.jar`.
