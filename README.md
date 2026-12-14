# C2ME 26.4 · Chunk loading and generation

**[Code branch](https://github.com/FurryMileon/C2ME-fabric/tree/review/26.4-chunks)** · [All 14 commits](https://github.com/FurryMileon/C2ME-fabric/commits/453f20aa4c0cd4a91c6fd13ed6d6ba561a9c8c3b/) · [Combined diff](https://github.com/FurryMileon/C2ME-fabric/compare/26515dae26d9faf9f3f768efd3ec4833bf0e6482...453f20aa4c0cd4a91c6fd13ed6d6ba561a9c8c3b) · [Run the tests](REPRODUCE.md)

If you only want to look at the pearl issue, start with **[01 · Entity activation](https://github.com/FurryMileon/C2ME-fabric/commit/fd24918f0c5611108255d4d4f4bb401dec43ac3c)**. It builds on [upstream `26515da`](https://github.com/RelativityMC/C2ME-fabric/commit/26515dae26d9faf9f3f768efd3ec4833bf0e6482) with the original FlowSched. I tested that commit on its own. It leaves `/execute if loaded` alone.

This is a review branch. I used GPT-6.3 Astra to write all the changes and the test harness. The results below are from dedicated servers. The code still needs human review, especially around compatibility and save failures.

## What changed in game

A one-redstone-tick repeater has a pending update when the server saves. After restart it can open a trapdoor **before the returning pearl gets its first collision check**. The player then stays at spawn. Chunk loading order is timing-sensitive, so this is a reproducible contraption failure on this setup, not a general guarantee about vanilla timing.

One player, 12 stasis chambers, the same saved world for each comparison. The check ran 105 game ticks after the player rejoined.

| Server | Player teleported | Loaded pearls remaining |
|:--|:--:|--:|
| Vanilla 26.4 | Yes | 0 |
| [C2ME release](https://modrinth.com/mod/c2me-fabric/version/2OBXCS1e) | No | 12 |
| Patch 01 only, sync off | No | 12 |
| **Patch 01 only, sync on** | **Yes** | **0** |
| Full branch, sync off | No | 12 |
| **Full branch, sync on** | **Yes** | **0** |

[Fresh builds and observations](game/isolated-builds.json) · [Console run](console/results.json) · [Automated test](checks/cases/repeater.py) · [Normally thrown pearl](checks/cases/natural.py)

The console setup also reproduced on a world created with the release. The normally thrown pearl was less reliable. A count of zero means the selector found no **loaded** pearls. It does not prove that every chamber fired.

<details>
<summary><strong>Reproduce with server commands</strong> · no test mod or data pack</summary>

Use a disposable superflat 26.4 server, with one player near spawn in the Overworld. Run these in the server console. The setup replaces blocks in 12 distant chunks.

```mcfunction
effect give @a minecraft:resistance infinite 4 true
forceload add 8200 24 11016 24
```

Wait for the chunks to finish loading. Run each line below once. The last command must report **12**.

```mcfunction
tick freeze
summon ender_pearl 8200.5 80.94 24.5 {Tags:["c2p"],Motion:[0d,0.25d,0d]}
execute at @e[tag=c2p] run summon ender_pearl ~256 ~ ~ {Tags:["c2p"],Motion:[0d,0.25d,0d]}
execute at @e[tag=c2p] run summon ender_pearl ~512 ~ ~ {Tags:["c2p"],Motion:[0d,0.25d,0d]}
execute at @e[tag=c2p] run summon ender_pearl ~1024 ~ ~ {Tags:["c2p"],Motion:[0d,0.25d,0d]}
execute positioned 8200 81 24 at @e[tag=c2p,sort=nearest,limit=4] run summon ender_pearl ~2048 ~ ~ {Tags:["c2p"],Motion:[0d,0.25d,0d]}
execute if entity @e[tag=c2p]
```

Keep the game frozen. Do not log out before `stop`.

```mcfunction
execute at @e[tag=c2p] run fill ~-3 ~-20 ~-3 ~3 ~ ~3 stone
execute at @e[tag=c2p] run setblock ~ ~-20 ~ soul_sand
execute at @e[tag=c2p] run fill ~ ~-19 ~ ~ ~ ~ bubble_column[drag=false]
execute at @e[tag=c2p] run setblock ~ ~1 ~ oak_trapdoor[facing=east]
execute at @e[tag=c2p] run setblock ~-1 ~1 ~ repeater[facing=west,delay=1]
execute at @e[tag=c2p] run setblock ~-2 ~1 ~ redstone_block
execute as @e[tag=c2p] run data modify entity @s Owner set from entity @p UUID
forceload remove 8200 24 11016 24
save-all flush
stop
```

Copy the stopped world for each configuration. Start a fresh process, rejoin as the same player, wait about five seconds at 20 TPS and check:

```mcfunction
execute if entity @e[tag=c2p]
data get entity @p Pos
```

No match is the zero case. The teleport destination is near a chamber at Y ≈ 81, far from spawn. [Plain command list](console/setup.txt)

</details>

### How this differs from `fix/sync-entity-manager`

The two patches put the wait on opposite sides of the same transition.

| | [ishland’s `3ab933f`](https://github.com/RelativityMC/C2ME-fabric/commit/3ab933f2d9d65fd9246a84bfd80f53370416ffaf) · 1.21.11 | [Patch 01](https://github.com/FurryMileon/C2ME-fabric/commit/fd24918f0c5611108255d4d4f4bb401dec43ac3c) · 26.4 |
|:--|:--|:--|
| Loading | `ServerAccessible` starts the read, ticks the entity manager and [waits for its read future](https://github.com/RelativityMC/C2ME-fabric/blob/3ab933f2d9d65fd9246a84bfd80f53370416ffaf/c2me-rewrites-chunk-system/src/main/java/com/ishland/c2me/rewrites/chunksystem/common/statuses/ServerAccessible.java#L77-L98) before completing the `FULL` transition. | The chunk can reach `FULL` first. For a cold promotion to `ENTITY_TICKING`, wait to notify the entity manager until that promotion is ready. Only the data read can start early. |
| Unloading | Leaving `FULL` [waits for entity unload](https://github.com/RelativityMC/C2ME-fabric/blob/3ab933f2d9d65fd9246a84bfd80f53370416ffaf/c2me-rewrites-chunk-system/src/main/java/com/ishland/c2me/rewrites/chunksystem/common/statuses/ServerAccessible.java#L182-L218) when pending. | No unload barrier. Drop speculative reads and revisit a hidden chunk when its pending entity data arrives. |

The [follow-up `bb73e39`](https://github.com/RelativityMC/C2ME-fabric/commit/bb73e39707e928bf6cb191c51d4a6101357e50d2) removes a warning for empty chunks whose read is already complete. It does not change the wait.

I reviewed that branch after the tests. I haven’t run it or ported it to 26.4. **Patch 01 does not guarantee that entity data has arrived when `FULL` completes.** The chamber test asks whether the player teleports, not whether the two approaches provide the same guarantee. The numbers below compare against the release, not against ishland’s branch.

### Why the option is off by default

```toml
[chunkSystem]
syncEntityActivation = true
```

For a cold chunk requested for entity ticking, patch 01 can start the entity read while the neighbours load. It waits to publish tracking until the requested level is ready. It checks that the completion still belongs to the current promotion and reconciles ticket drops. Block-only targets do not wait for entities. Low-memory mode skips speculative reads.

A separate test measured time until **all saved test entities ticked once**. The full branch was tested both ways. Sync can cost an extra game tick.

| Cold load | Release | Branch · off | Branch · on |
|:--|--:|--:|--:|
| 49 adjacent chunks | 147 ms | 131 ms | 154 ms |
| 9 scattered chunks | 153 ms | 153 ms | 201 ms |
| Visible before entity ticking | 171 / 348 | 124 / 348 | **0 / 348** |

[Per-run data](normal/) · [Timing and visibility](activation-detail.txt) · [Probe](bench/Activation.java)

## Generation vs the released build

Baseline: [Modrinth 0.4.2-alpha.0.159+26.4](https://modrinth.com/mod/c2me-fabric/version/2OBXCS1e). The **full branch** includes the FlowSched change in 14. Entity sync was **off**. No individual commit gets credit for the combined gain.

| Metric | Release | Full branch | Change |
|:--|--:|--:|--:|
| **FULL chunks/s** | 316.5 | 382.1 | **+20.7%** |
| Process CPU, ms/chunk | 19.88 | 17.63 | −11.3% |
| Allocations, KiB/chunk | 4,463 | 3,579 | −19.8% |
| Peak RSS, MiB | 1,270 | 1,257 | −1.0% |
| **Low-memory FULL chunks/s** | 276.1 | 335.7 | **+21.6%** |
| Low-memory allocations, KiB/chunk | 10,048 | 5,105 | −49.2% |
| Low-memory peak RSS, MiB | 1,283 | 1,306 | +1.7% |

> [!NOTE]
> The server allocated fewer bytes per chunk. It did **not** retain half as much RAM. Peak RSS ranges overlap. In a separate [648-holder heap check](mem/), post-GC usage was 259 vs 260 MiB normally and 237 vs 238 MiB in low-memory mode.

Normal Overworld, seed `20261212`, Java 25, Fabric Loader 0.20.1, 8 logical CPUs visible to the JVM, 4 C2ME workers, 2 GiB heap. Four processes per standard build, two per low-memory build. Each process measured 891 FULL targets after warmup. This measures generation throughput, not player capacity or TPS.

[Mean and range](generation.txt) · [Raw measurements](rates/) · [Run order](run-summary.json) · [Recompute the tables](REPRODUCE.md#check-the-recorded-results)

## Review by commit

Each number opens a scoped diff. The table follows commit order. The first 13 build with upstream FlowSched; 14 changes only the submodule source and pin for the combined measurement.

| Chunk system | Change | What to check |
|:--|:--|:--|
| [01 · Activation](https://github.com/FurryMileon/C2ME-fabric/commit/fd24918f0c5611108255d4d4f4bb401dec43ac3c) | Let tracking follow the requested level on cold loads. | Reissued tickets, nested callbacks, block-only targets and the cost above. |
| [02 · Unload](https://github.com/FurryMileon/C2ME-fabric/commit/82d7e8a5de2bca7f6ed35be2d205e9d9360c7624) | Cancel unload when a neighbour requests exactly `DISK` while lighting is pending. | The live payload must survive and release its tickets once. |
| [03 · Holder reads](https://github.com/FurryMileon/C2ME-fabric/commit/4b25830857a7ef37c603de68bc23f98109af061f) | Inspect completed futures under the holder monitor instead of building wrappers. | A visible status may still have a pending or failed future. |
| [04 · Dependencies](https://github.com/FurryMileon/C2ME-fabric/commit/f9e68fe57ab0f19c939c137c2baefd560bacd2a3) | Reuse fixed neighbour grids and existing positions. Fill the lock array directly. | Loading and generation can require different radii. |
| [05 · Lazy regions](https://github.com/FurryMileon/C2ME-fabric/commit/ff2cb3059a1a422d893df0d8d11ca74e5293f804) | Defer neighbour lookups until post-processing needs the region. | Keep fluid checks and No-Tick View Distance behaviour. |

| Generation and allocation | Change | What to check |
|:--|:--|:--|
| [06 · Terrain buffers](https://github.com/FurryMileon/C2ME-fabric/commit/4f19b23d27d87b034ef18364273d8e24b5583c95) | Reuse up to four sample volumes per worker within a terrain build. Clear only the used part of a previous column. | Up to 1.5 MiB of retained float storage per worker. Check nested and exceptional exits. |
| [07 · Palettes](https://github.com/FurryMileon/C2ME-fabric/commit/351a7de69042fda33ea4ab00f9c00a7dd37370ac) | Reuse counts and packing scratch on supported layouts. | Preserve reduction order and avoid lending live indices twice. The mixin stays off with Lithium. |
| [08 · Density fills](https://github.com/FurryMileon/C2ME-fabric/commit/666bc7ad6dc962aad438a0cf9c4eb3f20b46de7b) | Specialize gradients and range selection on supported grids. | Coordinate order, bounds and the generic sampler fallback. |
| [09 · Mixed biomes](https://github.com/FurryMileon/C2ME-fabric/commit/23ea0dd55457f908dca45ec82fb991a018e70a4c) | Reuse per-axis contributions when evaluating the corners of a cell. | Ties, negative coordinates and nested calls. |
| [10 · Surface rules](https://github.com/FurryMileon/C2ME-fabric/commit/c056bb8b66b43920cf2a636ebdb62a14d5c071c7) | Fold conditions resolved by the biome set or height interval. | Keep the first matching rule and preserve unknown conditions. |
| [11 · Structures](https://github.com/FurryMileon/C2ME-fabric/commit/1346784ffe0662708fdb665d16079c712f090a0c) | Accumulate structure weights over clipped unit-grid volumes. | Closest overlap with [#552](https://github.com/RelativityMC/C2ME-fabric/pull/552#issuecomment-4777155943). Needs an isolated cost/benefit decision. |

| Storage and scheduling | Change | What to check |
|:--|:--|:--|
| [12 · Write lifecycle](https://github.com/FurryMileon/C2ME-fabric/commit/577ab082dec0b317f42310670ee694088975349a) | Propagate write failures and drain accepted work on close. Continue saving other worlds if a shutdown flush fails. | A receipt acknowledges preparation, not durability. [Failure injection](failures/storage-false.txt). |
| [13 · Blending scans](https://github.com/FurryMileon/C2ME-fabric/commit/00f7465aa41ca6503d806751c64a46d6290c5466) | Consider on-disk and pending positions before requesting per-chunk scans. | Uses 12. Fall back to a full scan if metadata is unavailable. |
| [14 · Scheduler pin](https://github.com/FurryMileon/C2ME-fabric/commit/453f20aa4c0cd4a91c6fd13ed6d6ba561a9c8c3b) | [FlowSched source diff](https://github.com/FurryMileon/FlowSched/commit/1e25183d9143601346a063d7ab9c6083a29af79d): reuse the ticket lookup and skip the diff for identical dependency arrays. | [Stop at 13](https://github.com/FurryMileon/C2ME-fabric/tree/00f7465aa41ca6503d806751c64a46d6290c5466) to retain the upstream dependency. The fork URL is only for review. |

<details>
<summary><strong>Overlap with earlier proposals</strong></summary>

- **Structures:** [#552](https://github.com/RelativityMC/C2ME-fabric/pull/552/files) also clipped structure influence. That patch filtered candidates in `sample` and changed feature selection. Patch 11 changes volume filling and retains accumulation order. It does not change feature selection. The parity and maintenance concerns still apply.
- **Buffers:** the old [scoped terrain pool](https://github.com/RelativityMC/C2ME-fabric/commit/2ca60a1a8d032dda4e3f7f6ce8366cde337fcaf9) preceded the [26.4 port](https://github.com/RelativityMC/C2ME-fabric/commit/afc4e56ec7d2ae1546744dc13cfa5314985aa127). Patch 06 uses `buildTerrainSync` and `DensityProvider.populate`. It does not recycle caller-provided DFC coordinates ([#554](https://github.com/RelativityMC/C2ME-fabric/pull/554#issuecomment-4777093242)) or share a compressor ([#544](https://github.com/RelativityMC/C2ME-fabric/pull/544#issuecomment-4666890224)). The main question is whether a surface rule can retain a buffer after the build returns.
- **Pearls:** [#374](https://github.com/RelativityMC/C2ME-fabric/issues/374#issuecomment-2452933974) involved a fishing bobber ticking too long after the player left. Here the pearl starts too late after a restart. The two cases involve different ticket transitions.

</details>

## What the checks establish

- [Terrain snapshots](terrain-comparison.txt) matched before decoration for 648 target chunks. [Numeric checks](exact/next-a/oracles.txt) covered 27,302,868 raw density samples and 491,520 biome positions. [Post-decoration hashes](post-feature-comparison.txt) varied even between runs of the release. These tests do not establish identical final worlds for every seed or data pack.
- [Server cases](game/) cover the chamber, scheduled redstone, save/reload, unload and ticket changes. [Storage checks](storage/) include a separate Lithium and Fabric API run. The [write test](failures/storage-false.txt) covered 240 overlapping writes, cancellation, reopen and a failed first-world flush. This is not a general modpack compatibility claim.
- The activation-only, upstream-FlowSched and full revisions built with `:remapJar`. The [full rebuild](game/isolated-builds.json) matched the measured JAR for all 3,718 class entries and 21 mixin configurations, including nested JARs. Build version metadata differs after splitting commits.

[Reproduce locally](REPRODUCE.md) · [Input hashes](inputs.sha256) · [Scheduler checks](futures.txt) · [Profile summaries](profiles/)
