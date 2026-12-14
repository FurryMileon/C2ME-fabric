[Back to the review](README.md) · [Console commands only](console/setup.txt) · [Captured inputs](inputs.sha256)

# Reproduce the 26.4 comparisons

The [manual test](README.md#what-changed-in-game) only needs a disposable server and one player. The automated variant below creates its own servers and connects a headless Minecraft client on loopback. The harness and all diagnostic mods live outside the C2ME source branch.

## Check the recorded results

No Minecraft installation required. Run from the root of `review/26.4-results` with Python 3.11 or later.

```bash
python3 -B summary.py gen rates release:a,b,c,d next:a,b,c,d release+low:a,b next+low:a,b --warmup 7
python3 -B summary.py activation normal loader:1,2 release:1,2 next:1,2 optin:1,2
python3 -B summary.py compare exact release:a,b next:a next+low:a
```

The expected outputs are [generation](generation.txt), [activation](activation.txt) and [terrain](terrain-comparison.txt). The last command checks the recorded digests and reports post-decoration differences separately. It does not run world generation.

| Label | Meaning |
|:--|:--|
| `release` | Unmodified [C2ME 0.4.2-alpha.0.159+26.4](https://modrinth.com/mod/c2me-fabric/version/2OBXCS1e) |
| `next` / `patched` | Combined test build, entity activation sync off unless the case sets it explicitly |
| `optin` | Same build with `chunkSystem.syncEntityActivation = true` |
| `+low` | `chunkSystem.lowMemoryMode = true` for the named build |
| `loader` | Fabric Loader without C2ME, with the same observer in instrumented cases |

[Run order](run-summary.json) and [input hashes](inputs.sha256) mention an earlier build (`prior`) for provenance. It is not the baseline and is excluded from all comparisons here. The original [source diffs](patches/) predate the split into review commits. Do not apply them on top of the review branch.

## Build the candidate

Use a fresh directory, Bash, a full JDK 25 and the [upstream build prerequisites](https://github.com/RelativityMC/C2ME-fabric/tree/26515dae26d9faf9f3f768efd3ec4833bf0e6482#building-and-setting-up). The generation sampler reads Linux `/proc`. Keep the test output outside both clones.

```bash
git clone --branch review/26.4-chunks --single-branch --recurse-submodules https://github.com/FurryMileon/C2ME-fabric.git code
git clone --branch review/26.4-results --single-branch --depth 1 https://github.com/FurryMileon/C2ME-fabric.git results
git -C code fetch --no-tags https://github.com/RelativityMC/C2ME-fabric.git refs/tags/0.4.2+alpha.0:refs/tags/0.4.2+alpha.0
(cd code && ./gradlew :remapJar)
cd results
jar="$PWD/../code/build/libs/c2me-fabric-mc26.4-0.4.2-alpha.0.173.jar"
test -f "$jar"
```

Gradle derives the version suffix from the nearest tag and commit count. Fetching the upstream tag makes the suffix reproducible on this fork. The original measurements used a working tree before the changes were split. [Clean rebuild comparison](game/isolated-builds.json) checks uncompressed class files and mixin configurations by path, including nested JARs. It does not claim identical ZIP bytes.

For an activation-only build, use a separate clone at [fd24918](https://github.com/FurryMileon/C2ME-fabric/commit/fd24918f0c5611108255d4d4f4bb401dec43ac3c) with upstream FlowSched. After switching revisions run `git submodule sync --recursive` and `git submodule update --init --recursive`, then build and set `jar` to that artifact. With the same tag its suffix is `.160`.

## Replay the pearl chamber

Use an existing Minecraft server EULA file you have already accepted. Set `EULA` to its absolute path. The first step downloads the official server, loader dependencies and unmodified release into a scratch cache. [Runtime pins](checks/runtime.py) include hashes. No game binaries, worlds or client accounts are included in this repository.

```bash
: "${EULA:?Set EULA to the absolute path of your accepted eula.txt}"
grep -qx 'eula=true' "$EULA" || exit 1
work=$(mktemp -d)
cache="$work/cache"
python3 -B - "$cache" <<'PY'
import sys
from pathlib import Path
sys.path.insert(0, 'checks')
from runtime import prepare
prepare(Path(sys.argv[1]), {'vanilla', 'c2me'}, False)
PY
common=(--checks checks --cache "$cache" --eula "$EULA")
python3 -B check_game.py "${common[@]}" --candidate "$jar" --out "$work/pearls" --cases repeater
```

[The automated chamber](checks/cases/repeater.py) creates the frozen save on vanilla, then restarts from copies of it on the release and both option settings. It uses wider chamber spacing than the [console version](console/setup.txt). Inspect `result.json` in each output directory. The release and OFF are observations, not assertions that a race must always occur. The ON case is compared with the vanilla result. [Fresh observations](game/isolated-builds.json) and [manual results](console/results.json) are separate.

Other cases: `natural`, `stale`, `rings`, `unload`, `storage`, `pearl_save`, `circuit_restart`, `warm`. Use a fresh `--out` directory. The normally thrown pearl in `natural` is particularly sensitive to timing. `rings`, `stale` and `unload` build diagnostic probes. `--also /path/to/mod.jar` can be repeated for separate companion runs of `storage` and `circuit_restart`.

## Generation and cold loads

Run each workload serially without other CPU-heavy jobs. Continue in the same shell with the variables above. These commands omit the historical `prior` runs.

```bash
python3 -B gen/run.py "${common[@]}" --out "$work/rates" --build "next=$jar" \
  --count 18 --warmup 7 --cpus 8 --workers 4 \
  release:a next:a next:b release:b next:c release:c release:d next:d \
  release+low:a next+low:a next+low:b release+low:b
python3 -B summary.py gen "$work/rates" release:a,b,c,d next:a,b,c,d release+low:a,b next+low:a,b --warmup 7

python3 -B gen/run.py "${common[@]}" --out "$work/exact" --build "next=$jar" \
  --verify release:a release:b next:a next+low:a
python3 -B summary.py compare "$work/exact" release:a,b next:a next+low:a

python3 -B bench/run.py "${common[@]}" --out "$work/activation" --terrain normal \
  --rounds 6 --cpus 8 --hz 20 --build "next=$jar" --build "optin=$jar,true" \
  seed loader:1 release:1 next:1 optin:1 optin:2 next:2 release:2 loader:2
python3 -B summary.py activation "$work/activation" loader:1,2 release:1,2 next:1,2 optin:1,2
```

- [Throughput probe](gen/Generate.java): each process requests 18 batches of 9 × 9 FULL targets. Drop seven warmup batches. Divide measured targets by aggregate elapsed time per process, then average the process rates. Process CPU and JVM allocation counters include neighbouring work. The numerator counts only the requested targets. Peak RSS is sampled about every 10 ms. The separate [retained-heap runs](mem/) used `--live-mib 768` with 648 holders.
- [Activation probe](bench/Activation.java): the seed world supplies the same saved entities to every build. Drop the first three of six rounds. Each build has two processes, giving 294 adjacent and 54 scattered observations. `visible_early` is separate from elapsed time. [Breakdown](activation-detail.txt).
- [Storage failures](failures/storage-false.txt): the separate [fault harness](fault/run.py) deliberately injects exceptions, including a stage failure that can crash a test server. Use it only in disposable environments. This branch does not claim to fix every broken-holder failure.
