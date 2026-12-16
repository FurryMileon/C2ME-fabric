# C2ME 26.4 · CPU worldgen review

[Source at `402268c8`](https://github.com/FurryMileon/C2ME-fabric/tree/402268c8d87180f78555f68725962b9dab86dde6) · [Just the v9 changes](https://github.com/FurryMileon/C2ME-fabric/compare/4711a9c5154ee6438dcb869a68d964ae1e41af4d...402268c8d87180f78555f68725962b9dab86dde6) · [All changes since .159](https://github.com/FurryMileon/C2ME-fabric/compare/26515dae26d9faf9f3f768efd3ec4833bf0e6482...402268c8d87180f78555f68725962b9dab86dde6) · [Reproduce](repro/README.md)

`c2me-opts-worldgen-kernels` was my experiment bundle. It compiled against Mojang names and added classes after Gradle remapped the mod. **I removed that step.** The changes below are in the usual C2ME modules. I split them up so you can review or reject individual ideas without taking the entire branch. GPT wrote the patches and test harness. No upstream PR is open for this series.

## Same workload, three builds

**The 32.86% gain is cumulative.** The cleaned-up v9 branch was slower than v8 in this run. I would review the patches individually, not take the whole series on the strength of the comparison with stock.

| Per-JVM mean | [C2ME .159](https://modrinth.com/mod/c2me-fabric/version/2OBXCS1e) | [v8](https://github.com/FurryMileon/C2ME-fabric/tree/e4f031dc40a4020d00be2b519140664b10ad5033) | v9 | vs .159 | vs v8 |
|:--|--:|--:|--:|--:|--:|
| FULL chunks/s | 416.99 | 570.66 | **554.01** | +32.86% | -2.92% |
| Process CPU ms/chunk | 17.37 | 12.70 | **13.21** | -23.96% | +4.04% |
| Allocated KiB/chunk | 4,232.97 | 2,586.66 | **2,590.19** | -38.81% | +0.14% |
| Sampled peak RSS MiB | 1,317.80 | 1,147.07 | **1,170.00** | -11.22% | +2.00% |
| Route A · FULL/s | 388.62 | 519.20 | **500.27** | +28.73% | -3.65% |
| Route B · FULL/s | 445.36 | 622.11 | **607.75** | +36.46% | -2.31% |

[All 18 runs](data/measurements.csv) · [Raw counters](data/runs) · [Test conditions](data/inputs.json)

Minecraft 26.4, normal Overworld, 7950X3D, eight logical CPUs, seven workers, 2 GiB heap, Java 25.0.5.1 and Fabric Loader 0.20.1. Same request driver and one build at a time, CPU native math on. No GPU, profiler, coverage agent, Lithium or Fabric API in timings. Each route used three fresh worlds and JVMs per build. Each JVM requested 567 warmup chunks, then 891 measured FULL chunks. The two routes have equal weight. Allocation is not retained memory.

The v8 and v9 ranges overlap on both routes. I kept all runs, including the 455.19 and 570.28 chunks/s v9 samples. This is a whole-build comparison, not a per-patch speed estimate.

## What changed

**Why the old link showed six commits.** I put most earlier work in one snapshot, then added five commits. The number in that post compared the *whole build* with .159. The [old measurements](https://github.com/FurryMileon/C2ME-fabric/tree/review/26.4-results-v8) put v8 at +1.59% over v7 in the short run. I should have made that distinction clear.

The source starts at [`677d7d88`](https://github.com/FurryMileon/C2ME-fabric/tree/677d7d8822fc3ce04de04a2a611d326e5487f7bc), before the snapshot. It builds with Yarn and `./gradlew :remapJar`. No extra JVM flags are required. The [FlowSched submodule](https://github.com/FurryMileon/FlowSched/commit/b3394715238b037f4581d44b14ef9872806fe7ba) points to source in a separate fork. The existing native math library is still optional.

### New work since v8

[Review just this part](https://github.com/FurryMileon/C2ME-fabric/compare/4711a9c5154ee6438dcb869a68d964ae1e41af4d...402268c8d87180f78555f68725962b9dab86dde6). These are ordered patches, not a promise that every commit can be cherry-picked on its own. Start with [tree faces](https://github.com/FurryMileon/C2ME-fabric/commit/382f50d7b079a74ac8cace8bc6195ca90133a37c) for a local change, or [noise faces](https://github.com/FurryMileon/C2ME-fabric/commit/0e953210b64da2320e2dc581248ee6ed94b2a890) for the cache lifetime and memory trade-off.

| Commit | Area | What to look at |
|:--|:--|:--|
| [`0e953210`](https://github.com/FurryMileon/C2ME-fabric/commit/0e953210b64da2320e2dc581248ee6ed94b2a890) | Shared noise faces | Reuse a face only when sampler, lattice, coordinates and scale match. Misses still pay the lookup cost. |
| [`382f50d7`](https://github.com/FurryMileon/C2ME-fabric/commit/382f50d7b079a74ac8cace8bc6195ca90133a37c) | Tree faces | Traverse transitions between filled and empty cells in order. Preserve edge callbacks rather than skipping neighbour updates. |
| [`f7b89fba`](https://github.com/FurryMileon/C2ME-fabric/commit/f7b89fba917b7acf1a4acdf74b8b4ea3e402319a) | Climate planes | Store Y-invariant inputs once per column when resolving quart biomes. |
| [`8c76c143`](https://github.com/FurryMileon/C2ME-fabric/commit/8c76c143ccaf63e7fdc27aa2ab4fdf0abae3eb68) | Disks / springs | Reduce redundant block probes for known vanilla targets. Keep the original write path. |
| [`8716e029`](https://github.com/FurryMileon/C2ME-fabric/commit/8716e029e53ab982d73fb7f5c3cfafcc854ca30e) | Geodes | Batch eligible noise reads inside one placement. Release the grid at the end of the feature. |
| [`0daaaf02`](https://github.com/FurryMileon/C2ME-fabric/commit/0daaaf02b64f9aaaa45ebffd964ba45023016fa8) | Empty fluids | Avoid repeated empty-fluid checks during terrain fill. Keep the section setter and its counters. |
| [`17a08d37`](https://github.com/FurryMileon/C2ME-fabric/commit/17a08d370168f29928e2e42373f1d13d9cf827a0) | Nearby sections | Cache addresses within the generation region, not block states. Only read four-bit storage for matching layouts. |
| [`c5330377`](https://github.com/FurryMileon/C2ME-fabric/commit/c53303773fb24bdb4d337f1531e04040bc31b80d) | Dependencies | Keep a fresh dependency array per request. Reuse only immutable entries for known statuses on platform threads outside low-memory mode. |
| [`402268c8`](https://github.com/FurryMileon/C2ME-fabric/commit/402268c8d87180f78555f68725962b9dab86dde6) | Compatibility | Honor `optimizeInterpolation` across the upscaler, ridges and veins. Decline the shortcut for foreign stacks and optional types that cannot be inspected. |

<details>
<summary>Earlier worldgen work, now split for review (19 commits)</summary>

| Commit | Area | What to look at |
|:--|:--|:--|
| [`25f73ce3`](https://github.com/FurryMileon/C2ME-fabric/commit/25f73ce382f716b28e342ad62466ba182e0cbbd6) | Shared checks | Check buffer ownership and transformed classes before a fast path. Foreign hooks can force a fallback. |
| [`212ba4e0`](https://github.com/FurryMileon/C2ME-fabric/commit/212ba4e0123017a61a5b16df3757c62fc88f258b) | Perlin dispatch | Retain C2ME’s C library and ISA selection. Use Java when a buffer, scale or legacy Y rounding is unsafe for an area call. Remove the competing volume handlers. |
| [`f3b55b62`](https://github.com/FurryMileon/C2ME-fabric/commit/f3b55b62f9433de6153c40648cf51a05bf221019) | Density grids | Fill repeated Y gradients once. Avoid expanding invariant planes and use a direct index for power-of-two strides. |
| [`2b3c0586`](https://github.com/FurryMileon/C2ME-fabric/commit/2b3c0586073577beb307299c362bb2b5956769ae) | Cave / shifted noise | Skip the capped branch only where the other term proves the result. Accumulate shifted octaves separately from their input. |
| [`52fc4ae0`](https://github.com/FurryMileon/C2ME-fabric/commit/52fc4ae0b91cafee999d8f4a02797b672c08965c) | Ridges | Evaluate aligned 4×8×4 interpolation cells from knots; fall back outside the recognized expression. |
| [`12537bf5`](https://github.com/FurryMileon/C2ME-fabric/commit/12537bf5abc387592d51f0d089df893be0a494b5) | Climate | Pack the search tree. Retain the previous leaf on ties. Retire the packed view before calling a custom metric. |
| [`57ccb1b9`](https://github.com/FurryMileon/C2ME-fabric/commit/57ccb1b9a4223073a0f90ec34d280810411ae5c6) | Biome offsets | Reuse corner offsets during chunk resolution without changing comparison order. |
| [`b08e57e7`](https://github.com/FurryMileon/C2ME-fabric/commit/b08e57e7fe7ce4b26e5c30b744409b3ee9ba9e36) | Materials | Fold known biome and height conditions at rule compilation. Keep opaque callbacks intact. |
| [`44988548`](https://github.com/FurryMileon/C2ME-fabric/commit/44988548fb23c064329efeb5bdf2f507d57ee977) | Large ore veins | Defer expensive fields until a matching material rule actually needs them. |
| [`3d054941`](https://github.com/FurryMileon/C2ME-fabric/commit/3d0549410115b52437aeacec33279ff004b64f6e) | Structures | Limit the affected grid without reordering pieces or junctions. Honor the existing structure option. |
| [`60f74592`](https://github.com/FurryMileon/C2ME-fabric/commit/60f74592356a0bea31aae9df9dca021ec72ed3f2) | Aquifers | Bound only the column-height search, where the fluid update flag is unused. Keep the existing aquifer gate. |
| [`e9076043`](https://github.com/FurryMileon/C2ME-fabric/commit/e907604309add3a4fa5e534ab12604806c755306) | Read region | Check owner and generation status before a direct proto-chunk read. Fetch palette and storage from one volatile snapshot. |
| [`4f00baed`](https://github.com/FurryMileon/C2ME-fabric/commit/4f00baed416ad12e2b6bc46e45aa6017634fcca3) | Palette lookup | Split common palette type profiles. Stop learning the last ID on packet input so duplicates resolve to the first ID. |
| [`ab0bb32e`](https://github.com/FurryMileon/C2ME-fabric/commit/ab0bb32eb01fe68460366efd4a0d26ef487014a5) | Ordinary ores | Walk touched columns in X/Z/Y order. Reuse bounded scratch and track the first acquired section without a hash table. |
| [`4c531c87`](https://github.com/FurryMileon/C2ME-fabric/commit/4c531c87d5e470f1f334142201cd193bf8083542) | Height search | Reject rectangles that cannot reach the requested height using live heightmap words. |
| [`e46d91c2`](https://github.com/FurryMileon/C2ME-fabric/commit/e46d91c2345d53f47e367abd4ef164cf1cea7ec9) | Placement chain | Forward single-output modifiers without building a list. Leave branches and RNG order intact. |
| [`22420ec5`](https://github.com/FurryMileon/C2ME-fabric/commit/22420ec5670ac1bbf7f65c2ededde7d2c49b40b3) | Sculk | Reuse addresses rather than states. Let replacement blocks and foreign callbacks use their own paths. |
| [`672a43fa`](https://github.com/FurryMileon/C2ME-fabric/commit/672a43fa496c81456f6b30c79d818369f6a81899) | Snow, lichen, dungeons | Reject impossible rooms and remove repeated searches without skipping shuffled directions or changing draws. |
| [`4711a9c5`](https://github.com/FurryMileon/C2ME-fabric/commit/4711a9c5154ee6438dcb869a68d964ae1e41af4d) | FlowSched pin | Use the [scheduler diff and test](https://github.com/FurryMileon/FlowSched/commit/b3394715238b037f4581d44b14ef9872806fe7ba). Skip already failed sentinel slots instead of completing them again. This can be reviewed separately. |

</details>

<details>
<summary>Already on the previous fork branch (11 commits beyond .159)</summary>

| Commit | Change |
|:--|:--|
| [`c4319e5b`](https://github.com/FurryMileon/C2ME-fabric/commit/c4319e5b4ca1fcabd819eec7ed83135817c62bb2) | Coordinate cold entity activation with the first simulation pass. The sync option stays off by default. |
| [`577dc1ce`](https://github.com/FurryMileon/C2ME-fabric/commit/577dc1ce37ad0b53b05effaa7ff3094314f633c9) | Forward a failed cached write to readers waiting on it. |
| [`1ffd79d3`](https://github.com/FurryMileon/C2ME-fabric/commit/1ffd79d31b4a0d072f5b4f320ad15333731631b9) | Fill worldgen lock targets directly. |
| [`c76c8cf1`](https://github.com/FurryMileon/C2ME-fabric/commit/c76c8cf11132a0e055a829f28274f8b8f610df4d) | Keep the disk payload when a neighbouring chunk asks for DISK during lighting. |
| [`31a7027d`](https://github.com/FurryMileon/C2ME-fabric/commit/31a7027db827076186d2adcbbaf6f74bd8fac4c4) | Avoid installing waiters for queries that can finish immediately. |
| [`0005befb`](https://github.com/FurryMileon/C2ME-fabric/commit/0005befb8fb08baa091195dac37a81eea6a4853f) | Delay building a post-processing region until a relevant block is found. |
| [`78ffc5b1`](https://github.com/FurryMileon/C2ME-fabric/commit/78ffc5b1b82b95f165424f5c37903d35f9b9b588) | Allocate the chunk-read retry chain only on failure. |
| [`9db0ef36`](https://github.com/FurryMileon/C2ME-fabric/commit/9db0ef36f8f7ccccd3298b021d2dd9ae56ab10b1) | Use region bounds and matching rows to narrow blending requests. |
| [`458d20db`](https://github.com/FurryMileon/C2ME-fabric/commit/458d20db48d075567e49bdae1eeb3dbe92991750) | Cache the thin beard contribution and skip distant pieces. Superseded by the structure patch below. |
| [`4a05d51d`](https://github.com/FurryMileon/C2ME-fabric/commit/4a05d51d7a41afe355ac7c7c760f378f307fa9a3) | Reuse the positional RNG for vertical gradients. |
| [`677d7d88`](https://github.com/FurryMileon/C2ME-fabric/commit/677d7d8822fc3ce04de04a2a611d326e5487f7bc) | Borrow density volumes from the active sampler. |

</details>

## What I checked

- Fresh recursive checkout, `:remapJar` and the FlowSched cancellation/reissue test. The test retains a lower ticket; it does not cover every downgrade or final-holder teardown race.
- Vanilla reference: 1,458 Overworld, 108 Nether and 108 End terrain snapshots. The 75 numeric records and 94 rim checks matched. The rim test also passed with native math disabled.
- Three fixed-order decoration runs: 1,064,366 terminal attempts. Placement order, RNG records, sampled blocks, biomes and selected metadata matched. The [per-feature tables](data/checks) differ in the number of block reads, as intended. A separate save/reopen check matched.
- 160,030 climate checks including equal distances; 24 sculk cases, 7,448 height cases, 22 ore cases, 172,032 palette writes, 317 tree-face cases and 23 placement chains. Also checked a separate configuration with Lithium 0.27.0 and Fabric API.
- [Path counters](data/checks/paths.txt): with foreign sampler hooks, both callbacks ran and the ridge and unshifted Perlin-face fast paths recorded zero calls. With interpolation, aquifer and structure shortcuts switched off, the seed-0 decoration trace still matched. Native downcalls were present when enabled and absent when disabled.

**Limits.** Fixed order tests do not establish parity for every parallel schedule, custom generator or mod pack. An earlier `lowMemoryMode=true` experiment saw a glow-lichen difference, also on stock .159 and v8. The cause is unresolved; I am not claiming a fix. Two synthetic buffer tests fail on .159 but pass on vanilla and v9. The [reproduction notes](repro/README.md) include both negative controls.

[56 paired digests](data/checks/comparisons.csv) · [JAR hashes and run order](data/inputs.json) · [Recalculate the table](summary.py)
