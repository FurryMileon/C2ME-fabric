# Reproduce the 26.4 CPU comparison

[Results](README.md) · [Versions, SHA-256 and options](data/inputs.json) · [Per-JVM samples](data/throughput/)

To recalculate the tables without downloading Minecraft, run `python3 summary.py` at the root of this results branch. Python 3.11+ is sufficient. The script reads the raw group timings and resident-set samples. The `final` and `steady` series use different warmup and measurement lengths.

## Build the two controls and v8

Use Linux, Bash, JDK 25, Git, Python 3.11+ and unzip. Start with an empty directory. Keep the same shell for the commands below. Server runs require a Minecraft EULA file you have already accepted.

```bash
set -euo pipefail
work=$PWD
repo=https://github.com/FurryMileon/C2ME-fabric.git
git clone --single-branch -b review/26.4-cpu-v8 --recurse-submodules "$repo" code
git clone --single-branch -b review/26.4-results-v8 "$repo" results
git -C code fetch --no-tags https://github.com/RelativityMC/C2ME-fabric.git refs/tags/0.4.2+alpha.0:refs/tags/0.4.2+alpha.0
git -C code worktree add --detach "$work/base" 677d7d8822fc3ce04de04a2a611d326e5487f7bc
git -C base submodule update --init
(cd base && ./gradlew :remapJar)
basejar="$work/base/build/libs/c2me-fabric-mc26.4-0.4.2-alpha.0.170.jar"
git -C code archive 1d8f256191a0dd43a10cce00c97fdafe25a4c900 c2me-opts-worldgen-kernels licenses --prefix=v7-src/ | tar -xf -
```

`.170` is the output of the previous fork revision, not the release control. It comes from `git describe`, so use the pinned worktree above. Both versions use that same input. `build.py` packages official-name kernels after remapping. The v8 script applies `FlowSched/holder.patch` to a temporary copy of the clean `6be06c4` submodule, checks the shaded input class hash and rebuilds the holder at Java 17. Do not patch the submodule manually.

```bash
cd "$work/results/repro"
cache="$work/cache"
CP=$(python3 -B - "$cache" <<'PY'
import os, sys
from pathlib import Path
sys.path.insert(0, 'lab/checks')
from runtime import prepare
print(os.pathsep.join(map(str, prepare(Path(sys.argv[1]), {'vanilla','c2me'}, False)['classpath'])))
PY
)
release="$cache/c2me-fabric-mc26.4-0.4.2-alpha.0.159.jar"
python3 -B "$work/v7-src/c2me-opts-worldgen-kernels/build.py" 26.4 "$basejar" "$work/v7.jar" --classpath "$CP"
python3 -B "$work/code/c2me-opts-worldgen-kernels/build.py" 26.4 "$basejar" "$work/v8.jar" --classpath "$CP"
sha256sum "$release" "$basejar" "$work/v7.jar" "$work/v8.jar"
```

The public .159 build, Mojang server, Fabric Loader and dependencies are fetched and checked by [runtime.py](repro/lab/checks/runtime.py). The reproduction cache can be preloaded. Use `True` instead of `False` in `prepare` for offline use. The original JDK was 25.0.5.1+2. Byte identity of the packaged JARs depends on the exact remapped input, toolchain and native libraries. No Minecraft binaries, worlds or prebuilt mods are stored in this branch.

## Time generation

Use a new output directory per series. The harness launches disposable local servers. It creates a new world and JVM for each entry, waits for all 81 target chunks of a group to reach FULL, then requests the next group. Change CPU affinity if your machine requires it. Do not install the correctness probes in these runs.

```bash
: "${EULA:?Set EULA to an absolute path to your accepted EULA file}"
common=(--mc 26.4 --cache "$cache" --server "$cache/minecraft-server-26.4.jar" --eula "$EULA" --workers 7)
builds=(--build "release=$release" --build "v7=$work/v7.jar" --build "v8=$work/v8.jar")
route_b=(--seed -635145482793551 --width 6 --x -184 --z 852)
race() {
  local dest=$1; shift
  taskset -c 0-7 python3 -B lab/race.py "${common[@]}" "${builds[@]}" --out "$work/runs/$dest" "$@"
}
race final-A release:1 v7:1 v8:1 v8:2 release:2 v7:2 v7:3 v8:3 release:3
race final-B "${route_b[@]}" v8:1 v7:1 release:1 v7:2 release:2 v8:2 release:3 v8:3 v7:3
race steady-A --warmup 10 --count 34 v7:1 v8:1 v8:2 v7:2
race steady-B "${route_b[@]}" --warmup 10 --count 34 v8:1 v7:1 v7:2 v8:2
python3 ../summary.py "$work/runs"
```

Route A starts at chunk `(2560, -2240)`, width 4, seed `20261212`. The primary series measures the last 11 of 18 groups. The longer series measures the last 24 of 34. `cpu_ms` is process CPU time per target chunk; work on required neighbors counts toward cost but not throughput. `rss.csv` samples `/proc` about every 10 ms between the interval markers. No startup or shutdown time is included in throughput.

## Correctness runs

The reference is the same Minecraft server under Fabric Loader with only the test driver and the same observers. Timings from these runs are not performance results.

```bash
unzip -p "$cache/fabric-loader-0.20.1.jar" 'META-INF/jars/mixinextras-*.jar' > "$work/extras.jar"
python3 -B lab/probes.py --classpath "$CP:$work/extras.jar"
HEIGHT_PROBE=1 SCULK_PROBE=1 SCULK_LAYOUT=1 race live --edge 5 --count 3 --warmup 1 \
  --common sculkprobe.jar --common heightprobe.jar --common oreprobe.jar --common paletteprobe.jar vanilla:1 v8:1
for seed in 20261212 0 123456789; do
  out="$work/check-$seed"
  V7_SITES=1 DECOR_MASKS=1 DECOR_READS=1 python3 -B lab/endcheck.py "${common[@]}" "${builds[@]}" \
    --out "$out" --ordered --seed "$seed" --edge 6 --width 4 --warmup 1 --count 3 --common decorprobe.jar vanilla:1 v8:1
  for file in features complete checksums sites decor-order decor-terminals; do
    cmp "$out/vanilla-1/$file.tsv" "$out/v8-1/$file.tsv"
  done
done
```

`tests.txt` in the archived [live checks](data/verification/actual-v8/) contains the `HEIGHT_PROOF`, `DECODE_PROOF`, `PALETTE_PROOF`, `SCULK_PROBE_CASE`, `SCULK_PROBE_DONE` and `ORE_PROBE OK` lines from the two server logs without log prefixes. The per-feature read counts are expected to differ. The large `decor-order.tsv` streams are represented by their [SHA-256 hashes](data/verification/hashes.csv); the loop above regenerates them. Further probe commands are listed under `checks` in [inputs.json](data/inputs.json).
