package serverfixes.forgescale;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import serverfixes.forgescale.ChunkPlanner.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import static serverfixes.forgescale.Scheduler.Priority.*;

public class ForgeScaleSchedulerTest {
    public static void main(String[] args) throws Exception {
        System.setProperty("forgescale.urgentDependencies", "true");
        System.setProperty("forgescale.deadlines", "true");
        System.setProperty("forgescale.expandedDispatch", "true");
        System.setProperty("forgescale.flightPriority", "true");
        System.setProperty("forgescale.startTurns", "true");
        System.setProperty("forgescale.regionIndex", "true");
        System.setProperty("forgescale.parallelRegions", "true");
        priorityAndCapacity();
        ownershipAndShutdown();
        dependencyPriority();
        orderedStarts();
        generationLanes(args.length > 0);
        regionBackfill();
        concurrentPipeline();
        generationPressure();
        flightBursts(args.length > 0);
        reservedTurns();
        structureBursts(args.length > 0);
        adaptiveFlight();
        scaling();
        entityMotion();
        shadowPaths();
        regionQueries();
        terrainWorkers();
        structureHeights();
        spatialProbes();
        loopTiming();
        prediction();
        tickets();
        readiness();
        if (args.length > 0) benchmark();
    }

    public static void densitySlice() throws Exception {
        System.setProperty("forgescale.splitDensity", "true");
        var noise = new net.minecraft.world.level.levelgen.synth.BlendedNoise(
            new net.minecraft.world.level.levelgen.LegacyRandomSource(132), .25, .125, 80, 160, 8);
        try (var pool = new ChunkWorkers(2, 8, "structure")) {
            var heights = new StructureHeights(pool);
            var slice = new StructureHeights.Slice();
            slice.stride = 8;
            slice.top = 320;
            if (slice.lookup(heights, noise, -32, -64, 8) != null) throw new AssertionError("First sample not vanilla");
            slice.values.get(5, TimeUnit.SECONDS);
            slice.upper.get(5, TimeUnit.SECONDS);
            for (int y = -56; y <= 320; y += 8) {
                var point = new net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext(-32, y, 8);
                double actual = slice.lookup(heights, noise, -32, y, 8);
                if (Double.doubleToRawLongBits(actual) != Double.doubleToRawLongBits(noise.m_207386_(point)))
                    throw new AssertionError("Changed density at " + y);
            }
            if (slice.lookup(heights, noise, -32, 3, 8) != null || slice.lookup(heights, noise, -32, 328, 8) != null
                    || slice.lookup(heights, noise, -32, 0, 9) != null) throw new AssertionError("Wrong density reuse");
        }
    }

    private static void spatialProbes() throws Exception {
        try (var pool = new ChunkWorkers(2, 4, "structure")) {
            var heights = new StructureHeights(pool);
            var together = new CountDownLatch(3);
            var seen = java.util.concurrent.ConcurrentHashMap.<String>newKeySet();
            var grid = heights.new Batch((x, z) -> {
                if (!seen.add(x + ":" + z) || z > 7) throw new AssertionError("Invalid grid sample");
                together.countDown();
                try {
                    if (!together.await(5, TimeUnit.SECONDS)) throw new AssertionError("Serialized grid");
                } catch (InterruptedException e) {
                    throw new AssertionError(e);
                }
                return x * 100 + z;
            });
            for (int x : List.of(-9, 7, 23))
                for (int z = -25; z <= 7; z += 16)
                    if (grid.scan(x, z, 7) != x * 100 + z) throw new AssertionError("Wrong grid coordinate");
            if (seen.size() != 9) throw new AssertionError("Lost grid sample");
            pool.close();
            if (grid.scan(39, -25, 7) != 3875) throw new AssertionError("Rejected probe fallback");
        }
    }

    private static void structureHeights() throws Exception {
        var points = List.of(new net.minecraft.core.BlockPos(-2, 0, 1), new net.minecraft.core.BlockPos(5, 0, 2),
            new net.minecraft.core.BlockPos(5, 0, 1), new net.minecraft.core.BlockPos(-2, 0, 2));
        try (var pool = new ChunkWorkers(2, 4, "structure")) {
            var heights = new StructureHeights(pool);
            var together = new CountDownLatch(3);
            var columns = heights.sampleColumns(points, (x, z) -> {
                together.countDown();
                try {
                    if (!together.await(5, TimeUnit.SECONDS)) throw new AssertionError("Serialized columns");
                } catch (InterruptedException e) {
                    throw new AssertionError(e);
                }
                return x + ":" + z;
            });
            if (!columns.equals(List.of("-2:1", "5:2", "5:1", "-2:2"))) throw new AssertionError(columns);
        }
        try (var pool = new ChunkWorkers(2, 4, "structure")) {
            var heights = new StructureHeights(pool);
            var concurrent = new CountDownLatch(3);
            var samples = new AtomicInteger();
            var result = heights.sampleCorners((x, z) -> {
                samples.incrementAndGet();
                concurrent.countDown();
                try {
                    if (!concurrent.await(5, TimeUnit.SECONDS)) throw new AssertionError("Serialized heights");
                } catch (InterruptedException e) {
                    throw new AssertionError(e);
                }
                return 100 * x + z;
            }, -16, -5, 15, 5);
            if (!java.util.Arrays.equals(result, new int[] {-1586, -1581, -2086, -2081}) || samples.get() != 4)
                throw new AssertionError(java.util.Arrays.toString(result));
            var batch = heights.new Batch((x, z) -> {
                samples.incrementAndGet();
                return x - z;
            });
            if (!batch.add(-3, 9) || !batch.add(-3, 9) || batch.take(9, -3) != null
                    || batch.take(-3, 9) != -12 || batch.take(-3, 9) != null || samples.get() != 5)
                throw new AssertionError("Jigsaw samples reused across columns or duplicated");
        }
        var gate = new CompletableFuture<Void>();
        try (var pool = new ChunkWorkers(1, 1, "structure")) {
            pool.submit(gate::join, 0);
            var heights = new StructureHeights(pool);
            if (!heights.sampleColumns(points, Integer::sum).equals(List.of(-1, 7, 6, 0)))
                throw new AssertionError("Saturated column fallback");
            var result = heights.sampleCorners((x, z) -> x + z, 1, 2, 3, 4);
            if (!java.util.Arrays.equals(result, new int[] {3, 7, 5, 9}))
                throw new AssertionError("Saturated height fallback changed output");
        } finally {
            gate.complete(null);
        }
    }

