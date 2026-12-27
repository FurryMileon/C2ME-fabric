# Compare a port with vanilla

Use a full Git clone with tags and the `FlowSched` submodule. The build uses `git describe --tags`, so a source archive or a tagless shallow clone won't work. Install JDK 25, Python 3.10+ and the normal C2ME build tools. If you agree to the [Minecraft EULA](https://aka.ms/MinecraftEULA), run from the repository root:

```sh
./gradlew -I tests/world-diff/check.gradle :worldDiff -PacceptMinecraftEula=true
```

The first build needs the usual Gradle and game dependencies. The command builds the release jar, then runs two fresh dedicated servers on loopback, one at a time. Both load Fabric Loader and the same observation mod. Only the second loads C2ME. No personal worlds or installed mods are read.

The probe generates a 3×3 Overworld sample at chunk (2560, −2240), seed 20261212. It requests the surrounding features in the same order on both servers before requesting FULL. It compares block states, biomes, heightmaps, structure pieces and references, block-entity positions and postprocessing at TERRAIN, FEATURES and FULL. At FULL it also compares sky and block light at every position, including implicit light in empty sections.

Success prints `WORLD-DIFF-OK`. A difference fails the task and triggers a fresh vanilla run to help separate order-dependent output from regressions. See `tests/world-diff/build/comparison-*/` for each server's log and per-section signatures. Temporary worlds are deleted after the check. This sample does not certify every seed, dimension or save/reload schedule.

For a port, update the project version pins as usual. The test uses the selected Minecraft server and Fabric Loader directly from the build. If the official server API or chunk stages change, update `probe/` and the expected stage names in `check.py` together.
