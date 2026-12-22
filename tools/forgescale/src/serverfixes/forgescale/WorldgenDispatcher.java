package serverfixes.forgescale;

import com.mojang.datafixers.util.Either;
import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

public final class WorldgenDispatcher {
    private static volatile WorldgenDispatcher current;
    private final ChunkWorkers workers;
    private final AtomicInteger serial = new AtomicInteger();
    private final AtomicInteger fallback = new AtomicInteger();
    private final AtomicInteger biomes = new AtomicInteger();
    private final AtomicInteger noise = new AtomicInteger();
    private final AtomicInteger surface = new AtomicInteger();

    WorldgenDispatcher(ChunkWorkers workers) {
        this.workers = workers;
    }

    static void start() {
        if (Boolean.getBoolean("forgescale.worldgenDispatcher"))
            current = new WorldgenDispatcher(new ChunkWorkers(2, 64, "worldgen"));
        LogUtils.getLogger().info("ForgeScale worldgen dispatcher workers={}", current == null ? 0 : 2);
    }

    static void stop() {
        var active = current;
        current = null;
        if (active != null) active.workers.close();
    }

    static void report() {
        var active = current;
        if (active != null) LogUtils.getLogger().info(
            "ForgeScale worldgen dispatched: biomes={} noise={} surface={} serial={} fallback={}",
            active.biomes.getAndSet(0), active.noise.getAndSet(0), active.surface.getAndSet(0),
            active.serial.getAndSet(0), active.fallback.getAndSet(0));
    }

    public static Executor select(Executor mailbox, CompletableFuture<Either<List<ChunkAccess>,
            ChunkHolder.ChunkLoadingFailure>> dependencies, ChunkHolder holder, ChunkStatus status,
            ChunkGenerator generator) {
        var active = current;
        if (active == null) return mailbox;
        AtomicInteger counter = status == ChunkStatus.f_62317_ ? active.biomes
            : status == ChunkStatus.f_62318_ ? active.noise
            : status == ChunkStatus.f_62319_ ? active.surface : null;
        if (counter == null || !(generator instanceof NoiseBasedChunkGenerator)) {
            active.serial.incrementAndGet();
            return mailbox;
        }
        boolean urgent = holder.m_140093_() <= ChunkLevel.m_287141_(ChunkStatus.f_62326_);
        return active.ready(mailbox, dependencies, status.m_62482_(), urgent, counter);
    }

    Executor ready(Executor mailbox, CompletableFuture<Either<List<ChunkAccess>,
            ChunkHolder.ChunkLoadingFailure>> dependencies, ChunkStatus parent, boolean urgent, AtomicInteger counter) {
        // thenComposeAsync only submits after normal dependency completion. Never wait on a pool thread.
        return task -> {
            var result = dependencies.getNow(null);
            var chunks = result == null ? null : result.left().orElse(null);
            if (chunks == null || chunks.isEmpty() || !eligible(chunks, parent)) {
                serial.incrementAndGet();
            } else if (workers.submit(task, bonus(mailbox, urgent))) {
                counter.incrementAndGet();
                return;
            } else {
                fallback.incrementAndGet();
            }

            mailbox.execute(task);
        };
    }

    private static int bonus(Executor mailbox, boolean urgent) {
        int normal = urgent ? 8 : 0;
        return mailbox instanceof ChunkWorkers.Source source && source.priority() != null
            ? source.priority().bonus(normal) : normal;
    }

    private static boolean eligible(List<ChunkAccess> chunks, ChunkStatus parent) {
        var center = chunks.get(chunks.size() / 2);
        if (center.getClass() != ProtoChunk.class || center.m_6415_() != parent) return false;
        for (var chunk : chunks) {
            if (chunk.m_187675_() || chunk.m_183376_() != null) return false;
        }
        return true;
    }
}
