# Reproduce the 26.4 comparison

[Review and results](README.md) · [Input versions and run order](data/inputs.json) · [Raw samples](data/)

Use a disposable directory on Linux, Bash, JDK 25 and Python 3.11+. Supply an existing Minecraft EULA file you have accepted. The fixtures create their own worlds, bind to loopback and run commands as server console. They do not need a running server, an account or a client installation. The generation and memory probes use `/proc`.

## Build and prepare

```bash
set -euo pipefail
: "${EULA:?Set EULA to an absolute path to an accepted Minecraft EULA file}"
grep -qx 'eula=true' "$EULA"
work=$(mktemp -d)
cd "$work"
git clone --single-branch --branch review/26.4-chunks-v2 --recurse-submodules https://github.com/FurryMileon/C2ME-fabric.git code
git -C code fetch --no-tags https://github.com/RelativityMC/C2ME-fabric.git refs/tags/0.4.2+alpha.0:refs/tags/0.4.2+alpha.0
git clone --single-branch --branch review/26.4-results-v2 https://github.com/FurryMileon/C2ME-fabric.git results
(cd code && ./gradlew :remapJar :c2me-base:check :c2me-rewrites-chunk-system:check :c2me-rewrites-chunkio:check :c2me-opts-allocs:check :c2me-opts-worldgen-general:check :c2me-opts-worldgen-vanilla:check)
cd results/repro
jar="$work/code/build/libs/c2me-fabric-mc26.4-0.4.2-alpha.0.170.jar"
for name in default revised low legacy; do cp "$jar" "$name.jar"; done
cache="$work/cache"
python3 -B - "$cache" <<'PY'
from pathlib import Path
import sys
sys.path.insert(0,'checks')
from runtime import prepare
prepare(Path(sys.argv[1]), {'vanilla','c2me'}, False)
PY
common=(--checks "$PWD/checks" --cache "$cache" --eula "$EULA")
```

`.170` is a local Gradle build number derived from the tag and commit count. It isn't a Modrinth release. All four copies above must be the **same jar**. Names select test configurations, never a different patch. No jars, worlds or private connection logs are checked in here. The pinned inputs for the launcher and the original Modrinth jar are in [runtime.py](repro/checks/runtime.py).

## Game cases

Use a fresh output path for each invocation. `suite.py` keeps the vanilla snapshots under `results/saves` so later trials start from the same save. Run the first command before replaying those snapshots concurrently.

```bash
python3 -B suite.py "$work/trace" "$cache" "$EULA" --cases repeater:1 repeater:4 repeater natural rings unload circuit_restart --arms revised --observe --oracle --workers 3
python3 -B suite.py "$work/normal" "$cache" "$EULA" --cases repeater natural circuit_restart --arms revised --trials 2 --oracle --workers 2
python3 -B suite.py "$work/controls" "$cache" "$EULA" --cases repeater natural --arms release default --workers 2
python3 -B suite.py "$work/options" "$cache" "$EULA" --cases repeater rings circuit_restart --arms low legacy --oracle --workers 2
python3 -B suite.py "$work/saves" "$cache" "$EULA" --cases storage pearls pearl_save --arms revised --workers 2
python3 -B suite.py "$work/disk" "$cache" "$EULA" --cases disk --arms release default revised --serial
python3 -B aux/control.py "$work/io" "$cache" "$EULA"
python3 -B bench/futures.py --checks "$PWD/checks" --cache "$cache" --retry default.jar
```

- `revised` enables `chunkSystem.syncEntityManager`. `low` and `legacy` enable it together with `chunkSystem.lowMemoryMode` and `chunkSystem.useLegacyScheduling`, respectively. `default` leaves sync untouched. `release` is the pinned stock jar, `loader` is the reference without C2ME for the instrumented manager probes. The launcher checks the effective config after boot.
- The [12-chamber setup](repro/checks/cases/repeater.py) gives each pearl the same player owner, saves a pending repeater tick with the game frozen, removes the setup tickets and stops. It checks the player and loaded projectiles 105 ticks after rejoining. [Natural throw](repro/checks/cases/natural.py) uses the item in the player's hand. `--observe` adds [event probes](repro/Hooks.java); the normal chamber reruns use only C2ME and Fabric Loader. Release and default are observations, not assertions that a timing-sensitive failure must occur.
- [DISK reissue](repro/checks/disk/src/Disk.java) holds the continuation of the real lighting stage, requests DISK again on that same holder and checks ticket delivery, payload identity and eventual removal. The observer does not insert a replacement chunk.
- [I/O and manager controls](repro/aux/) include deliberate supplier failures and force specific interleavings. Expect errors for the injected entity-region failure. The harness requires the same position to work after recovery, then unload again. An unchanged `flush` or write receipt is not a durability assertion.
- `RetryProbe` uses an RxJava `TestScheduler` to compare delays, final causes, fallback, cancellation during backoff and separate subscriptions. Allocation figures use the current thread's allocated-byte counter on a successful `Single.just(73)` plus `blockingGet()` (three warm-up batches, three recorded batches of 8,000 calls). This is a local allocation check, not a server speed benchmark. `FlowProbe` also prints existing upstream behavior for broken holders; its `pending` lines are not reported as fixed.

