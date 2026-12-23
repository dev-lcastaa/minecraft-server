package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.concurrent.RejectedExecutionException;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;

@Mod("forgescale")
public final class ForgeScale {
    private Scheduler scheduler;
    private TickWindow window;
    private ChunkPrefetch prefetch;
    private AdaptiveWorkers adaptive;
    private EntityMotion motion;
    private PathProbe paths;
    private RegionQueries regions;
    private long tickStart;
    private boolean onTime;

    public ForgeScale() {
        MinecraftForge.EVENT_BUS.addListener(this::started);
        MinecraftForge.EVENT_BUS.addListener(this::stopping);
        MinecraftForge.EVENT_BUS.addListener(this::stopped);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, this::begin);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::end);
        if (Boolean.getBoolean("forgescale.entityMotion") || Boolean.getBoolean("forgescale.shadowPaths")
                || Boolean.getBoolean("forgescale.regionQueries"))
            MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::living);
    }

    private void living(LivingEvent.LivingTickEvent event) {
        var active = motion;
        if (active != null) active.capture(event, scheduler);
        var probe = paths;
        if (probe != null) probe.capture(event, scheduler, regions);
        var nearby = regions;
        if (nearby != null) nearby.capture(event);
    }

    private void started(ServerStartedEvent event) {
        if (LevelRandom.ENABLED || ChunkPrefetch.ASYNC) {
            int verified = 0;
            for (var level : event.getServer().m_129785_()) {
                if (LevelRandom.ENABLED && !(level.m_213780_() instanceof LevelRandom))
                    throw new IllegalStateException("ForgeScale shared RNG missing in " + level.m_46472_().m_135782_());
                if (ChunkPrefetch.ASYNC && !(level.m_7726_() instanceof ChunkReadiness))
                    throw new IllegalStateException("ForgeScale FULL bridge missing in " + level.m_46472_().m_135782_());
                verified++;
            }
            if (LevelRandom.ENABLED) LogUtils.getLogger().info("ForgeScale shared RNG verified in {} levels", verified);
            if (ChunkPrefetch.ASYNC) LogUtils.getLogger().info("ForgeScale FULL bridge verified in {} levels", verified);
        }
        window = new TickWindow();
        ChunkPipeline.start();
        ChunkPriority.reset();
        LogUtils.getLogger().info("ForgeScale urgent dependencies={} aquifer indices={}",
            ChunkPriority.ENABLED, TerrainMath.AQUIFER_INDICES);
        NoiseGraph.start();
        LogUtils.getLogger().info("ForgeScale aquifer surface={}", AquiferSurface.ENABLED);
        LogUtils.getLogger().info("ForgeScale terrain math={}", TerrainMath.ENABLED);
        LogUtils.getLogger().info("ForgeScale aquifer search={}", TerrainMath.AQUIFER_SEARCH);
        LogUtils.getLogger().info("ForgeScale fluid noise={} start noise={}", ColumnNoise.FLUID, ColumnNoise.START);
        HeightCache.start();
        PathTrace.start();
        PathBudget.start();
        SolidEntities.start();
        ParallelSelect.start();
        LogUtils.getLogger().info("ForgeScale release noise={}", NoiseRelease.ENABLED);
        LogUtils.getLogger().info("ForgeScale parallel selectors={}", ParallelSelect.ENABLED);
        LogUtils.getLogger().info("ForgeScale solid entity lookup={}", SolidEntities.ENABLED);
        LogUtils.getLogger().info("ForgeScale path budget us={}", PathBudget.NANOS / 1000);
        LogUtils.getLogger().info("ForgeScale path trace={}", PathTrace.ENABLED);
        LogUtils.getLogger().info("ForgeScale lock-free entity data={}", EntityDataMap.ENABLED);
        LogUtils.getLogger().info("ForgeScale predicate references={}", PredicateRefs.ENABLED);
        LogUtils.getLogger().info("ForgeScale fast selectors={}", TypedEntityMap.ENABLED);
        LogUtils.getLogger().info("ForgeScale compiled functions={}", FunctionRunner.ENABLED);
        adaptive = AdaptiveWorkers.start(ChunkWorkers.start(), WorldgenDispatcher.start());
        LogUtils.getLogger().info("ForgeScale generation lanes={} pressure={} parallelRegions={} regionBackfill={} "
                + "concurrentPipeline={} parallelStarts={} generationParallelism={}",
            GenerationLane.ENABLED, GenerationLane.PRESSURE, GenerationLane.REGIONS, GenerationLane.BACKFILL,
            GenerationLane.PIPELINE, GenerationLane.PARALLEL_STARTS, GenerationLane.PARALLELISM);
        StructureHeights.start();
        LogUtils.getLogger().info("ForgeScale flight reserve={} spatial probes={}", ChunkPrefetch.RESERVE, StructureHeights.SPATIAL);
        LogUtils.getLogger().info("ForgeScale shared level random={} column noise={} start columns={}",
            LevelRandom.ENABLED, ColumnNoise.ENABLED && AquiferSurface.ENABLED, StructureHeights.COLUMNS);
        LogUtils.getLogger().info("ForgeScale chunk trace={}", ChunkPipeline.ENABLED);
        int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 4));
        if (Boolean.parseBoolean(System.getProperty("forgescale.scheduler", "true"))) {
            scheduler = new Scheduler(threads, 64);
        }
        LogUtils.getLogger().info("ForgeScale scheduler workers={}", scheduler == null ? 0 : threads);
        if (Boolean.getBoolean("forgescale.entityMotion")) {
            if (scheduler != null && ChunkPriority.ENABLED) motion = new EntityMotion();
            else LogUtils.getLogger().warn("ForgeScale entity motion requires scheduler and urgent dependencies");
        }
        LogUtils.getLogger().info("ForgeScale entity motion={}", motion != null);
        if (Boolean.getBoolean("forgescale.shadowPaths")) {
            if (scheduler != null) paths = new PathProbe();
            else LogUtils.getLogger().warn("ForgeScale shadow paths require scheduler");
        }
        LogUtils.getLogger().info("ForgeScale shadow paths={}", paths != null);
        if (Boolean.getBoolean("forgescale.regionQueries")) {
            if (scheduler != null) regions = new RegionQueries();
            else LogUtils.getLogger().warn("ForgeScale region queries require scheduler");
        }
        LogUtils.getLogger().info("ForgeScale region queries={}", regions != null);
        LogUtils.getLogger().info("ForgeScale adaptive flight={} elastic tickets={} collision turns={} split density={}",
            ChunkPrefetch.ADAPTIVE, ChunkPrefetch.ELASTIC, WorldgenDispatcher.COLLISION_TURNS, StructureHeights.SPLIT);
        LogUtils.getLogger().info("ForgeScale deadlines={} async readiness={} structure density={} fast wrap={} region index={}",
            ChunkPriority.DEADLINES, ChunkPrefetch.ASYNC, StructureHeights.DENSITY, TerrainMath.FAST_WRAP,
            regions != null && RegionQueries.INDEX);
        if (Boolean.getBoolean("forgescale.prefetch")) {
            if (scheduler == null) {
                LogUtils.getLogger().warn("ForgeScale prefetch disabled: scheduler required");
            } else {
                prefetch = new ChunkPrefetch();
                LogUtils.getLogger().info("ForgeScale predictive chunk tickets enabled, collision corridor={} flight priority={}",
                    ChunkPrefetch.CORRIDOR, ChunkPrefetch.CORRIDOR && ChunkPriority.FLIGHT);
            }
        }
        LoadedQueries.reset(prefetch);
        LogUtils.getLogger().info("ForgeScale loaded-only look checks={}", LoadedQueries.ENABLED);
        LogUtils.getLogger().info("ForgeScale loaded-only light placement={}", LoadedPredicates.ENABLED);
    }

    private void stopping(ServerStoppingEvent event) {
        if (regions != null) regions.cancel();
        regions = null;
        if (paths != null) paths.cancel();
        paths = null;
        if (motion != null) motion.cancel();
        motion = null;
        adaptive = null;
        ChunkPriority.reset();
        HeightCache.stop();
        NoiseGraph.stop();
        WorldgenDispatcher.stop();
        StructureHeights.stop();
        ChunkWorkers.stop();
        ChunkPipeline.stop();
        LoadedPredicates.report();
        if (prefetch != null) prefetch.close();
        prefetch = null;
        LoadedQueries.reset(null);
    }

    private void stopped(ServerStoppedEvent event) {
        regions = null;
        paths = null;
        motion = null;
        adaptive = null;
        ChunkPriority.reset();
        HeightCache.stop();
        NoiseGraph.stop();
        WorldgenDispatcher.stop();
        StructureHeights.stop();
        ChunkWorkers.stop();
        if (scheduler != null) scheduler.close();
        scheduler = null;
        window = null;
        SolidEntities.stop();
        ParallelSelect.stop();
        prefetch = null;
        tickStart = 0;
        LoadedQueries.reset(null);
    }

    private void begin(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.START || window == null) return;
        long now = System.nanoTime();
        onTime = now - tickStart < 100_000_000L;
        tickStart = now;
        PathBudget.tick();
        if (scheduler != null) scheduler.drain(8);
        if (prefetch != null) prefetch.beginTick(event.getServer());
        if (motion != null) motion.advance();
        if (paths != null) paths.advance();
        if (regions != null) regions.advance();
        if (adaptive != null) adaptive.tick();
        var players = event.getServer().m_6846_().m_11314_();
        int gliding = 0;
        for (var player : players) if (player.m_21255_()) gliding++;
        var snapshot = window.begin(now, new TickWindow.WorldSnapshot(players.size(), gliding));
        if (snapshot != null) {
            ChunkPipeline.report();
            ChunkPriority.report();
            NoiseGraph.report();
            HeightCache.report();
            ChunkWorkers.report();
            WorldgenDispatcher.report();
            GenerationLane.report();
            StructureHeights.report();
            ColumnNoise.report();
            LoadedQueries.report();
            LoadedPredicates.report();
            PathTrace.report(1200);
            PathBudget.report();
            ParallelSelect.report();
            summarize(snapshot);
        }
    }

    private void end(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || window == null) return;
        if (motion != null) motion.flush(scheduler);
        if (regions != null) regions.flush(scheduler);
        if (prefetch != null) {
            boolean spare = onTime && System.nanoTime() - tickStart < 40_000_000L && event.haveTime();
            prefetch.endTick(event.getServer(), scheduler, spare);
        }
        window.end(System.nanoTime());
    }

    private void summarize(TickWindow.Snapshot snapshot) {
        if (scheduler != null) {
            TickWindow current = window;
            try {
                scheduler.submit(Scheduler.Priority.BACKGROUND, snapshot, () -> current == window, ForgeScale::log);
                return;
            } catch (RejectedExecutionException full) {
                LogUtils.getLogger().warn("ForgeScale scheduler full; summarizing ticks inline", full);
            }
        }
        log(snapshot.compute());
    }

    private static void log(TickWindow.Report report) {
        LogUtils.getLogger().info("ForgeScale 1200 ticks (us): p50={} p95={} p99={} max={} over50ms={} parallelSave={} "
                + "loopMax={} gapMax={} loopPlayers={} loopGliding={} loopP99={}",
            report.median() / 1000, report.p95() / 1000, report.p99() / 1000, report.max() / 1000,
            report.overBudget(), Boolean.getBoolean("forgescale.parallelSave"), report.maxLoop() / 1000,
            report.maxGap() / 1000, report.slowestLoop().players(), report.slowestLoop().gliding(),
            report.loopP99() / 1000);
    }
}