    private static void dependencyPriority() {
        var target = new Key("overworld", -5, 8);
        var edge = new ChunkPriority(new Key("overworld", -7, 10), 2);
        var outer = new ChunkPriority(new Key("overworld", -8, 10), 2);
        var other = new ChunkPriority(new Key("nether", -5, 8), 2);
        ChunkPriority.predict(java.util.Map.of(target, 13));
        int prediction = edge.bonus(0);
        if (prediction <= 8 || outer.bonus(0) != 0 || other.bonus(8) != 8)
            throw new AssertionError("Dependency footprint or dimension");
        var first = new CompletableFuture<Void>();
        var nested = new CompletableFuture<Void>();
        ChunkPriority.await(target, first);
        if (!ChunkPriority.forecast().contains("ticketAgeTicks=13")) throw new AssertionError("Missing ticket age");
        ChunkPriority.await(new Key("nether", -5, 8), nested);
        nested.complete(null);
        ChunkPriority.resume();
        if (edge.bonus(0) <= prediction || other.bonus(0) != 0)
            throw new AssertionError("Nested chunk wait");
        first.completeExceptionally(new IllegalStateException());
        ChunkPriority.resume();
        if (edge.bonus(0) != prediction) throw new AssertionError("Stale wait");
        ChunkPriority.reset();
        if (edge.bonus(0) != 0) throw new AssertionError("Stale flight");
        var imminent = new Key("overworld", 12, 9);
        var near = new ChunkPriority(imminent, 0);
        ChunkPriority.flight(java.util.Map.of(target, 26, imminent, 2));
        if (edge.rankBonus(0) >= near.rankBonus(0) || other.rankBonus(0) != 0
                || new ChunkPriority(new Key("overworld", 13, 9), 0).rankBonus(0) <= 8)
            throw new AssertionError("Deadline or neighbor footprint");
        ChunkPriority.reset();
    }

    private static void shadowPaths() {
        var flat = new PathProbe.Cell(0, 0, true);
        var cells = new ArrayList<>(java.util.Collections.nCopies(81, flat));
        if (new PathProbe.Grid(cells, 80, 2).compute().length != 4) throw new AssertionError("No diagonals");
        cells.set(41, PathProbe.Cell.BLOCKED);
        var detour = new PathProbe.Grid(cells, 42, 2);
        cells.set(41, flat);
        int[] path = detour.compute();
        if (path.length != 4 || path[3] != 42) throw new AssertionError("Did not detour");
        int prior = 40;
        for (int cell : path) {
            if (cell == 41 || Math.abs(prior % 9 - cell % 9) + Math.abs(prior / 9 - cell / 9) != 1)
                throw new AssertionError("Invalid step");
            prior = cell;
        }
        cells.set(41, new PathProbe.Cell(0, 20, true));
        if (new PathProbe.Grid(cells, 42, 2).compute().length != 2
                || new PathProbe.Grid(cells, 42, 2).compute()[0] == 41) throw new AssertionError("Ignored terrain cost");
        java.util.Collections.fill(cells, PathProbe.Cell.BLOCKED);
        for (int i = 40; i <= 45; i++) cells.set(i, flat);
        if (new PathProbe.Grid(cells, 45, 2).compute().length != 0) throw new AssertionError("Row wrap");
        cells.set(41, new PathProbe.Cell(1, 0, true));
        if (new PathProbe.Grid(cells, 42, 2).compute().length != 2) throw new AssertionError("Step rejected");
        cells.set(40, new PathProbe.Cell(0, 0, false));
        if (new PathProbe.Grid(cells, 42, 2).compute().length != 0) throw new AssertionError("Low ceiling");
    }

    private static void regionQueries() {
        var points = new ArrayList<>(List.of(new RegionQueries.Point("a", -16, 0, 0, UUID.randomUUID()),
            new RegionQueries.Point("a", 0, 0, 0, UUID.randomUUID()), new RegionQueries.Point("a", 0, 17, 0, UUID.randomUUID()),
            new RegionQueries.Point("b", 0, 0, 0, UUID.randomUUID()), new RegionQueries.Point("a", -1, 0, 1, UUID.randomUUID()),
            new RegionQueries.Point("a", 320, 0, 0, UUID.randomUUID())));
        var first = points.get(0);
        var even = new RegionQueries.Search(points, 0);
        var odd = new RegionQueries.Search(points, 1);
        points.clear();
        var a = even.compute();
        var b = odd.compute();
        if (a.nearby() != 1 || b.nearby() != 2 || a.comparisons() + b.comparisons() != 6)
            throw new AssertionError("Missing or duplicate cross-region pairs");
        var key = new RegionQueries.Region("a", -1, 0);
        if (!b.index().get(key).contains(first) || a.index().containsKey(key)
                || a.index().get(new RegionQueries.Region("b", 0, 0)).size() != 1)
            throw new AssertionError("Incorrect region index ownership");
    }

    private static void orderedStarts() {
        var queue = new WorldgenDispatcher.Turns();
        var turns = new ArrayList<Runnable>();
        var results = new ArrayList<Integer>();
        try {
            queue.submit(job -> { throw new RejectedExecutionException(); }, () -> results.add(-1), 14);
            throw new AssertionError("Owner rejection lost");
        } catch (RejectedExecutionException expected) {
            // A rejected turn must not steal a later admission.
        }
        for (int i = 0; i < 128; i++) {
            int id = i;
            if (!queue.submit(turns::add, () -> results.add(id), i == 2 || i >= 15 ? 14 : 0))
                throw new AssertionError("Early start rejection");
        }
        if (queue.submit(turns::add, () -> {}, 0) || !results.isEmpty()) throw new AssertionError("Owner bypass");
        turns.forEach(Runnable::run);
        if (!results.subList(0, 3).equals(List.of(2, 0, 1)) || results.stream().distinct().count() != 128)
            throw new AssertionError("Start ordering " + results);
        var target = new Key("overworld", -4, 0);
        var dependency = new ChunkPriority(new Key("overworld", -6, 2), 2);
        turns.clear();
        results.clear();
        queue.submit(turns::add, () -> results.add(1), 8);
        queue.submit(turns::add, () -> results.add(2), 0, dependency);
        ChunkPriority.flight(java.util.Map.of(target, 4));
        turns.forEach(Runnable::run);
        ChunkPriority.flight(java.util.Map.of());
        if (!results.equals(List.of(2, 1)) || dependency.bonus(0) != 0)
            throw new AssertionError("Missed late flight priority or expired target");
    }

