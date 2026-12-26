package serverfixes.overhaul;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import org.slf4j.Logger;

/**
 * Resets every Backrooms level when the configured generation goes up. Region files are moved aside, never
 * deleted, and the levels' seed is salted with the generation so the new layouts differ from the old ones.
 */
public final class BackroomsReset {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String MARKER = "backrooms-generation.txt";
    private static volatile int generation;

    private BackroomsReset() { }

    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        Path world = event.getServer().m_129843_(LevelResource.f_78182_).normalize();
        try {
            generation = prepare(world, PackConfig.BACKROOMS_GENERATION.get());
        } catch (IOException error) {
            // Starting anyway would mix old and new layouts.
            throw new IllegalStateException("Cannot reset the Backrooms levels in " + world, error);
        }
    }

    /** Returns the generation this world is on, moving the old levels aside first if a reset is due. */
    static int prepare(Path world, int wanted) throws IOException {
        Path marker = world.resolve(MARKER);
        int current = Files.exists(marker) ? Integer.parseInt(Files.readString(marker).trim()) : 0;
        if (wanted <= current) return current;
        Path levels = world.resolve("dimensions").resolve("mbackrooms");
        if (Files.isDirectory(levels)) {
            Path backup = world.resolve("backrooms-backups")
                .resolve("generation-" + current + "-" + System.currentTimeMillis());
            Files.createDirectories(backup.getParent());
            Files.move(levels, backup, StandardCopyOption.ATOMIC_MOVE);
            LOGGER.warn("Backrooms reset: moved the old levels to {}", backup);
        }
        Files.createDirectories(world);
        Files.writeString(marker, Integer.toString(wanted));
        return wanted;
    }

    static long salt(long seed, String namespace, int generation) {
        if (generation == 0 || !namespace.equals("mbackrooms")) return seed;
        return seed ^ generation * 0x9E3779B97F4A7C15L;
    }

    /** Called from the ChunkMap coremod as each level builds its random state. */
    public static long seed(long seed, ServerLevel level) {
        return salt(seed, level.m_46472_().m_135782_().m_135827_(), generation);
    }

    /** Some Backrooms generators also keep a seed of their own, which defaults to zero. */
    public static void onLevelLoad(LevelEvent.Load event) {
        if (generation == 0 || !(event.getLevel() instanceof ServerLevel level)
                || !level.m_46472_().m_135782_().m_135827_().equals("mbackrooms")) return;
        Object generator = level.m_7726_().m_8481_();
        try {
            Field field = generator.getClass().getDeclaredField("seed");
            field.setAccessible(true);
            field.setLong(generator, salt(0L, "mbackrooms", generation));
        } catch (NoSuchFieldException ignored) {
            // This level takes all of its randomness from the level's random state.
        } catch (ReflectiveOperationException | RuntimeException error) {
            LOGGER.warn("Backrooms reset: could not salt {}", generator.getClass().getName(), error);
        }
    }
}
