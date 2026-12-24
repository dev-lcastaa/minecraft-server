# ForgeScale roadmap

Build a multicore server engine that outperforms vanilla Minecraft at the same
workload without changing gameplay, breaking Forge mods or risking saved worlds.
See the [implementation](tools/forgescale/) and
[build and deployment instructions](README.md#forgescale-server-only).

Check off a milestone when its acceptance criteria are met. Record the date,
commit, evidence and any rollout decision below. A tested prototype is not a
production rollout.

## Current engine targets (2026-12-22): freezes, then parallel region ticking

The chunk pipeline is complete; see Test Y. Now: milestone 8 (freezes), with
milestone 11 (parallel region ticking) assessed alongside it.

**2026-12-22, owner direction:** make the engine use multiple cores, redesigning
components as needed, without per-mod patches. The design and phase order are
in [FORGESCALE_ENGINE.md](FORGESCALE_ENGINE.md).

## Earlier engine target: Test W same-dimension region scheduling

Replace the scheduling of real chunk work, not the callers that request it.
Keep existing compatibility hooks independently switchable; do not count
skipped mod checks or synthetic worker utilization as engine speedups.

1. Trace each requested chunk from admission to FULL readiness. Separate
   queue delay, dependencies, disk reads, generation and server-thread
   publication. Measure worker utilization during stalls, not just host idle.
2. Use the trace to select the limiting stage. Prototype bounded scheduling
   for independent work at that stage, prioritizing chunks needed now over
   speculation without starving background work. Respect vanilla dependencies,
   Forge thread ownership and save ordering. Do not bypass collisions, drop
   simulation work or treat missing terrain as air.
3. Replay the same route on fresh copies of the same snapshot. Compare stock
   Minecraft 1.20.1 with a minimal ForgeScale setup on vanilla terrain, then
   compare the full Forge pack with only the new scheduler toggled. Report
   these comparisons separately. Keep CPU allocation, heap, distances, seed
   and player inputs fixed. Test both generated and unexplored terrain.
4. Require repeatable gains in completed chunks per second and p99 server
   loop latency at equal work. Check route completion time, worst stalls,
   memory, terrain, movement and reload correctness. A slower player or fewer
   completed chunks is not a win.

**Test E (mod 1.5.0):** The first v0.6 build instruments Minecraft's existing
execution pipeline. Keep Test D settings and enable `FORGESCALE_CHUNK_TRACE`.
Capture stage and queue timings, FULL completions per second, `loopP99` and
worker task overlap during slow waits. Pair with per-thread CPU sampling to
distinguish running from blocked tasks. Use these measurements to choose the
first scheduling change, not as a vanilla performance comparison.

**Test F (mod 1.6.0):** Compare the new two-worker terrain scheduler off/on
only on isolated snapshot copies. [Run procedure](README.md#forgescale-server-only).
Vanilla already runs the biome and noise suppliers asynchronously. The
experiment isolates their CPU work and routes noise completion around the
serial worldgen mailbox. It may lose throughput versus vanilla's shared
pool. Do not move structure creation or arbitrary Forge callbacks onto
these workers. The original dispatcher may still report `peak=1`; check
`terrainRun` for the new workers.

**Test H (mod 1.8.0):** Replace serialized dispatch for dependency-ready
biome, noise and surface continuations. Exercise all three on new terrain,
check parallel occupancy and mailbox fallback during synchronous waits,
and compare identical snapshot runs with only `FORGESCALE_WORLDGEN_DISPATCHER`
toggled. Keep the watchdog enabled. Structure starts remain serialized.

**Test G (mod 1.7.0):** Parallelize independent structure height probes,
not arbitrary structure callbacks. Check how often vanilla corner and
terrain-matching jigsaw samples actually run off-thread. Use the same seed,
route and terrain settings with only `FORGESCALE_PARALLEL_STRUCTURES`
toggled. Compare structure positions, pieces, terrain and reload integrity
before evaluating `structure_starts`, queue delay and loop latency.

**Test I (mod 1.9.0):** Remove repeated density graph traversal and spline
stream construction during noise setup. Bound repeated base-height queries
by generation state. Test both together, with separate switches for
isolation. Do not share interpolators or mutable noise columns across queries.
See the [comparison procedure](README.md#forgescale-server-only).

**Test J (mod 2.0.0):** Extend graph reuse to biome climate inputs, reduce
Perlin gradient lookup and spline search overhead, and specialize aquifer
grid coordinates. Compare with Test I on fresh snapshot copies. Verify
numerical and saved terrain equivalence before considering production.
Keep entity ticks on the owner thread: Test I showed movement, collision,
AI and Forge events inside entity ticks, not independent worker jobs.

**Test K (mod 2.1.0):** Test J logged 97 collision-related waits out of
104 slow chunk waits while the host averaged 59.48% idle. Test four terrain
workers, bounded priority for predicted and blocking chunk dependencies on
ForgeScale queues, swept flight corridor tickets and reuse of the nearest
aquifer cell indices. Keep the serialized mailbox and publication ownership
unchanged. Measure collision stalls and actual new terrain work separately
from FULL responses; the Test I and J flights had different workloads.

**Test L (mod 2.2.0):** Test K reached four terrain workers with 39 slow
collision waits totaling 31 seconds. Mean vanilla mailbox delay was 195 ms.
Expand eligible dispatch from three to seven stages, order structure starts
on their existing owner, scale terrain and dispatcher workers with load,
and accelerate repeated preliminary surface queries. Begin entity work with
detached movement projections and owner-validated scheduling hints only.
Measure actual promotions and CPU overhead before extending to navigation.
These are experiments, not evidence of a controlled speedup.

**Test M (mod 2.3.0):** During Test L, Minecraft detected concurrent
`LegacyRandomSource` access while More Mob Variants loaded a structure sheep
on the vanilla mailbox. Protect shared server-level draws without disabling
the detector. Keep the concurrency ceiling, damp worker oscillations (22
changes in Test L), prepare recurring start heights and reuse horizontal
noise during vertical surface scans. Begin pathfinding in shadow mode:
measure validated short routes and overhead before changing any mob's AI.
Check the RNG startup count, repeat structure generation, inspect thread
dumps and compare saved entities and terrain before any rollout.

**Test N (mod 2.4.0):** Test M logged 60 collision waits totaling 34.327 s,
33 worker allocation changes and no predicted start columns. Compare flight
priority and sustained-load scaling against those observations. Replace the
predictor with an actual four-column portal batch; the larger single-height
jigsaw workload remains serial. Compare weighted ground routes and count
nearby mobs across region borders on detached snapshots. Check overhead on
a mob-heavy route, verify saved portals, and compare fresh identical copies
before drawing performance conclusions. Region queries do not transfer
ownership of entity ticks.

**Test O (mod 2.5.0):** Test N logged 45 slow collision waits totaling
26.609 s, with a 2.094 s maximum. Start eligible FULL futures ahead of
movement, recycle completed tickets and refresh queued priorities using
arrival time and adjacent dependencies. Measure predicted versus unpredicted
waits; an overdue required read still has to wait for real terrain. Test
exact vertical blended-noise lookahead and coordinate wrapping against saved
terrain. Use validated regional candidates for shadow navigation scheduling,
not gameplay decisions. Keep worker ceilings unchanged.

**Test P (mod 2.6.0):** All 17 slow collision waits in Test O had pending
ticket hints (8.922 s total, 971 ms worst). Adapt flight lead and ticket
capacity to observed readiness, reserve work-conserving queue turns and
split upper structure density samples across existing workers. Compare
ticket ages, sustained generation throughput, tail waits and terrain
equivalence on identical snapshot copies before expanding ownership.
Mandatory reads still wait; structure callbacks and world mutations stay
on their original execution paths.

**Test Q (mod 2.7.0):** Test O's 184.72 ms average mailbox queue delay
includes work other than structure starts. Measure pending starts separately
and allow imminent dependencies past the age cutoff on one in four turns.
The offline stress test uses four mailbox peak depths (capped at 128),
each window's mean structure service time and four reservation phases.
With four urgent jobs at the tail of each burst, modeled mean wait fell
from 610.9 to 95.7 ms at ETA four ticks, at a cost of up to four extra
turns for ordinary starts. ETA 20 was unchanged. This tests ordering, not
throughput or actual flight latency. Check live bypass counts and compare
saved structures on matching snapshots before production use.

**Test R (mod 2.8.0):** Publish the flat gradient table through class
initialization. Verify exact floating-point output at 12,288 individual
samples and 2,048 sparse multi-octave inputs including wrap boundaries
and both Y modes. Compare the Java 17 benchmark with Test Q separately
from vanilla: vanilla also lacks ForgeScale's coordinate wrap fast path.
These arithmetic timings do not predict live generation throughput.

**Test S (mod 2.9.0):** Compare the three selected cell indices, positions
and squared distances against the original transformed loop. The fixture
uses 2,178 individual inputs plus an 8,192-block sweep. In three Java 17
processes, 245,760 warm searches took 19.360/16.278/16.278 ms with the
original loop and 17.680/14.813/15.650 ms with layer ranking (medians
of eleven timed rounds). The benchmark excludes cold initialization and
fluid logic. Measure those separately during exploration before drawing
conclusions about server performance.

**Test T (mod 2.10.0):** Reduce repeated numerical work in aquifer spread,
lava checks, preliminary surface scans and serialized structure starts.
Three Java 17 runs yielded median-of-medians of 7.205 vs 2.057 ms for
repeated coarse fluid inputs, 18.937 vs 13.015 ms for repeated structure
columns, and 10.114 vs 10.244 ms for unique columns (direct vs cached).
These are synthetic sampling workloads, not full generation. Verify actual
reuse and low-reuse bypass counts, compare structure queue tails and profile
the complete fluid path. The structure mailbox itself remains serialized.

Test T's flight recorded 63 slow collision waits totaling 31.114 s versus
17 totaling 8.922 s in Test O. Generated FULL fell from 11.243/s to
10.807/s. The old queue peaked at 349 tasks and 22.130 s of delay despite
41.65% host idle. These were different routes, not a controlled comparison.

**Test U (mod 2.11.0):** Replace the generation mailbox at executor capture.
Use per-level ownership, bounded deadline scans, pass-through load dispatch,
completion bonuses and backlog feedback. Keep the original futures, section
locks, lighting and main-thread publication. The new owner serializes runnable
turns, not entire future chains: generator follow-ups may need that same
executor to complete. This does not make arbitrary structure callbacks safe
to run concurrently within a dimension. Verify queue tails, collision waits,
completed route and saved structures on equivalent snapshots before rollout.

Test U (`c329e964`, 2026-12-22 17:01 UTC) recorded 67 slow collision
waits totaling 36.252 s. Of 28 without a ticket, 19 had an ETA of 11-14
ticks and accounted for 9.192 s of wait. These forecasts do not establish
that earlier tickets would have completed in time. Four complete telemetry
windows averaged 9.763 generated FULL/s. Spark sampled about 100 s under
structure starts, including 60.8 s under base height queries. Valhelsia
and Moogs were active, while the vanilla corner hook recorded no batches.

**Test V (mod 2.12.0):** Extend the imminent flight window and schedule
independent terrain probes within modded structure checks. Keep the writer
for unverified callbacks; distance alone cannot isolate mutable mod state.
The offline queue test uses Test U's three active flight window peaks
(60, 85, 63) and mean service times (7.228, 10.146, 7.522 ms). With one
urgent dependency at the tail and all four reservation phases, modeled
mean queue wait at ETA 12 fell from 415.7 to 12.4 ms. ETA 3 and 16 were
unchanged. The log does not contain exact enqueue order, ticket availability
or world state. Measure end-to-end stalls and throughput live before rollout.

**Test W (mod 2.13.0):** Replace the same-dimension single-writer barrier
with four bounded callback slots. Biome, noise, surface, carver and feature
callbacks may overlap only when their full vanilla dependency-region bounds
do not intersect. The lock radius comes from the corresponding `ChunkStatus`
range, deliberately covering neighbor chunks that callbacks may read as well
as write. All unknown callbacks remain exclusive, and worker-dispatched
stages acquire the same region ownership before they run. Exclusive tasks
fence spatial work both before and after the callback.

This protects reads and writes through the supplied bounded region only.
Mod callbacks that mutate shared `ServerLevel` or static state outside that
region can still race. Keep this experimental on the isolated world; compare
same-seed starts, pieces, carving, features, reload integrity and actual
throughput before rollout. The synthetic test proves scheduler ownership,
not compatibility with arbitrary mods or a live speedup.

**Test X (mod 2.14.0):** Test W's flight windows peaked at one admitted
callback until a later window reached three. Allow ready, disjoint region
work to fill spare slots behind a waiting exclusive job, with a budget of
three bypasses per barrier and no bypass once the lane drains. Compare
matched isolated flights with `FORGESCALE_REGION_BACKFILL` off and on;
check chunk throughput, collision stalls, and save/reload integrity.

**Test Y (mod 2.15.0):** Test W's reports were 56-58% exclusive admissions,
and full dependency squares kept `concurrentPeak` at 1. Replace that with
per-stage write and read ownership from vanilla `WorldGenRegion` write
cutoffs. Every routed stage except `features` is center-only (`features` is
write 1, read 2). Structure starts are parallel and spawn is a serial group.
Up to `FORGESCALE_GENERATION_PARALLELISM` jobs run per dimension. Prove
determinism with Chunky on fresh fixed-seed copies:
`compare_worlds.py` must show zero structure and biome mismatches, and block
differences no larger than a serial-vs-serial baseline. Then compare
`avgExecuting`, FULL chunks/sec and collision stalls against Test W.

Vanilla-only same-seed result (Forge 47.4.32 with only ForgeScale and Chunky,
seed 8675309, Chunky radius 768 = 9409 FULL chunks, 3 CPUs each): vanilla,
two pipeline-off copies and one pipeline copy had zero structure and biome
mismatches in every pair. Block differences were ore, tree and moss/clay
placements at chunk borders: 0.156-0.158% between serial runs (vanilla
included) and 0.165-0.168% against the pipeline. No new block type differs,
but the pipeline adds roughly 7% more border variation. Pregeneration took
5:22 vanilla, 4:12/4:18 pipeline-off and 4:02 pipeline, with zero exceptions.
The 3-CPU cap limits `avgExecuting` here.

Full-modpack check (Forge 47.4.32, 278 mods, seed 8675309, radius 768, 9409
FULL chunks per copy): two pipeline-off copies differed in four structure
starts and 0.5775% of blocks; two copies with identical Test Y settings
differed in nine structure starts and 0.6432% of blocks. Biomes matched.
Differences were in `alexscaves:underground_cabin` and
`bettermineshafts:mineshaft_overgrown` `Children` data. A pipeline run with
`parallelStarts=false` still differed from the serial baseline in six or seven
starts. Pipeline pregeneration took 5:04-5:13 versus 8:30-8:59 serial, but the
serial baseline is itself nondeterministic, so this is not a correctness pass.
**Blocked:** audit these mod interactions and restore same-seed determinism
before considering wider rollout. Leave the pipeline experimental.

**Test Y audit (2026-12-22, bytecode reading only, no new world runs):** Both
structures save data that is chosen during decoration, so it can follow chunk
order even without ForgeScale.
`alexscaves:underground_cabin` (Alex's Caves 2.0.2) picks its height from the
current terrain and that chunk's random stream the first time `postProcess`
runs, then saves `TPY`, `BB` and `PlacedInCave`. Better Mineshafts 4.0.4
`VerticalEntrance.determineDirection` reads surface heights during decoration
and saves `yAxisLen`, `tunnelLen`, `floorAltitude`, `tunnelDir` and
`hasTunnel`. This would explain the serial-vs-serial differences; it is not
yet confirmed that these are the only fields that differed. Rerun
`compare_worlds.py` on the saved Test Y worlds: it now names each differing
field, and `--ignore-late-bound` skips only the ones above. Mismatches that
remain are unexplained. The pipeline still differed in more starts (nine vs
four in one pair each), so repeat the serial and pipeline pairs several times
before calling that noise. These fields also decide where blocks are placed;
ignoring them in the comparison does not make the worlds identical.
Also open: piece objects are shared between chunks, and FEATURES jobs more
than three chunks apart may run together. A piece wider than that with
mutable `postProcess` state could be entered concurrently. Not observed.
**Closed 2026-12-22:** `StructureStart.placeInChunk` is now synchronized per
structure. Local test only.

**Completion criteria (2026-12-22):** the old Test Y worlds are gone, so
generate them again. The pipeline is complete when, on fresh fixed-seed full
modpack copies: (1) at least three serial and three pipeline runs finish with
no exceptions; (2) with `--ignore-late-bound`, pipeline-vs-serial structure and
biome mismatches and block differences stay within the serial-vs-serial range;
(3) every remaining mismatch is named; (4) a saved pipeline world restarts and
reloads cleanly.

**Completion run (2026-12-22, node004, `tools/node004/determinism.sh`, structure
lock jar, seed 8675309, radius 768, three serial and three pipeline copies):**
- (1) Met: all six generated 9409 FULL chunks with no pipeline-only errors.
  Serial took 8:35-8:45, pipeline 5:15-5:16.
- (2) Structures and biomes met: biomes identical; at most one structure
  mismatch in any pair, also between serial copies. **Blocks not met:** serial
  pairs differed in 0.576-0.583% of blocks, pipeline-vs-serial in
  0.636-0.643% and pipeline pairs in 0.652-0.653%. Differences are in
  decoration (ores, stone blobs, moss, sculk, water plants, trees). Of 264
  common block types, 46 had every pipeline count outside the serial range
  (dark oak Dynamic Trees leaves -3.0%, birch leaves +2.6%); cause unknown.
- (3) Met: the remaining structure mismatch is
  `alexscaves:underground_cabin.references`.
- (4) Met: a pipeline world reloaded and saved again without errors.

**Marked complete 2026-12-22 by the server owner**, accepting the block
difference above criterion 2. The concurrent pipeline stays enabled. The tree
leaf differences remain unexplained.

## Milestones

- [x] **1. Review historical Spark profiles.** Identify a measurable source of
  slow ticks. The December 11 sample pointed to world saves.
- [x] **2. Add telemetry.** Report tick percentiles, maximum tick time, ticks
  over 50 ms and world metadata write duration (`2d1ca90c`).
- [x] **3. Pipeline world metadata writes.** Verify Java 17 NBT round trips,
  worker failure propagation and a synthetic benchmark (`2d1ca90c`).
- [ ] **4. Establish a real-world baseline (next).** Start the full pack on
  an isolated copy of the world and volume with parallel saving off. Capture
  Spark profiles and timing logs using the comparison procedure below.
- [ ] **5. Validate parallel saves.** Repeat the baseline with the worker on.
  Verify restart, world integrity and rollback. Record whether to enable it.
- [x] **6. Build a bounded simulation scheduler.** Locally tested overload,
  cancellation, priority ordering, shutdown, detached telemetry inputs and
  main-thread validation. Live performance comparison remains part of step 4.
- [ ] **7. Prototype asynchronous pathfinding.** Use the scheduler from step 6.
  Compare supported mobs with vanilla, reject stale paths after block changes
  and retain synchronous navigation for unsupported mobs.
  - [x] 2026-12-22: add `FORGESCALE_PATH_TRACE` around vanilla
    `PathFinder.findPath`. Local build and tests only; not yet run live.
  - [ ] Record `msPerTick` with normal play near a mob-heavy base on the test
    world. The shadow probe only recomputes paths vanilla already found, so
    using its routes would save nothing. Move the real search off-thread only
    if this measurement shows a cost worth the compatibility risk.
  - [x] 2026-12-22 horde test on node004 (spawn eggs, one player): vanilla
    path search cost 0.16-0.18 ms per tick while quiet and at most 1.56 ms
    with the horde. No search returned no path or ran off-thread. **Deferred:**
    off-thread search is not worth its compatibility risk on this evidence.
  - [ ] **Reopened 2026-12-22:** a horde with many crossbow pillagers put
    path search at 9.8 ms per tick (13.7% of server thread time; 10.5% under
    `RangedCrossbowAttackGoal`, about 3.6 ms per pillager search). Find why
    the goal repaths so often and why each search is costly before deciding
    between throttling and off-thread search.
    - [x] 2026-12-22 investigation: `RangedCrossbowAttackGoal` asks again every
      20-40 ticks, which with about 90 pillagers (assumed from the later kill
      count) accounts for the call rate. The cost is per search: 3.5 ms, mostly
      `WalkNodeEvaluator` block classification. Zombie villagers cost about
      3.9 ms per search, so it is not specific to pillagers.
    - [x] Built `FORGESCALE_PATH_BUDGET_US` (default 3000 in Compose): over
      budget, entity chasers keep a usable unfinished path. Local tests only.
    - [x] 2026-12-22 live on build 108 (about 100 pillagers,
      https://spark.lucko.me/CMML6Gt4xP): path search was 2.3 ms per tick
      (4.8% of server thread time), under the budget, with 0 and 9 deferrals
      per 1,200 ticks. Pillagers searched far less than in the earlier horde,
      so the budget's saving is still unmeasured. Median tick 55 ms.
      **Do not parallelise path refreshes on this evidence.**
    - [ ] Measure again if a horde sustains path search above 3 ms per tick,
      and confirm chasers still close in and attack. New searches are not capped.
  - [x] 2026-12-22 chaos moon check before building parallel refreshes: path
    search was 6.5% of server thread time, 4-11 ms per tick over roughly
    8,500-11,000 searches per minute-window, yet only 164-370 refreshes per
    window were deferred by the budget. Refreshes are a few percent of
    searches, so running them off-thread would gain well under 1% of a tick.
    **Not built.** Moving first-time searches off-thread changes what callers
    get back and needs a separate design.
- [ ] **8. Optimize chunk loading and storage.** Measure stalls after changes
  and verify save durability.
  - [x] Identify synchronous chunk waits from Cold Sweat and Unusual End.
  - [x] Build prediction, bounded ticket admission and chunk-wait diagnostics.
  - [x] Add loaded-only look checks for SCP-151 and the waystone overlay,
    plus readiness and lookup metrics for active prefetch tickets.
  - [x] Test C: repeat Elytra exploration, compare caller-specific waits and
    loop stalls, and record unavailable-ray counts.
  - [ ] Verify loaded SCP-151 and waystone interactions in gameplay.
  - [x] Test D: compare placement deferrals, `ConditionReference` waits and
    `loopMax` during exploration with `FORGESCALE_LOADED_PREDICATES` enabled.
  - [ ] Check normal light placement and cleanup in loaded areas.
  - [x] Trace vanilla stage timings and queue pressure in Test E.
  - [x] Implement opt-in bounded terrain scheduling with vanilla overflow.
  - [ ] Test F: compare throughput, stalls, terrain and save integrity on
    isolated copies. Reject rollout on corruption, deadlocks or regression.
  - [ ] Compare `FORGESCALE_PREFETCH=false` and `true` on fresh copies of the
    same snapshot with scheduler on and parallel saves off. Fly the same
    route into unexplored terrain with and without firework boosts. Compare
    chunk waits by caller, `loopMax`, `gapMax`, CPU use and world growth.
    Confirm ticket counts return to zero after stopping and verify restart.
  - [x] 2026-12-22 review of 872 chunk waits of 250 ms or more (node004 logs,
    nearly all from earlier builds): movement collision checks account for most
    of the time, then natural spawning (`NaturalSpawner` structure lookup,
    about 41 s, mostly in one hour). The captured stacks ended inside movement
    wrappers, so what was moving is unknown.
  - [x] Capture 40 frames per wait instead of 12.
  - [x] 2026-12-22 flight on build 115 (https://spark.lucko.me/m71XYgeEGs,
    ticks over 150 ms only, 32 s sampled): 8.7 s of chunk waits were the flying
    player's own movement packet running collision in a chunk not ready yet
    (server froze up to 5.7 s). Another 5.2 s came from neighbor updates, fluid
    interactions and mod code reading unready chunks. Shares of slow-tick time,
    overlapping: fluid processing in newly ready chunks
    (`LevelChunk.postProcessGeneration`) 42%; ModernFix
    `markForSuspensionCheck` map inserts 14% (cause unknown).
  - [ ] Stop player movement from loading chunks synchronously: hold the player
    at the edge of unready terrain.
  - [ ] Spread post-generation fluid processing across ticks.
  - [ ] Find why the ModernFix map insert is slow.
  - [x] 2026-12-23 pregeneration ran out of the 12 GB heap after about 30
    minutes. A heap dump mid-run held 25,663 `ProtoChunk`s, about 25,000 of
    them keys of Structurify's per-thread `ChunkGeneratorHeightCache` (16,384
    entries a thread). Their `NoiseChunk`s were about 40% of reachable heap.
    A dump 16 idle minutes after pausing held none.
  - [x] Built `FORGESCALE_RELEASE_NOISE`: drop the `NoiseChunk` once features
    are placed. Local link test only.
  - [x] 2026-12-23 build 118: resumed under `tools/node004/heap_guard.sh`. Heap
    after collection rose to about 6.1 GB in 20 minutes and then stayed at
    6.0-6.5 GB for 20 more, across about 95,000 chunks; before the change it
    crashed at 12 GB after about 30 minutes. A slow creep in the last samples
    is not ruled out, so the guard stays on until the job ends.
- [ ] **9. Optimize entity and block entity processing.** Profile AI, spatial
  queries and inventories. Test behavior, item counts and Forge event ordering.
  - [x] 2026-12-22 horde profile on node004
    (https://spark.lucko.me/sVLEgRB6bx, 120 s, median 46 ms per tick).
    Shares of server thread time: entity ticking 48.9% (movement and collision
    13.2%, Forge event handlers 7.4%, AI goals 6.9%, base tick 3.9%),
    datapack functions 33.4%. These overlap the next figures: entity selectors
    16.0%, `getBlockState` 8.6% and `SynchedEntityData` reads 5.75%.
  - [ ] **Lock-free `SynchedEntityData` reads.** About 5.4 of that 5.75%
    is the read lock and its thread-local bookkeeping; the map lookup is 0.27%.
    `LivingEntity.isAlive` inside entity selectors is the largest caller seen
    (2.2%). No Lithium-style mod in the pack changes this. Keep reads safe
    while `define` adds entries and while mods read from other threads. Compare
    values and client sync with vanilla, then profile again.
    - [x] 2026-12-22: built behind `FORGESCALE_LOCK_FREE_ENTITY_DATA`. Local
      test runs the patched class with the switch on and off, including reads
      while entries are added. Not yet run live.
    - [x] 2026-12-22 live on node004 (build 107): startup clean. Horde
      profile (https://spark.lucko.me/nWFyv8OcU5, 120 s):
      `SynchedEntityData` reads fell from 5.75% to 2.40% of server thread time
      and the read lock from 1.82% to 0.01%. The horde was larger, so tick
      times are not comparable. 2.28% remains in the new read itself, almost
      all from `isAlive` in selectors; cause not identified.
    - [ ] Confirm damage, death and animation behave normally in play.
  - [x] 2026-12-22 entity tick breakdown (https://spark.lucko.me/NqtOpYqk2h,
    58.9% of server thread time): movement and collision 17.3%, mod tick
    events 8.4%, pushing nearby entities 6.1%, path search 5.3%, AI goals
    4.9%, base tick 3.3%, brain 1.6%, other 10.8%.
  - [ ] **Next: entity collision lookup.** `Entity.move` asks for every entity
    near each mover to find the few that are solid (boats, shulkers and modded
    equivalents); in a horde that was 6.5% of server thread time. Keep a
    per-section list of entities that can be solid and use it when the mover
    does not override `canCollideWith`. Check classes that override either
    method, multipart entities and mixins, and compare results with vanilla.
    - [x] 2026-12-22: built behind `FORGESCALE_SOLID_LOOKUP`. The only mixin
      found on either method (Icy's Better Horses, `canCollideWith`) only
      removes collisions. Local tests check class detection, overlap and the
      patched query; the empty answer has not run against a live level.
    - [x] 2026-12-22 live on build 112 (https://spark.lucko.me/7tQtUn7P89):
      a boat stayed solid. The collision search under `Entity.move` fell from
      6.58% to 1.14% of server thread time, 1.05% of it the new check itself.
      Median tick 37 ms against 49 ms and 21% of the thread idle, but this
      horde was lighter (611 entities against 691, and pushing also fell), so
      not all of that is this change.
    - [ ] Check a shulker in play.
    - [ ] Find why the new check costs 1.05%; it may be the part entity walk.

- [ ] **9b. Faster datapack function execution.** Datapack functions took
  28.7% of server thread time (https://spark.lucko.me/CMML6Gt4xP). Within
  that: predicates 7.3%, command dispatch 7.2%, selector lookup 5.9%,
  scoreboard 2.9%, particles and packets 2.9%, selector filters 1.7%. Much of
  this is the work itself; only the machinery around it can be removed. Keep
  command results, order and `/reload` behavior identical.
  - [ ] Stage 1, predicate references: `ConditionReference` looks its target up
    by a `LootDataId` record (1.7%) and tracks visited entries in a set on
    every evaluation. Resolve once per reload and make the recursion check
    cheaper.
    - [x] 2026-12-22: built behind `FORGESCALE_PREDICATE_REFS`. Local tests
      run the patched classes with the switch on and off. Not yet run live.
    - [x] 2026-12-22 live on build 109 (https://spark.lucko.me/wgH4eczuHC,
      similar horde): `/reload` logged no errors. Reference lookup fell from
      1.66% to 0.00% and `ConditionReference` from 6.77% to 5.70% of server
      thread time. Recursion tracking did not improve (0.37% to 0.85%, set
      operations; cause not identified). Datapack functions overall did not
      fall (28.7% to 29.1%), so no tick-time gain is established.
  - [ ] Stage 2, selectors: measure how much of `@e` lookup is scanning
    entities of the wrong type, then index by type, keeping result order.
    - [x] 2026-12-22 measurement (https://spark.lucko.me/wgH4eczuHC): the
      full-level scan took 9.07% of server thread time, but skipping other
      types was only about 2% of thread time. Entity data reads inside the
      scan (2.54%) come mostly from `isAlive`, checked before other filters.
    - [x] Built both behind `FORGESCALE_FAST_SELECTORS`: per-type index and
      alive check last. Local tests only; the parser is only verified, not run.
    - [x] 2026-12-22 live on build 110 (https://spark.lucko.me/XtJIoBxcr6,
      825 entities against 667 before): indexed and full-scan villager counts
      agreed. Selectors fell from 14.15% to 11.46% of server thread time, the
      full-level scan from 9.07% to 5.75% and entity data reads inside
      selectors from 2.56% to 0.39%. Datapack functions overall fell only
      from 29.1% to 28.2%. Median tick 74 ms with the larger horde.
    - [ ] Confirm datapack effects behave normally in play.
  - [ ] Stage 3, compiled functions: turn parsed commands into direct calls
    for common `execute`, scoreboard and tag chains, with vanilla dispatch as
    the fallback.
    - [x] 2026-12-22 measurement (https://spark.lucko.me/XtJIoBxcr6): of
      27.1% in `CommandDispatcher.execute`, rebuilding the context chain was
      1.8% and other dispatch bookkeeping about 1%. The rest is redirect
      modifiers and commands doing their work, so direct reimplementations of
      each command are not worth their compatibility risk.
    - [x] Built `FORGESCALE_COMPILED_FUNCTIONS`: reuse each line's built
      chain. Local tests compare it with Brigadier. Not yet run live.
    - [x] 2026-12-22 live on build 111 (https://spark.lucko.me/NqtOpYqk2h,
      691 entities): the reused chain ran and context building fell from 1.81%
      to 0. Datapack functions were 27.9% of server thread time (28.2% with
      825 entities). **Result for 9b:** stages 1-3 removed real overhead but
      did not materially lower the function share from 28.7%. The rest is the
      work the datapacks ask for. Entity ticking (58.9%) is the larger target.
    - [ ] Confirm datapack effects behave normally in play.

- [ ] **10. Prototype optional QUIC networking over UDP.** Test paired clients
  and server under packet loss. Verify Forge login, packet dependencies and
  TCP fallback. Measure network responsiveness separately from tick time.
- [ ] **11. Research parallel region ticking.** Assessment 2026-12-22: the
  server allows 2 players, so there are at most two separate active areas, and
  one player or two together gain nothing. Scoreboard, datapack functions
  (about 20-28% of horde profiles) and mod static state would stay serial.
  Expected risk with 278 mods is high. Next step before any code: measure how
  often the two players are far enough apart to tick separately.
  Earlier note: Using the scheduler from step 6,
  test ownership, cross-region transfers, mod compatibility and save consistency
  on isolated worlds before deciding whether to proceed.

## Comparison procedure for milestones 4 and 5

1. Record hardware, Java and Forge versions, pack commit, player count and
   scenario duration. Start each run from the same snapshot on a separate
   volume. Keep the live world untouched.
2. Run with `FORGESCALE_PARALLEL_SAVE=false`, then recreate the test container
   with `FORGESCALE_PARALLEL_SAVE=true`. Repeat the same base activity and
   exploration route, covering several autosaves in each mode.
3. Record tick p50/p95/p99/max, ticks over 50 ms per 1,200 ticks and individual
   metadata write times. ForgeScale logs durations in microseconds; divide by
   1,000 for milliseconds. Compare like scenarios, not just the best run.
4. Restart and check world metadata, player inventories and builds. Recreate
   with the flag off and verify vanilla saves reload. Keep the feature off if
   correctness checks fail or improvements are not repeatable.

## Evidence and decisions

- **2026-12-11 | Spark slow-tick capture:** Saves accounted for 696 of 788
  sampled server-thread ms, including 180 ms writing compressed metadata.
  This selected spike window is not an average tick baseline.
- **2026-12-21 | `2d1ca90c` | Java 17 synthetic benchmark:** Median metadata
  write time was 30.09 ms vanilla vs 23.97 ms pipelined (15 measured writes
  per mode after five warmups). This does not measure production TPS.
- **2026-12-21 | `2d1ca90c` | Decision:** Keep parallel saves opt-in. The
  server thread serializes live NBT. One worker compresses and writes up to
  one 64 KiB batch at a time, and the caller waits before replacing the file.
  Chunk saves, simulation and network transport remain unchanged.
- **2026-12-21 23:18 UTC | `2d1ca90c` | Live deployment check:** The deployed
  JAR matched the local build. With parallel saves off, the first 1,200 ticks
  measured p50 35.14 ms, p95 62.56 ms, p99 95.33 ms and max 1,002.96 ms;
  174 ticks exceeded 50 ms. One player was online at the spot check. This
  startup window is not the controlled baseline for milestone 4.
- **2026-12-21 23:18:50-23:28:50 UTC | `2d1ca90c` | Live gameplay, parallel
  saves off:** In nine complete ForgeScale windows, 82 of 10,800 ticks exceeded
  50 ms. Metadata writes took 90.647 and 87.235 ms. The server reported
  backlogs of 3.151 s and 21.340 s. In the 23:26 UTC Spark bucket, Unusual End
  2.3.1.2's right-click overlay accumulated 25.076 s in synchronous chunk
  lookup, including 24.536 s parked. This ran between Forge tick events, so
  tick percentiles alone miss the stall. The earlier backlog remains
  unattributed. Compare wall-clock delays as well as tick times in milestone 4.
  Source: `profile-2026-12-21_23.28.54.sparkprofile` on node004.
- **2026-12-21 | Engine milestone v0.2 (mod 1.1.0) | Local Java 17 test:**
  Two CPU-bound jobs consumed 999.9 ms combined worker CPU in 502.0 ms elapsed.
  This demonstrates parallel execution, not a gameplay speedup. The first
  workload summarizes tick snapshots. Compare scheduler on/off with parallel
  saves held off before evaluating chunk workloads. Track `loopMax` and
  `gapMax` alongside tick percentiles.
- **2026-12-21 23:41-23:56 UTC | `83f9e3f4` | Live Elytra test:** Two
  scheduler workers, parallel saves off. The 41.292 s loop ending at 23:49:17
  comprised an 18.301 s tick and a 22.991 s gap. Spark sampled 18.288 s in
  synchronous chunk lookup from Cold Sweat's biome temperature calculation
  and 22.988 s from Unusual End's waystone overlay between ticks. Host CPU
  averaged 79% idle over eight five-second samples around the stall. Benchmark
  both callers in step 8. The client crashed separately at 23:51:21; this was
  not an uninterrupted baseline or an on/off comparison.
  Source: `profile-2026-12-21_23.56.09.sparkprofile` on node004.
- **2026-12-21 | Engine milestone v0.3 (mod 1.2.0) | Local Java 17 tests:**
  Verified projected routes, stale input rejection, priority by arrival time,
  duplicate suppression, ticket caps and expiry. ASM verified the timing hook
  on Forge's chunk lookup. Prefetch uses temporary tickets rather than calling
  `getChunkFuture`, which can block on the server thread. Live benefit is
  unmeasured at this stage.
- **2026-12-21 | Elytra comparison:** Test A with prefetch off recorded a
  20.724 s synchronous chunk wait from SCP Ultimate's SCP-151 check. Compose
  defaults prefetch on for Test B; parallel saves remain off.
- **2026-12-22 00:17:18-00:22:18 UTC | `133c93e4` | Test B:** With prefetch
  on, four complete telemetry windows reported 87 ticket requests and zero
  active at the end. SCP-151 still blocked for 38.250 s in a 39.123 s loop.
  Spark sampled 48.764 s across the SCP-151 procedure. Host CPU averaged
  77.4% idle during seven samples inside the longest wait. These live runs
  differed in duration and terrain, so they show a remaining stall, not a
  measured regression. Track ticket readiness and misses by caller next.
  Source: `profile-2026-12-22_00.22.22.sparkprofile` on node004.
- **Engine milestone v0.4 (mod 1.3.0) | Local Java 17 checks:** Verified both
  transformed mod classes, traversal across a missing chunk boundary, a loaded
  target before unavailable terrain, and ticket readiness accounting. Only
  optional look checks are changed. Cold Sweat and general world access still
  use their original behavior. Loaded-target gameplay validation is pending.
- **2026-12-22 00:36:25-00:41:25 UTC | `499a8241` | Test C:** With prefetch
  off, four complete windows recorded 601 unavailable SCP-151 checks and
  four waystone checks. Neither caller appeared in the 26 logged chunk waits
  of at least 250 ms. Nineteen waits included `ConditionReference.test`
  (57.834 s summed), with a 33.908 s block lookup inside a location predicate
  during a 33.982 s loop. Source: `profile-2026-12-22_00.41.29.sparkprofile`
  on node004.
- **Engine milestone v0.5 (mod 1.4.0) | Local Java 17 checks:** Test C's
  nested command, reference and inversion stack matches Dynamic Lights'
  `world/place_light/valid_pos` graph. Spark does not record the resource ID.
  Guard the parent, not individual inverted terms. Verified the chunk footprint
  against the installed predicate graph at 1,024 positions. Live comparison
  pending.
- **2026-12-22 00:51:30-00:56:30 UTC | `c86c0b38` | Test D:** No logged
  `ConditionReference` waits of at least 250 ms. Collision queries accounted
  for 26 waits totaling 91.961 s, longest 26.731 s. Peak loop 28.052 s.
  These stacks identify the consumer waiting for terrain, not why production
  was slow. Different routes prevent a controlled speed comparison.
  Source: `profile-2026-12-22_00.56.34.sparkprofile` on node004.
- **Engine milestone v0.6, first build (mod 1.5.0) | Local Java 17 checks:**
  Verified five pipeline transformations against Forge classes, queued
  execution on the original executor, completion across reporting windows,
  rejection, cancellation and unloaded results. Live trace pending.
- **2026-12-22 01:09:16-01:14:16 UTC | `c3a65851` | Test E:** Traced
  worldgen dispatch peaked at one concurrent task with up to 158 queued.
  Two full exploration windows saw maximum worker queue delays of 16.299 s
  and 15.383 s, structure starts up to 7.377 s and reads up to 82 ms.
  Seven Worker-Main threads were present; host idle averaged 77.29%.
  The mailbox peak does not measure concurrency inside async generation.
  Source: `profile-2026-12-22_01.14.19.sparkprofile` on node004.
- **Engine milestone v0.7 (mod 1.6.0) | Local Java 17 checks:** Verified
  generator transformations, two concurrent test tasks, bounded admission,
  priority, exceptional completion, shutdown drain and vanilla fallback.
  No world-generation speedup or terrain equivalence established yet.
- **2026-12-22 01:53:37-01:58:40 UTC | `efab1d82` | Test F:** Terrain
  dispatch peaked at two concurrent tasks, original mailbox at one. In
  the 154.616 s window ending 01:59:11 (partly outside the capture), 1,797
  structure starts averaged 79.731 ms. This stage includes more than height
  sampling. Different worlds prevent a speed comparison with Test E.
  Source: `profile-2026-12-22_01.58.43.sparkprofile` on node004.
- **2026-12-22 02:16 UTC | `f70f7d9d` | Test G interrupted:** The 60 s
  watchdog fired during a player collision chunk wait. Logs recorded 21
  collision waits; host idle averaged 74.9% in the preceding minute.
  No structure worker activity was confirmed before the crash. Spark did
  not finish. Proceed to Test H without claiming placement equivalence.
- **2026-12-22 02:36:04-02:41:05 UTC | `3027970d` | Test H:** Three
  complete telemetry windows recorded 1,883 parallel dispatches, peak two,
  no dispatcher failures or fallback. The original queue still reached
  32.457 s. Of 254.12 sampled worker seconds in the mailbox, 235.00 s
  included structure starts, 208.51 s included `NoiseChunk` construction
  under structure attempts and 199.47 s included spline mapping there.
  These are nested wall-time samples, not additive CPU times. The narrow
  structure height hooks reported no offloads. No controlled speedup yet.
  Source: `profile-2026-12-22_02.41.06.sparkprofile` on node004.
- **2026-12-22 02:55:58-03:00:59 UTC | `f3dd993e` | Test I:** Three
  complete windows recorded 4,366 FULL completions (22.42/s), 6,899
  structure starts averaging 9.31 ms and 2.36 s maximum mailbox delay.
  Terrain workers sampled 53.60 s in climate sampler setup and 73.48 s
  in aquifer evaluation. The entity tick list sampled 93.42 s excluding
  chunk retrieval. These were not identical route replays. A reported
  visual seam disappeared after disabling persistent client previews;
  this does not establish saved terrain equivalence.
  Source: `profile-2026-12-22_03.01.01.sparkprofile` on node004.