    private static void generationLanes(boolean benchmark) throws Exception {
        var spatialPool = java.util.concurrent.Executors.newFixedThreadPool(3);
        try {
            var lane = new GenerationLane(spatialPool);
            var entered = new CountDownLatch(2);
            var adjacent = new CountDownLatch(1);
            var release = new CompletableFuture<Void>();
            var adjacentStarted = new AtomicInteger();
            lane.submit(() -> {
                entered.countDown();
                release.join();
            }, 0, null, 0, 0, 1);
            lane.submit(() -> {
                adjacentStarted.incrementAndGet();
                adjacent.countDown();
                release.join();
            }, 0, null, 2, 0, 1);
            lane.submit(() -> {
                entered.countDown();
                release.join();
            }, 0, null, 3, 0, 1);
            if (!entered.await(5, TimeUnit.SECONDS) || adjacent.getCount() == 0)
                throw new AssertionError("Overlapping region writes ran concurrently or disjoint regions serialized");
            release.complete(null);
            if (!adjacent.await(5, TimeUnit.SECONDS)) throw new AssertionError("Conflicting region job was lost");
            if (adjacentStarted.get() != 1) throw new AssertionError("Duplicated region job");

            var exclusiveEntered = new CountDownLatch(1);
            var releaseExclusive = new CompletableFuture<Void>();
            var spatialEntered = new CountDownLatch(1);
            lane.submit(() -> {
                exclusiveEntered.countDown();
                releaseExclusive.join();
            }, 0, null);
            if (!exclusiveEntered.await(5, TimeUnit.SECONDS)) throw new AssertionError("Exclusive stage stalled");
            lane.submit(spatialEntered::countDown, 0, null, 100, 100, 1);
            if (spatialEntered.await(100, TimeUnit.MILLISECONDS))
                throw new AssertionError("Spatial stage crossed an exclusive stage");
            releaseExclusive.complete(null);
            if (!spatialEntered.await(5, TimeUnit.SECONDS)) throw new AssertionError("Exclusive barrier stalled");

            var barrierEvents = new java.util.ArrayDeque<Runnable>();
            var barrierLane = new GenerationLane(barrierEvents::add, false);
            var barrierOrder = new ArrayList<String>();
            barrierLane.submit(() -> barrierOrder.add("running"), 0, null, 0, 0, 0);
            barrierLane.submit(() -> barrierOrder.add("exclusive"), 0, null);
            barrierLane.submit(() -> barrierOrder.add("behind"), 30, null, 100, 100, 0);
            barrierEvents.remove().run();
            barrierEvents.remove().run();
            barrierEvents.remove().run();
            if (!barrierOrder.equals(List.of("running", "exclusive", "behind")))
                throw new AssertionError("Priority work crossed an exclusive stage barrier");
        } finally {
            spatialPool.shutdownNow();
            spatialPool.awaitTermination(5, TimeUnit.SECONDS);
        }
        var pool = java.util.concurrent.Executors.newFixedThreadPool(3);
        var first = new GenerationLane(pool);
        var second = new GenerationLane(pool);
        var entered = new CountDownLatch(2);
        var release = new CompletableFuture<Void>();
        Runnable block = () -> {
            entered.countDown();
            release.join();
        };
        var order = new ArrayList<Integer>();
        var key = new Key("overworld", -22, 136);
        try {
            first.submit(block, 0, null);
            second.submit(block, 0, null);
            if (!entered.await(5, TimeUnit.SECONDS)) throw new AssertionError("Levels serialized");
            for (int i = 0; i < 600; i++) {
                int id = i;
                first.submit(() -> order.add(id), 0, i == 348 ? new ChunkPriority(key, 0) : null);
            }
            ChunkPriority.flight(java.util.Map.of(key, 5));
            if (!WorldgenDispatcher.START_TURNS || new ChunkPriority(key, 0).rankBonus(0) <= 21)
                throw new AssertionError("Expected enabled urgent reservation, startTurns="
                    + WorldgenDispatcher.START_TURNS + " boost=" + new ChunkPriority(key, 0).rankBonus(0));
            if (!order.isEmpty()) throw new AssertionError("Concurrent level writers");
        } finally {
            pool.shutdown();
            release.complete(null);
            if (!pool.awaitTermination(5, TimeUnit.SECONDS)) throw new AssertionError("Owner drain stalled");
            ChunkPriority.reset();
        }
        if (order.size() != 600 || order.indexOf(348) != 3 || !order.subList(0, 3).equals(List.of(0, 1, 2)))
            throw new AssertionError("Expected a late reservation after three ordinary claims, got index "
                + order.indexOf(348) + " and prefix " + order.subList(0, Math.min(6, order.size())));
        if (benchmark) System.out.printf("Test T depth 349, modeled queue delay at 9.489 ms/task: %.1f -> %.1f ms%n",
            348 * 9.489, order.indexOf(348) * 9.489);
        order.remove(Integer.valueOf(348));
        for (int i = 0; i < order.size(); i++)
            if (order.get(i) != (i < 348 ? i : i + 1)) throw new AssertionError("Lost or duplicated owner job");

        var events = new java.util.ArrayDeque<Runnable>();
        var owner = new GenerationLane(events::add);
        Executor route = task -> owner.submit(task, 0, null);
        var dependency = new CompletableFuture<Integer>();
        var result = dependency.thenComposeAsync(n -> CompletableFuture.completedFuture(n + 1), route);
        if (!events.isEmpty()) throw new AssertionError("Premature admission");
        dependency.complete(41);
        for (int i = 0; i < 8; i++) route.execute(() -> {});
        var failure = CompletableFuture.runAsync(() -> { throw new IllegalStateException(); }, route);
        var last = CompletableFuture.runAsync(() -> {}, route);
        events.remove().run();
        if (result.join() != 42 || events.size() != 1 || last.isDone()) throw new AssertionError("Owner batch");
        while (!events.isEmpty()) events.remove().run();
        if (!failure.isCompletedExceptionally() || !last.isDone()) throw new AssertionError("Owner propagation");
        var nested = CompletableFuture.completedFuture(1).thenComposeAsync(
            n -> CompletableFuture.supplyAsync(() -> n + 1, route), route);
        while (!events.isEmpty()) events.remove().run();
        if (nested.get(1, TimeUnit.SECONDS) != 2) throw new AssertionError("Captured executor stalled");

        var promotions = new AtomicInteger();
        var ranked = new WorldgenDispatcher.Turns(true, promotions, null);
        for (int i = 0; i < 40; i++) ranked.enqueue(() -> {}, 0, null);
        ranked.enqueue(() -> {}, 22, null);
        ranked.enqueue(() -> {}, 25, null);
        ranked.enqueue(() -> {}, 30, null);
        ranked.claim();
        if (promotions.get() != 1) throw new AssertionError("Counted intermediate winners");
        try {
            first.submit(() -> {}, 0, null);
            throw new AssertionError("Closed executor accepted a new batch");
        } catch (RejectedExecutionException expected) {}
    }

