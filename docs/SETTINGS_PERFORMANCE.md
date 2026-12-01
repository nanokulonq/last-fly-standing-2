# Content settings refactor measurements

Historical evidence for the content-settings refactor measured on **2026-12-01**, against baseline commit `764df51`. Current contracts belong to [content settings](../specs/content-settings.md) and [verification](../specs/verification.md). [Selected raw measurements](settings-performance-2026-12-01.json) retain all three samples per variant without local environment details.

The original settings records, `WaveCombat` and `GameServer` were compiled into an isolated baseline classpath; the changed variant used the refactored implementation. Both ran the same updated benchmark classes, Java 25 runtime and Gradle wrapper, sequentially in fresh JVMs. No gameplay or renderer code was changed between variants.

## Settings patches

`SettingsBenchmark` stops the server loop and repeatedly validates the same mixed class/damage/growth patch against the same immutable previous settings: 20,000 warmup and 100,000 measured operations. Both variants include the same reflection invocation of `GameServer.readSettings`. Allocation is current-thread allocated bytes, not retained heap. Values below are medians of three independent runs.

| Metric | Baseline | Refactored |
| --- | ---: | ---: |
| Mean operation | 18.102 µs | 10.472 µs |
| P95 | 22.900 µs | 14.100 µs |
| P99 | 30.700 µs | 17.400 µs |
| Allocated bytes / operation | 42,541.7 | 22,437.7 |

Median mean latency decreased by 42.2%; allocated bytes decreased by 47.3%. The refactored path no longer serializes a second full defaults tree for each patch. This is a cold settings workload, not simulation throughput.

## Simulation and binary encoding

The existing saturated `Benchmark` uses eight players, a backfilled 10,000-projectile cap, 1,200 warmup steps and 7,200 measured steps with encoding every third step, followed by 100 full-cap restarts. An initial baseline was collected before implementation. Subsequent before/after repetitions exposed workload drift: wave RNG seeding alone did not seed independently owned rain and pickup RNGs. The benchmark now seeds waves, rain, turnstiles and pickups with zero and reports a rolling frame checksum. The following comparisons use that identical harness for both implementations.

Every controlled run produced frame checksum `5732794394263447496`, 72.9 KiB/s per client and unchanged projectile object count `19,737 / 19,737` after restarts. Pooling, frame contents and sparse-delta payloads therefore matched in this fixture.

| Metric, median of three JVMs | Baseline | Refactored |
| --- | ---: | ---: |
| Mean step including scheduled encoding | 0.399 ms | 0.407 ms |
| P95 | 0.436 ms | 0.439 ms |
| P99 | 0.517 ms | 0.518 ms |
| Thread allocations, step + encoding | 2,405.9 B/tick | 2,465.9 B/tick |

The normal-JIT samples show a 2.0% median mean increase and a 0.2% median P99 increase. Individual mean changes were −0.2%, +6.0% and −0.8%; the second pair's P99 increased 8.6%. All normal-JIT steps remained under the 16.667 ms budget. The allocation difference varied from zero to 67.3 B/tick. This measurable variation was investigated rather than inferred away from test success.

Three additional paired runs used `-Xbatch` to remove concurrent compilation as a source of JIT/escape-analysis variation. Allocation was exactly **2,554.1 B/tick in every baseline and changed run**, and frame checksums still matched. Median mean was 0.496 → 0.493 ms; median P99 was 0.780 → 0.759 ms. Both variants had two budget overruns per run from synchronous compilation, so these runs are diagnostic rather than a paced-game latency claim. Inspection also confirms generated primitive accessors and arithmetic with no schema lookup or newly introduced allocation inside simulation loops.

The controlled results do not show a repeatable simulation regression across compilation modes. They do retain small normal-JIT timing/allocation differences; they do not prove zero regression on every workload. Existing frame arrays and event/iteration allocations are included in these totals, so the benchmark does not claim zero allocation for an entire tick. No renderer, network-latency, remote multiplayer, multiple saturated rooms, long-duration retained heap or combined eight-browser performance claim is made.