For the optional compatibility runs, supply the local jar files listed in [inputs.json](data/inputs.json):

```bash
python3 -B suite.py "$work/compat" "$cache" "$EULA" --cases storage circuit_restart repeater --arms revised --oracle --workers 2 --also "$LITHIUM_RELEASE" --also "$FABRIC_API"
python3 -B suite.py "$work/palettes" "$cache" "$EULA" --cases storage repeater --arms revised --oracle --workers 2 --also "$LITHIUM_PALETTE_BRANCH"
```

## Terrain and timing

Run timings serially. Do not run the game cases or profiler alongside them. The correctness-only run writes samples **before decoration** and calls the numeric, storage, and ownership checks. The separate final chunk hashes can vary even between release runs.

```bash
gen=(python3 -B gen/run.py "${common[@]}" --workers 4 --cpus 8 --build "candidate=$PWD/default.jar")
"${gen[@]}" --out "$work/oracles" --verify --count 5 --warmup 2 release:1 candidate:1 release+low:1 candidate+low:1
for label in candidate release+low candidate+low; do cmp "$work/oracles/release-1/terrain.tsv" "$work/oracles/$label-1/terrain.tsv"; done
"${gen[@]}" --out "$work/gen" --count 18 --warmup 7 release:1 candidate:1 candidate:2 release:2 candidate:3 release:3 release:4 candidate:4 release+low:1 candidate+low:1 candidate+low:2 release+low:2 candidate+low:3 release+low:3 release+low:4 candidate+low:4
python3 -B bench/run.py "${common[@]}" --out "$work/cold" --terrain normal --rounds 8 --cpus 8 --hz 20 --build "candidate=$PWD/default.jar,false" --build "sync=$PWD/revised.jar,true" seed release:1 candidate:1 sync:1 sync:2 candidate:2 release:2 candidate:3 sync:3 release:3 release:4 sync:4 candidate:4 sync:5 release:5 candidate:5 candidate:6 release:6 sync:6
```

```bash
# Separate repeat for the default setting and one retained-heap check per arm
mkdir "$work/repeat"
cp -a "$work/cold/world" "$work/repeat/world"
python3 -B bench/run.py "${common[@]}" --out "$work/repeat" --terrain normal --rounds 8 --cpus 8 --hz 20 --build "candidate=$PWD/default.jar,false" candidate:1 release:1 release:2 candidate:2 release:3 candidate:3 candidate:4 release:4
"${gen[@]}" --out "$work/heap" --live-mib 768 --count 8 --warmup 3 release:1 candidate:1 candidate+low:1 release+low:1
python3 ../summary.py "$work/gen" "$work/cold" "$work/repeat" "$work/heap"   # fresh outputs
python3 ../summary.py                                                        # checked-in measurements
```

Each generation process measures 11 batches of 81 FULL target chunks after warming up. Time ends once the batch has FULL chunks and entity data. Nearby generation also contributes to CPU and allocations. The rate is total measured targets divided by the sum of measured batch times in that JVM. `+low` turns on low-memory mode on both sides; sync stays at its default. RSS is sampled during the measured interval, not after forcing a GC.

For cold activation, `seed` supplies an identical save for every build. Each JVM measures five rounds after three warm-ups. A round loads 49 adjacent or 9 scattered saved stacks of seven paper, checks their UUID, contents and position, waits for the last stack's first tick, then drops tickets and waits for logical unload. The full-series CPU figure includes both layouts and a final flush. `visible_early` counts observed visibility before entity ticking, not duplicate items. For either experiment compare JVMs, not individual chunks as independent runs.