    private static void regionBackfill() {
        var events = new java.util.ArrayDeque<Runnable>();
        var lane = new GenerationLane(events::add, true);
        var order = new ArrayList<String>();
        lane.submit(() -> order.add("first"), 0, null, 0, 0, 1);
        lane.submit(() -> order.add("exclusive"), 0, null);
        lane.submit(() -> order.add("overlap"), 30, null, 2, 0, 1);
        lane.submit(() -> order.add("disjoint-1"), 0, null, 10, 0, 1);
        lane.submit(() -> order.add("disjoint-2"), 0, null, 20, 0, 1);
        lane.submit(() -> order.add("disjoint-3"), 0, null, 30, 0, 1);
        lane.submit(() -> order.add("disjoint-4"), 30, null, 40, 0, 1);
        if (events.size() != 4) throw new AssertionError("Disjoint region work did not fill spare slots");
        for (int i = 0; i < 4; i++) {
            events.remove().run();
            if (events.size() != Math.max(1, 3 - i))
                throw new AssertionError("The lane replenished slots past the backfill budget");
        }
        if (!order.equals(List.of("first", "disjoint-1", "disjoint-2", "disjoint-3")))
            throw new AssertionError("Overlapping work passed an active region");
        events.remove().run();
        if (!order.get(4).equals("exclusive"))
            throw new AssertionError("Exclusive work did not run after the backfilled work drained");
        while (!events.isEmpty()) events.remove().run();
        if (order.size() != 7 || !order.containsAll(List.of("overlap", "disjoint-4")))
            throw new AssertionError("Backfill lost deferred work");
    }

    private static void concurrentPipeline() {
        var center = new GenerationLane.Footprint(0, 0, 0);
        var features = new GenerationLane.Footprint(1, 2, 0);
        var spawn = new GenerationLane.Footprint(0, 0, GenerationLane.SPAWN_GROUP);
        var events = new java.util.ArrayDeque<Runnable>();
        var lane = new GenerationLane(events::add, false, 6);
        var order = new ArrayList<String>();
        lane.submit(() -> order.add("features"), 0, null, 0, 0, features);
        lane.submit(() -> order.add("read-margin"), 0, null, 2, 0, center);
        lane.submit(() -> order.add("outside"), 0, null, 3, 0, center);
        lane.submit(() -> order.add("adjacent"), 0, null, 4, 0, center);
        lane.submit(() -> order.add("features-close"), 0, null, -3, 0, features);
        lane.submit(() -> order.add("features-far"), 0, null, -4, 0, features);
        lane.submit(() -> order.add("spawn-1"), 0, null, 50, 0, spawn);
        lane.submit(() -> order.add("spawn-2"), 0, null, 90, 0, spawn);
        lane.submit(() -> order.add("cap"), 0, null, 200, 0, center);
        if (events.size() != 6) throw new AssertionError("Expected six admissions, got " + events.size());
        for (int i = 0; i < 5; i++) events.remove().run();
        if (!order.equals(List.of("features", "outside", "adjacent", "features-far", "spawn-1")))
            throw new AssertionError("Footprint admission order was " + order);
        while (!events.isEmpty()) events.remove().run();
        if (order.size() != 9 || order.indexOf("spawn-2") < order.indexOf("spawn-1"))
            throw new AssertionError("Pipeline lost or reordered grouped work: " + order);
        if (!GenerationLane.concurrentSafe(net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator.class)
                || GenerationLane.concurrentSafe(net.minecraft.world.level.chunk.ChunkGenerator.class))
            throw new AssertionError("Only vanilla generators may generate concurrently");
    }

    private static void generationPressure() {
        var budget = new ChunkPrefetch.FlightBudget();
        budget.sample(80);
        for (int i = 0; i < 6; i++) budget.adjust(budget.capacity, true, true);
        if (budget.capacity != 8) throw new AssertionError("Initial elastic capacity");
        budget.pressure(16);
        for (int i = 0; i < 9; i++) budget.pressure(0);
        budget.pressure(7);
        for (int i = 0; i < 9; i++) {
            budget.pressure(6);
            budget.adjust(6, true, true);
            if (budget.admissions(false) != 1 || budget.capacity != 6) throw new AssertionError("Premature recovery");
        }
        budget.pressure(6);
        if (budget.admissions(false) != 2) throw new AssertionError("Prediction did not resume");
        var tickets = new ChunkPrefetch.Tickets();
        var flight = tickets.budget;
        flight.pressure(374);
        var origin = new Position(UUID.randomUUID(), "overworld", 0, 8, true);
        var corridor = ChunkPlanner.imminent(origin, 4, 0, flight.lead(true), 8);
        if (flight.admissions(true) != 2 || corridor.stream().noneMatch(t -> t.arrival() == 12)
                || flight.lead(false) >= 14) throw new AssertionError("Missing Test U collision lead");
        var targets = List.of(new Target(new Key("overworld", 1, 0), origin, 3),
            new Target(new Key("overworld", 2, 0), origin, 12),
            new Target(new Key("overworld", 3, 0), origin, 14),
            new Target(new Key("overworld", 4, 0), origin, 15));
        var acquired = new ArrayList<Double>();
        java.util.function.Function<Target, ChunkPrefetch.Request> acquire = target -> {
            acquired.add(target.arrival());
            return new ChunkPrefetch.Request(() -> false, () -> {}, () -> new CompletableFuture<>());
        };
        tickets.imminent(targets, 0, flight.admissions(true), true, acquire);
        if (!acquired.equals(List.of(3.0, 12.0))) throw new AssertionError("Lost second admission");
        tickets.imminent(targets, 5, flight.admissions(false), false, acquire);
        if (acquired.size() != 2) throw new AssertionError("Legacy cutoff changed");
        tickets.imminent(targets, 10, flight.admissions(true), true, acquire);
        if (!acquired.equals(List.of(3.0, 12.0, 14.0)) || tickets.reserved != 2)
            throw new AssertionError("Duplicate or distant congestion admission");
        tickets.expire(Long.MAX_VALUE);
        try (var terrain = new ChunkWorkers(4, 8); var dispatch = new ChunkWorkers(2, 8, "worldgen")) {
            var policy = new AdaptiveWorkers(terrain, dispatch, null);
            for (int i = 0; i < 3; i++) policy.adjust(8, .3, 0, 0, 349);
            if (dispatch.threads() != 2) throw new AssertionError("Idle pool grew");
            for (int i = 0; i < 3; i++) policy.adjust(8, .3, 0, 1, 16);
            if (dispatch.threads() != 3 || terrain.threads() != 4) throw new AssertionError("Ready demand ignored");
        }
    }

