# libdeflate 1.27

Selected x86-64 compressor sources from [Eric Biggers’ libdeflate](https://github.com/ebiggers/libdeflate/tree/d168ceba9e89e6db03f463dfb0b05e1cf5dd2cf3), tag v1.27, commit `d168ceba9e89e6db03f463dfb0b05e1cf5dd2cf3`.

Copyright 2016 Eric Biggers and 2024 Google LLC. Distributed under the MIT license in [COPYING](COPYING). Individual files carry additional notices. The native module packages the same license under `META-INF/licenses/libdeflate.txt`.

## Local changes

- `region_zlib.c` includes the compressor, Adler-32 implementation, x86 feature detection and zlib wrapper in one freestanding translation unit. Upstream functions and CPU state have internal linkage. The x86 manufacturer check compares three little-endian words so the DLL needs no external memcmp.
- The default level 5 uses a tuned lazy parser with search depth 10, nice match length 24 and a passthrough threshold of 35. With `ioSystem.fastDeflate`, level 1 uses the fastest parser with nice match length 32 and a passthrough threshold of 51. Both write zlib streams. Allocation and free entry points are removed. The level-10 to level-12 parser is disabled.
- The lazy parser uses single-hop chains, 11- and 13-bit hash tables and space for 16,384 matches per block. For skips longer than 32 bytes, `hc_matchfinder_skip_bytes` inserts only the last eight positions. These heuristics can change the compressed bytes, not the decoded data.
- All workspace and buffer lengths are bytes. Supply a 64-byte aligned address with the capacity reported by `c2me_zlib_size()`. Initialize it once with `c2me_zlib_init(workspace, size, level)`, which accepts levels 1 and 5 and returns 1 on success. Reuse it sequentially. Java owns its lifetime. The native side retains no references to Java data between calls.
- Input, output and workspace must occupy disjoint ranges. `c2me_zlib_compress()` returns the compressed length on success and zero on failure. Never write the output after failure. An upper bound for input length n is `n + 5 * max(1, ceil(n / 5000)) + 6` bytes. Compute this with wide arithmetic and fall back when it exceeds the available buffer or INT_MAX.
- Updating libdeflate requires reviewing workspace alignment, size, parser parameters and compression bound. Recheck size and speed against the previous encoder and verify the decoded bytes with an independent zlib decoder.
