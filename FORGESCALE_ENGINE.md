# ForgeScale multi-core engine design

Goal (owner, 2026-12-22): run the server efficiently on many cores, redesigning
components where needed. No per-mod patches. Explore a UDP-based transport.

## Starting point

Chaos moon on the original world, about 1,870 entities, one player
(https://spark.lucko.me/bzvEO4lIm7): median tick 87 ms against a 50 ms budget,
one core of eight busy. Server thread time:

| Work | Share |
| --- | --- |
| Datapack functions | 47% |
| Entity ticking | 42% (movement 12%, path search 7%, AI goals 6%, mod events 5%) |
| Chunk source and spawning | 6% |

Terrain generation is already multi-threaded.

## The rule that makes threading safe

Mods and datapacks assume one thread changes the world in a fixed order.
ForgeScale keeps that: **workers only read, and only while the server thread is
waiting for them.** A parallel step forks read-only work, joins, then the server
thread applies results in vanilla order. No world copies, no locks on world data.

Work that changes the world stays on the server thread. Code a mod can override
(block shapes, predicates, NBT saving, events) is not assumed safe to call from
workers; each phase lists what it calls and falls back to serial otherwise.

## Phases

Each phase has its own switch, is tested on a copy first, and is kept only if
the benchmark shows a gain.

| Phase | Parallel step | Addresses | Main risk |
| --- | --- | --- | --- |
| 0 | Repeatable load benchmark | measurement | none |
| 1 | Selector filtering over large entity lists (type, tag, score, distance only) | part of the 13% spent finding entities | wrong result order |
| 2 | Nearby-entity queries for pushing and collision, gathered before the entity tick | part of movement | stale results after movement |
| 3 | Path searches requested in one tick, solved together | up to 7% | callers need the path at once; modded block rules |
| 4 | Region threads for areas that cannot affect each other | scales with players spread apart | mod shared state; high |

Phase 4 does not help one crowd around one player.

Phase 1 measurement (2026-12-22): selectors were 22% of the load test, but the
filters that can safely run on workers (tags, scores and other simple options)
were at most 7.5%. Built behind `FORGESCALE_PARALLEL_SELECTORS`, off until the
load test shows a gain.

Phase 1 load test (2026-12-23, alternating runs, 1377-1388 entities): median
ticks were 54.0/54.4 and 62.1/61.9 ms with the switch off, 58.5/57.9 and
63.4/63.0 ms with it on. **No gain; left off.** Only about 43,000 of 8.2 million
queries per window were large enough to run in parallel. The two "off" runs
differed by 14%, so run-to-run noise is larger than the 5% first measured.

## What to expect

Datapack functions run one command after another, and each can depend on the
previous one, so most of their 47% cannot be split. Phases 1-3 reach perhaps a
quarter of the tick, and workers cannot remove all of that. A realistic aim for
this load is 10-20% off the tick, not eight times faster. These are estimates
until the benchmark measures them.

Making datapack execution itself much faster means compiling functions into
Java code with their own data layout. That is single-core work, large, and
separate from these phases.

## Networking

A UDP-based transport such as QUIC can keep one lost packet from stalling the
others. It does not reduce tick time. It needs a ForgeScale mod on every
client, a UDP port, and TCP kept as a fallback. Measure packet loss and latency
first; on a low-latency, low-loss link there is little to gain. This follows
roadmap milestone 10.

## Benchmark (phase 0)

A copy of the world, a fixed set of summoned mobs, items and XP orbs around a
forced area with no players, and a fixed run length. Report median and 95th
percentile tick time and the share of each row above. Compare switches on and
off on the same copy. Player-driven costs (movement, tracking) are not covered.

### Baseline (2026-12-22, build 117, `tools/node004/benchmark.sh`)

Run it on the Docker host with the live server stopped, since each run uses a
12 GB heap. It keeps `forgescale-bench-base` for reuse and deletes each run's
copy.

| Run | Median tick (two windows) | 95th percentile | Entities |
| --- | --- | --- | --- |
| base-1 | 59.9, 59.5 ms | 65.2, 64.9 ms | 1383 throughout |
| base-2 | 56.6, 57.0 ms | 59.4, 60.2 ms | 1376 throughout |

Runs differ by about 5%, so smaller changes need several runs. Server thread
time (https://spark.lucko.me/GbkU0tJSbu, https://spark.lucko.me/nVzprTgbOK):
datapack functions 59-61% (entity selectors 22%), entity ticking 36-38%, mod
tick events 9-10%, movement 9%, pushing 3%.

Limits: path search is only 0.2% here, so the test cannot judge phase 3.
Dynamic Lights is set to process every entity (`$unlimited`), because there is
no player for its range.

## 2.15.1: StructureCheck lock (2026-12-30)

The server crashed with `ArrayIndexOutOfBoundsException` in
`StructureCheck`'s `Long2ObjectOpenHashMap` while generating chunks under a
gliding player, then hung without exiting. Its three public methods share
unguarded hash maps and are now synchronized (`coremods/structure_lock.js`). The
log showed only the server thread's write, so the second writer is inferred, not
observed. The crash is a race, so a clean run does not prove it fixed.
