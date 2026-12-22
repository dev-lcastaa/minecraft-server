package serverfixes.forgescale;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.ResourceLocation;

public final class LoadedPredicates {
    static final boolean ENABLED = Boolean.getBoolean("forgescale.loadedPredicates");
    static final ResourceLocation LIGHT_PLACEMENT =
        ResourceLocation.parse("dynamiclights:world/place_light/valid_pos");
    private static int checked, deferred;

    public static boolean allow(CommandContext<CommandSourceStack> context) {
        if (!ENABLED || !LIGHT_PLACEMENT.equals(context.getArgument("predicate", ResourceLocation.class)))
            return true;
        var source = context.getSource();
        var origin = source.m_81371_();
        var chunks = source.m_81372_().m_7726_();
        checked++;
        if (ready(origin.f_82479_, origin.f_82481_, (x, z) -> chunks.m_7131_(x, z) != null)) return true;
        deferred++;
        return false;
    }

    interface ChunkReady {
        boolean test(int x, int z);
    }

    // The installed placement graph reads three blocks along each axis, but only one diagonally.
    static boolean ready(double x, double z, ChunkReady chunks) {
        int blockX = (int) Math.floor(x), blockZ = (int) Math.floor(z);
        int cx = blockX >> 4, cz = blockZ >> 4;
        if (!chunks.test(cx, cz)) return false;
        int localX = blockX & 15, localZ = blockZ & 15;
        int dx = localX < 3 ? -1 : localX >= 13 ? 1 : 0;
        int dz = localZ < 3 ? -1 : localZ >= 13 ? 1 : 0;
        if (dx != 0 && !chunks.test(cx + dx, cz)) return false;
        if (dz != 0 && !chunks.test(cx, cz + dz)) return false;
        boolean corner = (localX == 0 || localX == 15) && (localZ == 0 || localZ == 15);
        return !corner || chunks.test(cx + dx, cz + dz);
    }

    static void report() {
        if (ENABLED) LogUtils.getLogger().info("ForgeScale light placement: checked={} deferred={}", checked, deferred);
        checked = deferred = 0;
    }
}
