#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "$0")"
here=$PWD
cp=${MC_CLASSPATH:?Point MC_CLASSPATH at the same absolute Java classpath as build.py}
src="${here%/*}/c2me-opts-worldgen-kernels/src/26.4/java/com/ishland/c2me/opts/worldgen/kernels/fiddle/CachedBiomeFiddle.java"
classes=$(mktemp -d "$here/.classes.XXXXXXXX")
trap 'rm -r -- "$classes"' EXIT
javac -proc:none -cp "$cp" -d "$classes" "$src" CachedBiomeFiddleV5.java FiddleExperiment.java VanillaParity.java
root=com.ishland.c2me.opts.worldgen.kernels.fiddle

case ${1:-parity} in
  parity) java -XX:-UsePerfData -Xms64m -Xmx128m -cp "$classes:$cp" "$root.FiddleExperiment" 913650535324 parity ;;
  vanilla) java -XX:-UsePerfData -Xmx512m -cp "$classes:$cp" "$root.VanillaParity" ;;
  bench)
    shift
    if [[ -v CPU ]]; then prefix=(taskset -c "$CPU"); else prefix=(); fi
    "${prefix[@]}" java -XX:-UsePerfData -Xms64m -Xmx128m -cp "$classes:$cp" "$root.FiddleExperiment" "$@" ;;
  *) printf 'usage: %s [parity|vanilla|bench [seed [reverse]]]\n' "$0" >&2; exit 2 ;;
esac