    private static void scaling() throws Exception {
        try (var terrain = new ChunkWorkers(4, 8); var dispatch = new ChunkWorkers(2, 8, "worldgen")) {
            var policy = new AdaptiveWorkers(terrain, dispatch,
                (com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean());
            for (int i = 0; i < 20; i++) {
                policy.adjust(8, i % 2 == 0 ? .55 : .97, 8, 0);
                if (terrain.threads() != 4) throw new AssertionError("Oscillating CPU triggered resize");
            }
            policy.adjust(8, .33, 8, 0);
            policy.adjust(8, .33, 8, 0);
            if (terrain.threads() != 4) throw new AssertionError("One sample triggered growth");
            policy.adjust(8, .33, 8, 0);
            var entered = new CountDownLatch(5);
            var gate = new CompletableFuture<Void>();
            try {
                for (int i = 0; i < 5; i++) terrain.submit(() -> { entered.countDown(); gate.join(); }, 0);
                if (!entered.await(5, TimeUnit.SECONDS)) throw new AssertionError("Fifth worker did not start");
                policy.adjust(8, .35, 8, 4);
                if (terrain.threads() != 5) throw new AssertionError("CPU reserve exceeded");
                policy.adjust(8, .97, 8, 0);
                if (terrain.threads() != 5) throw new AssertionError("Transient overload");
                policy.adjust(8, .97, 8, 0);
                policy.adjust(8, .97, 8, 0);
                if (terrain.threads() != 4) throw new AssertionError("Failed to shed load");
                for (int i = 0; i < 9; i++) policy.adjust(8, .25, 0, 6);
                if (dispatch.threads() != 2) throw new AssertionError("Overload rebound");
                policy.adjust(8, .25, 0, 6);
                if (dispatch.threads() != 3) throw new AssertionError("Dispatcher did not grow");
                for (int i = 0; i < 12; i++) policy.adjust(8, .2, 0, 0);
                if (terrain.threads() != 2 || dispatch.threads() != 2) throw new AssertionError("Idle shrink");
                policy.adjust(8, -1, 10, 0);
                if (terrain.threads() != 2) throw new AssertionError("Scaled up without CPU metrics");
                policy.adjust(2, .2, 10, 0);
                if (terrain.threads() != 1 || dispatch.threads() != 1) throw new AssertionError("CPU quota shrink");
            } finally {
                gate.complete(null);
            }
        }
    }

    private static void entityMotion() {
        var moving = new EntityMotion.Body(UUID.randomUUID(), .5, 15.5, -1, 1, 1);
        var bodies = new ArrayList<>(List.of(moving));
        var batch = new EntityMotion.Batch(bodies);
        bodies.clear();
        var result = batch.compute();
        if (result.size() != 3 || !result.contains(new EntityMotion.Crossing(moving, -1, 1))
                || !moving.valid(-.5, 16.5, -1, 1) || moving.valid(50, 16, -1, 1)
                || moving.valid(1, 15, 1, -1)) throw new AssertionError("Stale or incomplete sweep");
        var key = new Key("overworld", -1, 1);
        var stage = new ChunkPriority(key, 1);
        ChunkPriority.entities(java.util.Set.of(key));
        if (stage.bonus(0) <= 0 || stage.bonus(8) != 8) throw new AssertionError("Entity displaced FULL");
        ChunkPriority.entities(java.util.Set.of());
        if (stage.bonus(0) != 0) throw new AssertionError("Expired entity hint");
    }

    private static void terrainWorkers() throws Exception {
        var busy = new CompletableFuture<Void>();
        var started = new CountDownLatch(1);
        var drained = new CountDownLatch(3);
        var observed = new ArrayList<Integer>();
        try (var pool = new ChunkWorkers(1, 4)) {
            pool.submit(() -> { started.countDown(); busy.join(); }, 0);
            if (!started.await(5, TimeUnit.SECONDS)) throw new AssertionError("No worker");
            var far = new Key("a", 3, 4);
            var close = new Key("a", 4, 5);
            pool.submit(() -> { observed.add(1); drained.countDown(); }, 0, new ChunkPriority(far, 0));
            pool.submit(() -> { observed.add(2); drained.countDown(); }, 0, new ChunkPriority(close, 0));
            pool.executor(Runnable::run, false, true).execute(() -> { observed.add(3); drained.countDown(); });
            ChunkPriority.flight(java.util.Map.of(far, 25, close, 1));
            busy.complete(null);
            if (!drained.await(5, TimeUnit.SECONDS) || !observed.equals(List.of(3, 2, 1)))
                throw new AssertionError("Queued deadline refresh displaced cleanup " + observed);
        } finally {
            busy.complete(null);
            ChunkPriority.reset();
        }
        var entered = new CountDownLatch(4);
        var release = new CompletableFuture<Void>();
        var fallback = new ArrayList<Runnable>();
        try (var workers = new ChunkWorkers(4, 4)) {
            Executor terrain = workers.executor(fallback::add, false, false);
            var tasks = new ArrayList<CompletableFuture<Thread>>();
            for (int i = 0; i < 4; i++) tasks.add(CompletableFuture.supplyAsync(() -> {
                entered.countDown();
                release.join();
                return Thread.currentThread();
            }, terrain));
            if (!entered.await(5, TimeUnit.SECONDS)) throw new AssertionError("Terrain tasks serialized");
            var overflow = CompletableFuture.supplyAsync(() -> 42, terrain);
            if (overflow.isDone() || fallback.size() != 1) throw new AssertionError("Missing vanilla backpressure");
            fallback.remove(0).run();
            release.complete(null);
            if (overflow.join() != 42 || tasks.stream().map(CompletableFuture::join).distinct().count() != 4)
                throw new AssertionError("Incorrect terrain results");
        } finally {
            release.complete(null);
        }

        var gate = new CompletableFuture<Void>();
        var order = new ArrayList<String>();
        var workers = new ChunkWorkers(1, 6);
        try {
            Executor normal = workers.executor(fallback::add, false, false);
            Executor urgent = workers.executor(fallback::add, true, false);
            Executor cleanup = workers.executor(fallback::add, false, true);
            normal.execute(gate::join);
            var last = CompletableFuture.runAsync(() -> order.add("normal"), normal);
            urgent.execute(() -> order.add("urgent"));
            var failure = new IllegalStateException("terrain failure");
            var failed = CompletableFuture.failedFuture(failure).whenCompleteAsync((result, error) -> {
                if (error == failure) order.add("release");
            }, cleanup);
            workers.close();
            normal.execute(() -> order.add("after shutdown"));
            gate.complete(null);
            last.get(5, TimeUnit.SECONDS);
            if (!order.equals(List.of("release", "urgent", "normal")) || fallback.size() != 1)
                throw new AssertionError(order);
            fallback.remove(0).run();
            try {
                failed.join();
                throw new AssertionError("Noise failure lost");
            } catch (CompletionException expected) {
                if (expected.getCause() != failure) throw expected;
            }
        } finally {
            gate.complete(null);
            workers.close();
        }
    }

    private static void await(BooleanSupplier ready) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!ready.getAsBoolean()) {
            if (System.nanoTime() >= deadline) throw new AssertionError("Timed out");
            Thread.sleep(1);
        }
    }

    private static void priorityAndCapacity() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var order = new ArrayList<Integer>();
        var applied = new ArrayList<Integer>();
        try (var pool = new Scheduler(1, 5)) {
            pool.submit(NORMAL, () -> {
                entered.countDown();
                release.await();
                return 0;
            }, () -> false, applied::add);
            await(() -> entered.getCount() == 0);
            var cancelled = pool.submit(URGENT, () -> -1, () -> true, applied::add);
            cancelled.cancel();
            for (int i : List.of(1, 2, 3, 4)) {
                pool.submit(i == 2 || i == 3 ? URGENT : BACKGROUND, () -> {
                    order.add(i);
                    return i;
                }, () -> true, applied::add);
            }
            try {
                pool.submit(NORMAL, () -> 5, () -> true, applied::add);
                throw new AssertionError("Queue admitted too many jobs");
            } catch (RejectedExecutionException expected) {}
            release.countDown();
            await(() -> {
                int before = applied.size();
                pool.drain(1);
                if (applied.size() - before > 1) throw new AssertionError("Drain exceeded budget");
                return applied.size() == 4;
            });
            if (!order.equals(List.of(2, 3, 1, 4)) || !order.equals(applied))
                throw new AssertionError("Unexpected execution or delivery: " + order + " / " + applied);
        }
    }

    private static void ownershipAndShutdown() throws Exception {
        var owner = Thread.currentThread();
        var started = new CountDownLatch(2);
        var stopped = new CountDownLatch(2);
        var results = new ArrayList<Thread>();
        var pool = new Scheduler(2, 2);
        try (pool) {
            for (int i = 0; i < 2; i++) {
                pool.submit(NORMAL, () -> {
                    try {
                        pool.drain(1);
                        throw new AssertionError("Worker received server access");
                    } catch (IllegalStateException expected) {}
                    started.countDown();
                    if (!started.await(3, TimeUnit.SECONDS)) throw new AssertionError("No concurrent worker");
                    return Thread.currentThread();
                }, () -> Thread.currentThread() == owner, worker -> {
                    if (Thread.currentThread() != owner) throw new AssertionError("Wrong delivery thread");
                    results.add(worker);
                });
            }
            await(() -> {
                pool.drain(2);
                return results.size() == 2;
            });
            if (results.contains(owner) || results.get(0) == results.get(1)) throw new AssertionError(results);
            var running = new CountDownLatch(2);
            for (int i = 0; i < 2; i++) {
                pool.submit(NORMAL, () -> {
                    running.countDown();
                    try {
                        Thread.sleep(30000);
                        return 1;
                    } finally {
                        stopped.countDown();
                    }
                }, () -> true, value -> { throw new AssertionError("Applied during shutdown"); });
            }
            await(() -> running.getCount() == 0);
        }
        if (stopped.getCount() != 0) throw new AssertionError("Workers survived shutdown");
        try {
            pool.submit(URGENT, () -> 1, () -> true, ignored -> {});
            throw new AssertionError("Accepted work after close");
        } catch (RejectedExecutionException expected) {}
    }

    private static void loopTiming() {
        var window = new TickWindow();
        var flying = new TickWindow.WorldSnapshot(1, 1);
        var idle = new TickWindow.WorldSnapshot(0, 0);
        long now = 0;
        for (int i = 0; i < 1200; i++) {
            if (window.begin(now, i == 1199 ? flying : idle) != null) throw new AssertionError("Early report");
            now += i == 1199 ? 51_000_000 : 50_000_000;
            window.end(now);
        }
        now += 21_340_000_000L;
        var snapshot = window.begin(now, idle);
        TickWindow.Snapshot next = null;
        for (int i = 0; i < 1200; i++) {
            window.end(now + 1);
            now += 3;
            next = window.begin(now, idle);
        }
        if (next.compute().maxLoop() != 3 || next.compute().loopP99() != 3)
            throw new AssertionError("Gap carried into next window");
        var result = snapshot.compute();
        if (result.maxLoop() != 21_391_000_000L || result.maxGap() != 21_340_000_000L
                || result.overBudget() != 1 || result.max() != 51_000_000 || result.slowestLoop() != flying)
            throw new AssertionError(result);
    }

    private static void prediction() {
        UUID id = UUID.randomUUID();
        Position start = new Position(id, "overworld", 10, -1, true);
        Position west = new Position(id, "overworld", 0, -1, true);
        var motions = new ArrayList<>(List.of(new Motion(start, west)));
        var planner = new ChunkPlanner(motions, 8, false);
        motions.clear();
        var route = planner.compute();
        if (route.size() != 11 || !route.get(0).key().equals(new Key("overworld", -1, -1))
                || route.get(10).key().x() != -11) throw new AssertionError(route);
        Position portal = new Position(id, "nether", 0, -1, true);
        Position teleport = new Position(id, "overworld", 500, -1, true);
        Position landed = new Position(id, "overworld", 0, -1, false);
        var imminent = ChunkPlanner.imminent(west, -3, 0);
        if (imminent.isEmpty() || imminent.stream().anyMatch(t -> t.arrival() > 8)
                || !ChunkPlanner.imminent(landed, -3, 0).isEmpty()
                || !ChunkPlanner.imminent(west, Double.NaN, 1).isEmpty())
            throw new AssertionError("Unbounded immediate trajectory");
        Target first = route.get(0);
        if (!first.valid(west) || first.valid(portal) || first.valid(teleport) || first.valid(landed))
            throw new AssertionError("Stale result validation");
        var skipped = new ChunkPlanner(List.of(new Motion(west, portal), new Motion(west, teleport),
            new Motion(west, west)), 8, true);
        if (!skipped.compute().isEmpty()) throw new AssertionError("Unusable motion produced work");
        var slower = new Motion(new Position(id, "nether", 0, 0, false),
            new Position(id, "nether", 5, 0, false));
        var shared = new ChunkPlanner(List.of(slower, new Motion(start, west)), 8, false).compute();
        if (!shared.get(0).equals(first) || shared.size() != 13) throw new AssertionError(shared);
        var diagonal = new Motion(new Position(id, "overworld", 9, 9, true),
            new Position(id, "overworld", 15, 15, true));
        var keys = new ChunkPlanner(List.of(diagonal), 8, true).compute().stream().map(Target::key).toList();
        if (!keys.subList(0, 3).containsAll(List.of(new Key("overworld", 1, 1),
                new Key("overworld", 1, 0), new Key("overworld", 0, 1)))
                || keys.stream().distinct().count() != keys.size())
            throw new AssertionError("Incomplete collision corridor " + keys);
    }

    private static void reservedTurns() {
        var queue = new WorldgenDispatcher.Turns(true);
        var turns = new ArrayList<Runnable>();
        var results = new ArrayList<Integer>();
        for (int i = 0; i < 40; i++) {
            int id = i;
            queue.submit(turns::add, () -> results.add(id), 0);
        }
        var key = new Key("overworld", 5, 4);
        for (int i = 40; i < 43; i++) {
            int id = i;
            queue.submit(turns::add, () -> results.add(id), 0, new ChunkPriority(key, 0));
        }
        ChunkPriority.flight(java.util.Map.of(key, 5));
        turns.forEach(Runnable::run);
        ChunkPriority.reset();
        if (!results.subList(0, 5).equals(List.of(40, 0, 1, 2, 41))
                || results.size() != 43 || results.stream().distinct().count() != 43)
            throw new AssertionError("Reservation bypass or fairness " + results);
    }

    private static void flightBursts(boolean report) {
        // Test U's three high-pressure flight windows. The fourth window had no ray observations.
        int[] depths = {60, 85, 63};
        int[] serviceUs = {7228, 10146, 7522};
        var key = new Key("overworld", -4, 8);
        for (int eta : new int[] {3, 12, 14, 16}) {
            long[] wait = new long[2];
            ChunkPriority.flight(java.util.Map.of(key, eta));
            for (int w = 0; w < depths.length; w++) for (int phase = 0; phase < 4; phase++) {
                for (int mode = 0; mode < 2; mode++) {
                    var queue = new WorldgenDispatcher.Turns(true);
                    for (int i = 0; i < phase; i++) {
                        queue.enqueue(() -> {}, 0, null);
                        queue.claim(mode == 1).run();
                    }
                    var order = new ArrayList<Integer>();
                    for (int i = 0; i < depths[w]; i++) {
                        int id = i;
                        queue.enqueue(() -> order.add(id), 0, i == depths[w] - 1 ? new ChunkPriority(key, 0) : null);
                    }
                    while (queue.size() > 0) queue.claim(mode == 1).run();
                    int index = order.indexOf(depths[w] - 1);
                    if (index < 0 || order.stream().distinct().count() != depths[w]
                            || mode == 1 && eta <= 14 && index > 3) throw new AssertionError("Flight turn lost");
                    wait[mode] += (long) index * serviceUs[w];
                }
            }
            ChunkPriority.reset();
            if (eta == 12 || eta == 14 ? wait[1] >= wait[0] : wait[1] != wait[0])
                throw new AssertionError("Wrong flight reservation window");
            if (report) System.out.printf("Test U modeled ETA %d queue wait: %.1f -> %.1f ms%n",
                eta, wait[0] / 12000.0, wait[1] / 12000.0);
        }
    }

    private static void structureBursts(boolean report) {
        // Test O mailbox peaks and mean structure service times. The mix and arrival order are synthetic.
        int[] depths = {56, 128, 59, 58};
        int[] serviceUs = {16827, 11149, 11669, 11420};
        try (var pool = new ChunkWorkers(1, 1)) {
            var dispatcher = new WorldgenDispatcher(pool);
            var target = new Key("overworld", 1, 2);
            for (int eta : new int[]{4, 20}) {
                for (int count : new int[]{1, 4, 8}) {
                    long[] wait = new long[2];
                    int delay = 0;
                    for (int w = 0; w < depths.length; w++) for (int phase = 0; phase < 4; phase++) {
                        int depth = depths[w];
                        int[] baseline = new int[depth];
                        for (int mode = 0; mode < 2; mode++) {
                            var queue = mode == 0 ? new WorldgenDispatcher.Turns() : dispatcher.startQueue();
                            for (int i = 0; i < phase; i++) queue.submit(Runnable::run, () -> {}, 0);
                            var turns = new ArrayList<Runnable>();
                            var order = new ArrayList<Integer>();
                            for (int i = 0; i < depth; i++) {
                                int id = i;
                                var key = i < depth - count ? new Key("overworld", 100 + i, 2) : target;
                                if (!queue.submit(turns::add, () -> order.add(id), 0, new ChunkPriority(key, 0)))
                                    throw new AssertionError("Lost structure admission");
                            }
                            ChunkPriority.flight(java.util.Map.of(target, eta));
                            turns.forEach(Runnable::run);
                            ChunkPriority.reset();
                            if (order.size() != depth || order.stream().distinct().count() != depth)
                                throw new AssertionError("Missing or duplicate structure callback");
                            for (int i = 0; i < depth; i++) {
                                int id = order.get(i);
                                if (mode == 0) baseline[id] = i;
                                if (id >= depth - count) wait[mode] += (long) i * serviceUs[w];
                                else delay = Math.max(delay, i - baseline[id]);
                            }
                        }
                    }
                    if (eta == 4 ? wait[1] >= wait[0] : wait[1] != wait[0])
                        throw new AssertionError("Incorrect structure urgency at ETA " + eta);
                    if (delay > count) throw new AssertionError("Unrelated starts reordered");
                    if (report) System.out.printf("Synthetic starts ETA=%d count=%d mean wait %.1f -> %.1f ms, "
                        + "max extra ordinary turns=%d%n", eta, count, wait[0] / (16000.0 * count),
                        wait[1] / (16000.0 * count), delay);
                }
            }
        }
    }

    private static void adaptiveFlight() {
        var budget = new ChunkPrefetch.FlightBudget();
        var origin = new Position(UUID.randomUUID(), "overworld", 0, 0, true);
        for (int i = 0; i < 30; i++) budget.sample(65);
        var far = ChunkPlanner.imminent(origin, 4, 0, budget.horizon(), 8);
        if (far.stream().noneMatch(t -> t.arrival() > 20) || far.stream().anyMatch(t -> t.arrival() > 36))
            throw new AssertionError("Slow publication did not extend bounded lead");
        budget.adjust(6, true, true);
        budget.adjust(6, true, true);
        if (budget.capacity != 6) throw new AssertionError("Grew on transient pressure");
        for (int i = 0; i < 30; i++) budget.adjust(budget.capacity, true, true);
        if (budget.capacity != 12) throw new AssertionError("No bounded capacity growth");
        budget.adjust(12, true, false);
        if (budget.capacity != 11) throw new AssertionError("Ignored tick pressure");
        for (int i = 0; i < 40; i++) {
            budget.sample(1);
            budget.adjust(12, false, true);
        }
        if (budget.capacity != 6 || budget.horizon() != 8) throw new AssertionError("Did not recover");
    }

    private static void tickets() {
        var tickets = new ChunkPrefetch.Tickets();
        var origin = new Position(UUID.randomUUID(), "overworld", 0, 0, true);
        var targets = new ArrayList<Target>();
        for (int i = 0; i < 8; i++) targets.add(new Target(new Key("overworld", i, 0), origin, i));
        targets.add(2, targets.get(1));
        var acquired = new ArrayList<Key>();
        var released = new ArrayList<Key>();
        for (int tick : List.of(0, 5, 10, 15)) {
            int added = tickets.admit(targets, tick, target -> {
                if (target.key().x() == 0) return null;
                if (acquired.contains(target.key())) throw new AssertionError("Duplicate request");
                acquired.add(target.key());
                return new ChunkPrefetch.Request(() -> target.key().x() == 1, () -> released.add(target.key()),
                    () -> { throw new AssertionError("Unexpected request"); });
            });
            if (added != (tick == 15 ? 0 : 2)) throw new AssertionError("Admission limit");
        }
        tickets.expire(16);
        tickets.observe(acquired.get(0), true);
        tickets.observe(acquired.get(1), false);
        tickets.observe(new Key("nether", 1, 0), false);
        tickets.expire(79);
        if (!released.isEmpty()) throw new AssertionError("Early expiry");
        tickets.expire(80);
        if (tickets.loaded != 1 || tickets.readyTicks != 16 || tickets.expired != 1
                || tickets.hits != 1 || tickets.misses != 1) throw new AssertionError("Incorrect ticket metrics");
        if (released.size() != 2 || !released.containsAll(acquired.subList(0, 2)))
            throw new AssertionError("Wrong expiry batch");
        tickets.expire(Long.MAX_VALUE);
        tickets.expire(Long.MAX_VALUE);
        if (released.size() != 6 || !released.containsAll(acquired)) throw new AssertionError("Ticket leak");
    }

    private static void readiness() {
        var tickets = new ChunkPrefetch.Tickets();
        var origin = new Position(UUID.randomUUID(), "overworld", 0, 0, true);
        var key = new Key("overworld", 1, 1);
        var future = new CompletableFuture<Boolean>();
        var released = new AtomicInteger();
        var loaded = new java.util.concurrent.atomic.AtomicBoolean();
        tickets.admit(List.of(new Target(key, origin, 8)), 0, target ->
            new ChunkPrefetch.Request(loaded::get, released::incrementAndGet, () -> future));
        tickets.pump();
        tickets.pump();
        if (tickets.started != 1 || future.isDone()) throw new AssertionError("Duplicate or blocked request");
        future.complete(true);
        tickets.expire(10);
        tickets.recycle(java.util.Set.of(), 10);
        if (released.get() != 0) throw new AssertionError("Released before publication");
        loaded.set(true);
        tickets.expire(11);
        tickets.recycle(java.util.Set.of(key), 11);
        if (released.get() != 0) throw new AssertionError("Dropped corridor ticket");
        tickets.recycle(java.util.Set.of(), 12);
        tickets.expire(Long.MAX_VALUE);
        if (released.get() != 1 || tickets.recycled != 1) throw new AssertionError("Ticket not recycled once");
        var attempts = new AtomicInteger();
        tickets.admit(List.of(new Target(key, origin, 8)), 14, target ->
            new ChunkPrefetch.Request(() -> false, released::incrementAndGet,
                () -> CompletableFuture.completedFuture(attempts.incrementAndGet() > 1)));
        for (int i = 0; i < 5; i++) tickets.pump();
        tickets.expire(Long.MAX_VALUE);
        if (attempts.get() != 2 || tickets.unavailable != 1 || released.get() != 2)
            throw new AssertionError("Missing holder not retried or successful request repeated");
    }

    private static void benchmark() throws Exception {
        var cpu = ManagementFactory.getThreadMXBean();
        var ready = new CountDownLatch(2);
        var times = new ArrayList<Long>();
        try (var pool = new Scheduler(2, 2)) {
            long start = System.nanoTime();
            for (int i = 0; i < 2; i++) {
                pool.submit(NORMAL, () -> {
                    ready.countDown();
                    ready.await();
                    long begin = cpu.getCurrentThreadCpuTime();
                    long end = System.nanoTime() + 500_000_000L;
                    while (System.nanoTime() < end) Thread.onSpinWait();
                    return cpu.getCurrentThreadCpuTime() - begin;
                }, () -> true, times::add);
            }
            await(() -> {
                pool.drain(2);
                return times.size() == 2;
            });
            long elapsed = System.nanoTime() - start;
            System.out.printf("Two workers: %.1f ms CPU in %.1f ms wall time%n",
                (times.get(0) + times.get(1)) / 1e6, elapsed / 1e6);
        }
    }
}
