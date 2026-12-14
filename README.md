# C2ME 26.4 · second pass

[Code](https://github.com/FurryMileon/C2ME-fabric/tree/677d7d8822fc3ce04de04a2a611d326e5487f7bc) · [Diff against .159](https://github.com/FurryMileon/C2ME-fabric/compare/26515dae26d9faf9f3f768efd3ec4833bf0e6482...677d7d8822fc3ce04de04a2a611d326e5487f7bc) · [Reproduction commands](REPRODUCE.md) · [Raw results](data/)

This is a patch series for review, not an upstream PR. GPT-6.3 Astra wrote the code and the probes. The base is [RelativityMC `26515da`](https://github.com/RelativityMC/C2ME-fabric/commit/26515dae26d9faf9f3f768efd3ec4833bf0e6482). It still uses [upstream FlowSched `6be06c4`](https://github.com/RelativityMC/FlowSched/tree/6be06c4efe406f3a5e774dfcb7aa0e9733ffc4ff).

## What changed after feedback

- **Dependencies:** no reuse of a holder's dependency array, no indexing into a neighbour grid. [The remaining change](https://github.com/FurryMileon/C2ME-fabric/commit/1ffd79d31b4a0d072f5b4f320ad15333731631b9) allocates a private lock array of the final length.
- **Storage:** [one changed branch in `read0`](https://github.com/FurryMileon/C2ME-fabric/commit/577dc1ce37ad0b53b05effaa7ff3094314f633c9) instead of the write, flush and shutdown rewrite. A read waiting on failed NBT now receives the original error rather than retrying the same failed future inline. Both a waiting read and a later read failed as expected; a fresh write and read on that position then succeeded. This does **not** make an acknowledged write durable.
- **Worldgen:** dropped the mixed-biome and density fill replacements. No sequence-rule rewrite or partial column clearing. The palette work is in [a separate Lithium fork PR](https://github.com/FurryMileon/lithium/pull/1), not here.

## What I would review first

**[DISK reissue](https://github.com/FurryMileon/C2ME-fabric/commit/c76c8cf11132a0e055a829f28274f8b8f610df4d).** A neighbour can ask for exactly `DISK` while the previous downgrade waits for lighting. The release drops the chunk and reloads it, even though it's needed again. In the [controlled server test](repro/checks/disk/src/Disk.java), both builds delivered both callbacks and eventually removed the holder. Only the new build retained the original payload during reissue. This is unnecessary work, not evidence of lost items.

**[Cold entity activation](https://github.com/FurryMileon/C2ME-fabric/commit/c4319e5b4ca1fcabd819eec7ed83135817c62bb2).** Adapted from ishland's [3ab933f](https://github.com/RelativityMC/C2ME-fabric/commit/3ab933f2d9d65fd9246a84bfd80f53370416ffaf) and [bb73e39](https://github.com/RelativityMC/C2ME-fabric/commit/bb73e39707e928bf6cb191c51d4a6101357e50d2). Off by default. To enable it:

```toml
[chunkSystem]
syncEntityManager = true
```

For a cold chunk targeting entity ticking, finishing entity I/O isn't enough. The saved repeater can be overdue by the time all the neighbours arrive. If the first block and entity passes run in the same tick, the trapdoor opens before the pearl can collide with it. Patch 01 uses the existing inbox stage, keeps the original scheduled deadlines and waits for the first entity pass before admitting block simulation. The command implementation is unchanged. A chunk already ticking blocks does not restart that wait when promoted.

One returning player, 12 owner-linked pearls, one saved repeater tick per chamber. Each process restarted from a copy of the same vanilla save. At the 105-tick checkpoint:

| Server | Player teleported | Loaded pearls left |
|:--|:--:|--:|
| Vanilla 26.4 | Yes | 0 |
| [C2ME .159](https://modrinth.com/mod/c2me-fabric/version/2OBXCS1e) | No | 12 |
| Revision, default | No | 12 |
| Revision, sync on, two runs without the observer | Yes in both | 0 in both |

The [separate trace](data/chamber-events.json) records a hit **before** the repeater in all 12 chambers. For example, in chunk X=512, the first collision was at game time 73 and the repeater ran at 74. The [single real throw](repro/checks/cases/natural.py) is timing-sensitive: it worked on the release this time, missed on the default revision, and worked on both sync-on reruns. No general guarantee about load timing follows from those trials.

[Game observations](data/game.json) · [Error injection and save ordering](data/io-faults.json) · [Companion mods](data/integration.json)

## Measurements against the release

Normal Overworld, seed `20261212`, Ryzen 9 7950X3D, Java 25.0.5.1, 8 logical processors visible, 4 C2ME workers, 2 GiB heap. These are new measurements of **all 11 commits together**, not results from the older branch. Sync was off for generation. No Lithium or Fabric API in these runs.

| Mode | Build | FULL chunks/s ↑ | CPU ms/chunk ↓ | KiB allocated/chunk ↓ | Peak RSS MiB ↓ |
|:--|:--|--:|--:|--:|--:|
| Standard | Release | 320.0 | 19.30 | 4,517 | 1,265 |
| Standard | Revision | **338.2** | 18.32 | **3,811** | 1,308 |
| Low memory | Release | 279.5 | 24.80 | 9,690 | 1,245 |
| Low memory | Revision | **297.1** | 22.53 | **9,010** | 1,397 |

Four pairs of JVMs per mode, 891 measured targets per JVM. The paired change in throughput was **+5.7%** in standard mode (95% interval +2.4% to +9.1%) and **+6.4%** in low-memory mode (−0.1% to +13.2%). The latter is inconclusive. These estimates use paired log ratios, not individual chunks as samples.

**Fewer allocations did not translate into lower peak RSS.** With 648 holders and a separate 768 MiB heap, one post-GC measurement per build gave 260.3 vs 260.6 MiB in standard mode and 242.1 vs 241.1 MiB in low-memory mode.

### Cold activation at 20 TPS

Elapsed time until **all** saved item entities had ticked. Each of the six blocks used a new JVM for each build in a different order, replaying the same world. The CPU column covers both layouts and the final flush.

| Build | 49 adjacent | 9 scattered | Series CPU |
|:--|--:|--:|--:|
| Release | 123.4 ms | 133.2 ms | 11.24 s |
| Revision, default | 138.3 ms | 134.7 ms | 11.35 s |
| Revision, sync on | 118.6 ms | 139.6 ms | 11.35 s |

The default revision was slower on adjacent loads in this series. A separate four-pair repeat gave **136.9 ms release vs 136.7 ms revision**. Both sets are included. I wouldn't promise a latency win. With sync on, every measured group ticked in the first observed ready frame; there was no consistent extra tick on this workload.

[Recompute](summary.py) · [Per-JVM results and paired intervals](data/measured.json) · [Generation](data/generation/) · [Activation](data/activation/) · [Repeat](data/repeat/) · [Heap](data/heap/)

## Individual patches

| Commit | Scope |
|:--|:--|
| [01 · Cold entity activation](https://github.com/FurryMileon/C2ME-fabric/commit/c4319e5b4ca1fcabd819eec7ed83135817c62bb2) | Opt-in. Wait for the actual inbox read before FULL, keep scheduled ticks and block entities behind the initial entity pass for a cold level-31 target, and cancel that wait if the target drops. |
| [02 · Failed cached reads](https://github.com/FurryMileon/C2ME-fabric/commit/577dc1ce37ad0b53b05effaa7ff3094314f633c9) | Replace an inline recursive retry with exceptional completion of the affected read. No change to write receipts, flush, or shutdown. |
| [03 · Lock targets](https://github.com/FurryMileon/C2ME-fabric/commit/1ffd79d31b4a0d072f5b4f320ad15333731631b9) | Fill the final `LockToken[]` in the same X/Z order. Each request owns its array. |
| [04 · DISK reissue](https://github.com/FurryMileon/C2ME-fabric/commit/c76c8cf11132a0e055a829f28274f8b8f610df4d) | Cancel a pending downgrade when the returning ticket asks for exactly DISK, not just higher levels. |
| [05 · Immediate holder reads](https://github.com/FurryMileon/C2ME-fabric/commit/31a7027db827076186d2adcbbaf6f74bd8fac4c4) | Check the same future under the holder monitor, without attaching a listener to answer a non-blocking question. |
| [06 · Post-processing](https://github.com/FurryMileon/C2ME-fabric/commit/0005befb8fb08baa091195dac37a81eea6a4853f) | Look up the nine neighbours only when a flowable fluid or a mushroom actually needs a region. |
| [07 · Read retries](https://github.com/FurryMileon/C2ME-fabric/commit/78ffc5b1b82b95f165424f5c37903d35f9b9b588) | Construct the timer and retry pipeline only after the first failure. Keep the original backoff, fallback and suppressed errors. |
| [08 · Blending](https://github.com/FurryMileon/C2ME-fabric/commit/9db0ef36f8f7ccccd3298b021d2dd9ae56ab10b1) | Size the input list by region, not by chunk. Search clipped rows of existing masks. No new storage cache or region-file admission path. |
| [09 · Structure weights](https://github.com/FurryMileon/C2ME-fabric/commit/458d20db48d075567e49bdae1eeb3dbe92991750) | Use a 54 KiB table built by the vanilla function for thin beards and junctions. Skip pieces past their horizontal support; leave bulk sampling intact. |
| [10 · Vertical gradients](https://github.com/FurryMileon/C2ME-fabric/commit/4a05d51d7a41afe355ac7c7c760f378f307fa9a3) | Reuse the per-predicate positional random for vanilla Xoroshiro with a nonzero high seed. Keep the original call for other splitters and the all-zero constructor edge. |
| [11 · Surface buffers](https://github.com/FurryMileon/C2ME-fabric/commit/677d7d8822fc3ce04de04a2a611d326e5487f7bc) | Borrow up to four volumes from the active sampler pool. Keep them until the sampler closes, not just until construction finishes. Restrict borrowing to the owning thread and sampling context. |

<details>
<summary><strong>Correctness checks, compatibility and remaining risks</strong></summary>

- The pre-decoration block and biome hashes matched in **405/405** target chunks in both modes. [Numerical checks](data/worldgen-checks.json): 27,302,868 density samples compared by raw float bits, 491,520 biome positions, 375,435 gradient decisions including the zero-state edge and legacy factory, 4,489 blending windows including negative region boundaries. [Final chunk hashes](data/after-decoration.json) varied across runs of the release itself. This is not a claim of identical decorated worlds.
- In the normal verification run the surface sampler borrowed 1,986 volumes, reused 1,765, and returned all 1,986. The observer also checked that a foreign sampling context kept independent data. A mod retaining a provider past the lifetime of its own noise sampler is outside this test.
- [Retry probe](repro/bench/RetryProbe.java): the original and revised operators matched for 0, 1, 3 and 5 retries, cancellation during backoff, error order, recovery and the async-to-vanilla fallback. A successful `Single.just(73)` with the policy and `blockingGet()` allocated a median of **1,440 → 144 bytes** on the calling thread in this local probe. That's operator overhead, not the cost of reading a chunk.
- [Holder probes](data/probes.txt) exercised 1,000 ticket cancellations and reissues. The separate synthetic `MARK_BROKEN` cases still produced pending futures with the stock FlowSched pin; this series does not address them.
- The [unload probe](repro/checks/probe/source/UnloadProbe.java) recovered all 96 saved paper stacks with the original UUIDs and counts, including 32 retracked before unloading. There were no retained hidden UUIDs. Additional cases cover an in-flight piston across a chunk border, dropper and lamp deadlines, portals, logout, `saveAll` before tracking, and a ticket changing **31 → 45 → 32** during an unfinished read.
- Separate server runs checked a villager's UUID, workstation and inventory contents after unload and restart with release Lithium 0.27.0 and Fabric API 0.169.3, and with [the Lithium palette patch](https://github.com/FurryMileon/lithium/commit/9f19ce88d4724a80d4c8eafccee980e24e4c7a39). No companion mods were used for throughput measurements.

</details>
