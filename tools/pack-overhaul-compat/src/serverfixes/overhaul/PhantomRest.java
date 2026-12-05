package serverfixes.overhaul;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.player.Player;

public final class PhantomRest {
    private static final Map<ServerPlayer, Long> LAST_DAY_TIME = new WeakHashMap<>();

    private PhantomRest() {}

    // Better Days slows day time, so count rest in day-time ticks to keep vanilla's three-night phantom threshold.
    public static void tickAwake(Player player, ResourceLocation stat) {
        if (!(player instanceof ServerPlayer server)) {
            player.m_36220_(stat);
            return;
        }
        long now = server.m_9236_().m_46468_();
        Long last = LAST_DAY_TIME.put(server, now);
        // Clamp to one tick so sleep fast-forwards or /time jumps never add a burst of insomnia.
        if (last != null && now > last) server.m_36222_(stat, 1);
    }

    // One sleeper skips the night for the whole dimension, so everyone there counts as rested.
    public static void sleepFinished(ServerLevel level) {
        for (ServerPlayer player : level.m_6907_()) {
            player.m_7166_(Stats.f_12988_.m_12902_(Stats.f_12992_));
        }
    }
}
