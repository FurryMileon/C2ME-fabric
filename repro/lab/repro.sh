#!/usr/bin/env bash
set -euo pipefail

usage() {
    echo 'Usage: CP=... RELEASE=... CLEAN=... bash lab/repro.sh stage [PROBE OPTIONS]'
    echo '       CP=... EULA=... RELEASE=... CLEAN=... bash lab/repro.sh CASE OUT [TRIAL OPTIONS]'
    echo 'Matrix cases: bench alternate native features reload phase scatter profile'
    echo 'Single-arm cases (ARM=release|clean, default clean): coverage noise rim rim-geode rim-masks rim-time aquifer hooks placement edges air climate palette live veins sections cave cavecounts support counters precision flow pairs temporary-sites'
    echo 'Use NATIVE=off for a separate off arm (default on). Optional CPU affinity: invoke under taskset.'
}

case ${1:-} in ''|-h|--help) usage; exit 0 ;; esac
scenario=$1; shift
cp=${CP:?Set CP to the official 26.4 server and Fabric runtime classpath}
root=$(cd -- "$(dirname -- "$0")/.." && pwd)
probes=$root/build/probes
artifacts=("${RELEASE:?Set RELEASE to the published release jar}" "${CLEAN:?Set CLEAN to the clean Loom-built jar}")
labels=(release clean)

if [[ $scenario == stage ]]; then
    for jar in "${artifacts[@]}"; do
        python3 -B "$root/lab/probes.py" --classpath "$cp" --c2me "$jar" --standalone "$@"
    done
    exit
fi

out=${1:?Supply a new result directory}; shift
eula=${EULA:?Set EULA to your accepted eula.txt}
native=${NATIVE:-on}
if [[ ! -v NATIVE && ${GEN_DISABLE_NATIVE:-0} == 1 ]]; then native=off; fi
arm=${ARM:-clean}
case $arm in release) index=0 ;; clean) index=1 ;; *) usage; exit 2 ;; esac
p=$probes/$arm
base=(--mc 26.4 --classpath "$cp" --eula "$eula" --workers 7)
matrix=(--build "release=${artifacts[0]}" --build "clean=${artifacts[1]}")
small=(--edge 5 --count 3 --warmup 1)
ordered=(--ordered --edge 6 --width 4 --count 3 --warmup 1)
args=("$@")
race() { python3 -B "$root/lab/race.py" "${base[@]}" "$@"; }
endcheck() { python3 -B "$root/lab/endcheck.py" "${base[@]}" "$@"; }
one() {
    race --out "$out" --native "$native" --build "$arm=${artifacts[index]}" "${small[@]}" "$@" "${args[@]}" "$arm:1"
}
against_vanilla() {
    race --out "$out" --native "$native" --build "$arm=${artifacts[index]}" "${small[@]}" "$@" "${args[@]}" vanilla:1 "$arm:1"
}
optimized_only() {
    if [[ $arm == release ]]; then echo "$scenario needs the clean build" >&2; exit 2; fi
}

