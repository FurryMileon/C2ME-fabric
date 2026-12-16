# Reproduce the 26.4 tests

[Review notes](../README.md) · [Raw timings](../data/runs) · [Parity checks](../data/checks/comparisons.csv)

**For the mod alone**, clone the source with its submodule and run `./gradlew :remapJar`. Everything in this directory runs **outside** the mod build. There is no second packaging step.

## Build and prepare a test server

Linux, JDK 25, Bash, Python 3.11+, CMake and the [usual C2ME toolchain](https://github.com/FurryMileon/C2ME-fabric/blob/402268c8d87180f78555f68725962b9dab86dde6/.github/workflows/build.yml). Start in an empty directory. Use an existing accepted server EULA file. All servers use temporary worlds and loopback networking.

```bash
set -euo pipefail
: "${EULA:?Set EULA to an absolute path to your accepted eula.txt}"
export EULA
work=$PWD
repo=https://github.com/FurryMileon/C2ME-fabric.git
git clone --branch review/26.4-worldgen-v9 --single-branch --recurse-submodules "$repo" code
git clone --branch review/26.4-results-v9 --single-branch "$repo" results
(cd code && ./gradlew :remapJar :FlowSched:test --tests 'com.ishland.flowsched.scheduler.SchedulerTest.testCancelledWaiterCanReissueTicket')
export CLEAN=$(realpath code/build/libs/c2me-fabric-mc26.4-*.jar)
export CACHE="$work/cache"
mkdir -p "$CACHE"
cd results/repro
export RELEASE="$CACHE/c2me-fabric-mc26.4-0.4.2-alpha.0.159.jar"
CP=$(python3 -B - <<'PY'
from pathlib import Path
from types import SimpleNamespace
import os, sys
sys.path.insert(0, 'lab')
import race
from checks import runtime
cache = Path(os.environ['CACHE'])
print(race.classpath(SimpleNamespace(classpath=None, cache=cache, server=None, online=True)))
runtime._fetch(cache, runtime._C2ME, False)
PY
)
export CP
```

[Runtime pins](lab/checks/runtime.py) cover the Mojang bundler, bundled libraries, Loader and stock .159. The fork uses C2ME’s normal version scheme. Native toolchains and archive timestamps can change JAR hashes. Compare source commits as well as file hashes.

## Time the server

The default comparison is `.159` vs `clean` (v9). To include the third arm used in the published runs, set `V8` to an absolute path to the [old v8 control](https://github.com/FurryMileon/C2ME-fabric/blob/review/26.4-results-v8/REPRODUCE.md). Only that historical control used an extra packaging step. The v9 code does not need it.

```bash
taskset -c 0-7 bash lab/repro.sh bench     "$work/runs/primary-A"
taskset -c 0-7 bash lab/repro.sh alternate "$work/runs/primary-B"
python3 ../summary.py "$work/runs"
```

Use a new output directory each time. Adjust affinity for your host and keep it fixed. The driver requests one 9×9 tile at a time and waits for FULL. Each JVM gets 18 tiles: discard 7 and time 11. The numerator is **891 requested chunks**, not the surrounding chunks generated as dependencies. Route A starts at chunk `(2560, -2240)`, width 4; B starts at `(-184, 852)`, width 6. See [request and timing code](lab/gen/Generate.java) and [driver](lab/race.py).

Wall time, process CPU and Java allocated bytes are summed over the measured tiles. Peak RSS is the largest process sample in the interval (roughly 10 ms polling). The table averages per-JVM values, not individual tiles. Keep the optional agents, correctness probes, other mods and profilers out of timed runs.

## Compare behavior

```bash
bash lab/repro.sh stage
run() { taskset -c 0-7 bash lab/repro.sh "$1" "$work/checks/$2" "${@:3}"; }
for test in noise rim climate live placement hooks pairs native features reload; do
  run "$test" "$test"
done
NATIVE=off run rim java-rim
run coverage normal --seed 0
GEN_DISABLE_INTERPOLATION=1 GEN_DISABLE_SUPPORT=1 GEN_DISABLE_AQUIFER=1 run coverage opt-out --seed 0
run coverage foreign --seed 0 --common "$PWD/build/probes/clean/hookprobe.jar"
for test in TreeFaces DiskCases SurfaceCases PackedHeightParity; do
  bash build/probes/clean/standalone/run "$test"
done
```

`vanilla` is the same Fabric test environment without C2ME. `features` forces a repeatable decoration order. Compare `features.tsv`, `complete.tsv`, `checksums.tsv`, `sites.tsv`, `decor-order.tsv` and `decor-terminals.tsv` byte-for-byte. The per-feature read counter is expected to change. Check `terrain.tsv` for the terrain run. Compare numerical records by case, not by logging order. [Recorded hashes](../data/checks/comparisons.csv) and [actual active paths](../data/checks/paths.txt) are separate: a matching result alone does not show a fast path ran. `coverage` uses a diagnostic Java agent. It never rewrites the distributed files.

Two **negative controls** use synthetic sampler inputs. `ARM=release run noise stock-noise` stops on `.159` at `missing virtual writes: 0` in [ExtraProof](lab/gen/26.4/ExtraProof.java). `ARM=release run rim stock-rim` stops with `Invalid buf for region` in the [layout test](rimprobe/gen/RimProbe.java). Inspect the server log for the assertion if the client reports EOF. These are not claims about corrupt chunks in normal play.
