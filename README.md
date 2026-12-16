# C2ME · CPU world generation on Minecraft 26.4

[Source](https://github.com/FurryMileon/C2ME-fabric/tree/e4f031dc40a4020d00be2b519140664b10ad5033) · [v7 → v8 diff](https://github.com/FurryMileon/C2ME-fabric/compare/1d8f256191a0dd43a10cce00c97fdafe25a4c900...e4f031dc40a4020d00be2b519140664b10ad5033) · [Full diff from .159](https://github.com/FurryMileon/C2ME-fabric/compare/26515dae26d9faf9f3f768efd3ec4833bf0e6482...e4f031dc40a4020d00be2b519140664b10ad5033) · [Reproduce](REPRODUCE.md) · [All 26 runs](data/measurements.csv)

**v8 averaged 564 FULL chunks/s, up from 421 on the public release.** Most of that gain was already in v7. The clearest change since v7 was lower allocation per chunk. On the slower route, throughput barely moved.

This is an experimental patch series for review in a fork. GPT wrote the changes and test harness. The figures below compare the complete builds. They do not isolate the effect of any one patch.

## Stock C2ME vs. the fork

| Primary comparison | [Stock .159](https://modrinth.com/mod/c2me-fabric/version/2OBXCS1e) | [v7](https://github.com/FurryMileon/C2ME-fabric/tree/1d8f256191a0dd43a10cce00c97fdafe25a4c900) | v8 | v8 vs. stock | v8 vs. v7 |
|:--|--:|--:|--:|--:|--:|
| FULL chunks/s ↑ | 420.91 | 555.30 | **564.13** | **+34.03%** | +1.59% |
| Process CPU ms/chunk ↓ | 17.28 | 12.99 | **12.90** | −25.36% | −0.72% |
| Java allocation KiB/chunk ↓ | 4,241.58 | 2,963.59 | **2,611.53** | −38.43% | −11.88% |
| Mean sampled peak RSS MiB ↓ | 1,277.19 | 1,158.68 | **1,146.08** | −10.27% | −1.09% |

Normal Overworld, fresh server and world per run. Ryzen 9 7950X3D, eight logical CPUs, seven C2ME workers, 2 GiB heap, Java 25.0.5.1, Fabric Loader 0.20.1. The timed runs used the same request driver plus one build. Native CPU math stayed enabled. No GPU, Lithium, Fabric API, profiler or diagnostic mods in the timing runs.

### How much did the route matter?

| FULL chunks/s | Stock .159 | v7 | v8 | v8 vs. v7 |
|:--|--:|--:|--:|--:|
| A · seed `20261212` | 396.81 | 518.03 | 519.52 | +0.29% |
| B · seed `-635145482793551` | 445.00 | 592.57 | 608.74 | +2.73% |
| A · longer window | — | 503.66 | 525.81 | +4.40% |
| B · longer window | — | 637.48 | 661.92 | +3.83% |

The primary series used three JVMs per build per route, each measuring 891 requested FULL chunks after 567 warmup chunks. The longer series used two JVMs per build per route and 1,944 measured chunks after 810 warmup chunks. Stock was **not** retested in the longer series. Its mean was 570.57 for v7 and 593.86 for v8. Neither series averaged 600 on v8.

Each JVM contributes one rate to the arithmetic mean. Pooling elapsed time instead gives 419.39, 552.62 and 560.43 FULL chunks/s in the primary series. RSS is the largest process sample during each measurement interval, averaged across runs. Allocation is not retained memory. Small differences should be treated as descriptive: only three primary runs per route, and the [individual rates overlap](data/measurements.csv).

## What to review

The [previous branch](https://github.com/FurryMileon/C2ME-fabric/tree/677d7d8822fc3ce04de04a2a611d326e5487f7bc) supplies the base. The [v7 snapshot](https://github.com/FurryMileon/C2ME-fabric/commit/1d8f256191a0dd43a10cce00c97fdafe25a4c900) adds the climate search, density and surface rules, native sampling, aquifer and decoration work used as the control. These are the v8 changes:

| Patch | What changed | Evidence / trade-off |
|:--|:--|:--|
| [FlowSched](https://github.com/FurryMileon/C2ME-fabric/blob/e4f031dc40a4020d00be2b519140664b10ad5033/c2me-opts-worldgen-kernels/FlowSched/holder.patch) | Ignore the already failed `UNLOADED_FUTURE` by identity before allocating the completion list. Real waiters still receive completion. | In two [instrumented windows](data/scheduler/aggregate.json), v7 built 1,078,617 flush lists containing 10,174,635 sentinel entries and no real entries. v8 built zero. The downgrade path still handled 18,505 real entries. These are counts, not a speed estimate. |
| [Ore placement](https://github.com/FurryMileon/C2ME-fabric/commit/e48ab1909b2b0cff23d6a9a29fa3c9d1ad667554) | Reuse a bounded set of primitive arrays per thread. A nested call cannot borrow the active arrays. | Fewer allocated bytes. The [isolated timings](data/isolated/) include a slow v8 JVM, so I would not claim a consistent CPU win for geometry. |
| [Height and sculk reads](https://github.com/FurryMileon/C2ME-fabric/commit/fa6d2d7fa4ffc0a09feeecd2f59b62ad48698b26) | Reject impossible ore height ranges from live packed height words. Reuse section addresses for sculk, never cached block states. Keep the original spread predicate for replacement blocks. | [Seed 0](data/diagnostics/h-v8/proof.txt): 233,449 of 293,591 height checks rejected early. [With Lithium and Fabric API](data/diagnostics/with-lithium/proof.txt), the guarded height and sculk paths stayed off. |
| [Palette hint](https://github.com/FurryMileon/C2ME-fabric/commit/9af408aa90495ac03b327b9215788c4aeb90799a) | Stop learning the last ID once packet decoding starts. Reentrant lookup during a read can otherwise remember the wrong duplicate. | [Decoder test](data/verification/actual-v8/v8/tests.txt): after `[A, B]` becomes `[B, B]`, lookup returns the first ID, `0`. |

The direct section writer and the extra cursor movement masks were left out. Avoiding palette lookups did not pay off in the full runs, and bypassing `setBlockState` would make other mods' bookkeeping harder to preserve.

## What matched vanilla

- **Terrain:** 1,458 Overworld, 108 Nether and 108 End chunk snapshots matched the recorded reference. [Hashes](data/verification/hashes.csv)
- **Decoration:** with order fixed, the recorded feature order, RNG traces, block/biome digests and selected metadata matched on three seeds. The counters cover 1,064,366 terminal attempts. [Per-feature counts](data/features.csv) · [Recorder](repro/decorprobe/gen/)
- **Edge cases:** 24 sculk scenarios including live section replacement, 7,448 height cases, 22 ore cases and 172,032 palette writes. Separate runs covered [Lithium](data/verification/actual-lithium/), [foreign callbacks](data/verification/actual-hooks/), [native math disabled](data/verification/actual-reserve/) and [ticket cancellation and reissue](data/scheduler/cycles.txt).

**Parallel generation was not deterministic**, even across repeats of stock C2ME. Seven coordinates had stable but different hashes between v8 and at least one control over three repeats. Replaying all seven within 462 chunks in a fixed order matched vanilla. That check cannot rule out a scheduling-dependent difference. [Free-order comparisons and replay coordinates](data/results.json) · [Raw timing inputs](data/throughput/)

The results cover the recorded observations, not all saves or mod combinations. This is a generation benchmark, not a TPS or player-capacity test.