case $scenario in
    bench|alternate)
        has_v8=()
        if [[ -n ${V8:-} ]]; then
            matrix+=(--build "v8=$V8")
            has_v8=(v8:1 v8:2 v8:3)
        fi
        if [[ $scenario == bench ]]; then
            order=(release:1 ${has_v8[0]-} clean:1 clean:2 release:2 ${has_v8[1]-} ${has_v8[2]-} clean:3 release:3)
        else
            args=(--seed -635145482793551 --width 6 --x -184 --z 852 "${args[@]}")
            order=(clean:1 ${has_v8[0]-} release:1 ${has_v8[1]-} release:2 clean:2 release:3 clean:3 ${has_v8[2]-})
        fi
        race --out "$out" --native "$native" "${matrix[@]}" "${args[@]}" "${order[@]}" ;;
    native)
        for mode in on off; do
            race --out "$out/$mode" --native "$mode" "${matrix[@]}" "${small[@]}" "${args[@]}" \
                --common "$probes/clean/nativeproof.jar" release:1 clean:1
        done ;;
    noise)
        race --out "$out" --native "$native" "${matrix[@]}" --verify "${args[@]}" \
            --common "$probes/clean/proofs-26.4.jar" --common "$probes/clean/extras-26.4.jar" \
            --common "$probes/clean/bandtests.jar" vanilla:1 "$arm:1" ;;
    features)
        for seed in 20261212 0 123456789; do
            V7_SITES=1 DECOR_MASKS=1 DECOR_READS=1 endcheck --out "$out/$seed" --native "$native" \
                --probes "$probes/clean" --seed "$seed" "${ordered[@]}" \
                --common "$probes/clean/decorprobe.jar" "${args[@]}" vanilla:1
            for i in "${!labels[@]}"; do
                label=${labels[i]}
                V7_SITES=1 DECOR_MASKS=1 DECOR_READS=1 endcheck --out "$out/$seed" --native "$native" \
                    --probes "$probes/$label" --build "$label=${artifacts[i]}" --seed "$seed" "${ordered[@]}" \
                    --common "$probes/$label/decorprobe.jar" "${args[@]}" "$label:1"
            done
        done ;;
    coverage)
        optimized_only
        V7_SITES=1 DECOR_MASKS=1 DECOR_READS=1 DECOR_PATHS=1 endcheck --out "$out" --native "$native" \
            --probes "$p" --build "$arm=${artifacts[index]}" "${ordered[@]}" \
            --common "$p/decorprobe.jar" --coverage "$p/coverage.jar" "${args[@]}" "$arm:1" ;;
    reload)
        GEN_RELOAD=1 endcheck --out "$out" --native "$native" "${matrix[@]}" --probes "$probes/clean" \
            --ordered --edge 5 --warmup 1 --count 2 "${args[@]}" vanilla:1 release:1 clean:1 ;;
    phase)
        python3 -B "$root/phaseprobe/lab/probes.py" run "${base[@]}" --out "$out" --native "$native" "${matrix[@]}" \
            --probe "$probes/clean/phaseprobe.jar" "${args[@]}" release:1 clean:1 ;;
    scatter)
        GEN_SPACING=320 race --out "$out" --native "$native" "${matrix[@]}" --edge 4 --width 4 --warmup 3 --count 8 \
            "${args[@]}" release:1 clean:1 ;;
    profile) race --out "$out" --native "$native" "${matrix[@]}" --profile "${args[@]}" release:1 clean:1 ;;
    rim)
        RIM_PROBE=1 race --out "$out" --native "$native" "${matrix[@]}" "${small[@]}" "${args[@]}" \
            --common "$probes/clean/rimprobe.jar" vanilla:1 "$arm:1" ;;
    rim-geode) optimized_only; RIM_PROBE=1 GEODE_PROBE=1 one --common "$p/rimprobe.jar" ;;
    rim-masks)
        optimized_only
        RIM_PROBE=1 GEODE_PROBE=1 RIM_MASKS=1 one --common "$p/rimprobe.jar" --coverage "$p/coverage.jar" ;;
    rim-time) RIM_TIME=1 against_vanilla --common "$p/rimprobe.jar" ;;
    aquifer)
        WATER_SEEDS=20261212,0,123456789 SCULK_PROBE=1 SCULK_LAYOUT=1 against_vanilla \
            --common "$p/waterprobe.jar" --common "$p/sculkprobe.jar" --common "$p/oreprobe.jar" ;;
    hooks)
        SCULK_PROBE=1 SCULK_LAYOUT=1 against_vanilla --common "$p/sculkprobe.jar" --common "$p/hookprobe.jar" ;;
    placement)
        GEN_FLAT=1 race --out "$out" --native "$native" "${small[@]}" --common "$p/runprobe.jar" "${args[@]}" vanilla:1
        if [[ $arm == release ]]; then GEN_FLAT=1 one --common "$p/runprobe.jar"
        else GEN_FLAT=1 RUN_EXPECT_FORWARD=1 one --common "$p/runprobe.jar"; fi ;;
    edges) against_vanilla --common "$p/edgeprobe.jar" --common "$p/sculkprobe.jar" ;;
    air) V7_AIR=1 against_vanilla --common "$p/edgeprobe.jar" --common "$p/sculkprobe.jar" ;;
    climate) against_vanilla --common "$p/climateprobe.jar" ;;
    palette) against_vanilla --common "$p/paletteprobe.jar" --common "$p/oreprobe.jar" ;;
    live)
        HEIGHT_PROBE=1 SCULK_PROBE=1 SCULK_LAYOUT=1 against_vanilla \
            --common "$p/heightprobe.jar" --common "$p/sculkprobe.jar" --common "$p/oreprobe.jar" --common "$p/paletteprobe.jar" ;;
    veins) VEIN_PROBE=1 against_vanilla --common "$p/veinprobe.jar" ;;
    sections) against_vanilla --common "$p/sections.jar" ;;
    cave) against_vanilla --common "$p/caveproof.jar" ;;
    cavecounts) optimized_only; CAVEPROBE_EXTRA=1 CAVEPROBE_BLEND=1 one --common "$p/cavecounts.jar" ;;
    support) against_vanilla --common "$p/supportprobe.jar" ;;
    counters) optimized_only; one --common "$p/counters.jar" ;;
    precision) against_vanilla --common "$p/precision.jar" ;;
    flow) FLOW_DRAIN=1 one --common "$p/flowprobe.jar" ;;
    pairs) PAIR_PROBE=1 one --common "$p/pairprobe.jar" ;;
    temporary-sites)
        V7_SITES=1 DECOR_READS=1 GEN_LOW_MEMORY=1 endcheck --out "$out" --native "$native" --probes "$p" \
            --build "$arm=${artifacts[index]}" --seed 0 --heap 4096 "${ordered[@]}" --common "$p/decorprobe.jar" "${args[@]}" "$arm:1" ;;
    *) usage; exit 2 ;;
esac
