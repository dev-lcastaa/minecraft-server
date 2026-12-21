package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.Arrays;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;

@Mod("forgescale")
public final class ForgeScale {
    private final long[] ticks = new long[1200];
    private int count;
    private long start;

    public ForgeScale() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, this::begin);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::end);
    }

    private void begin(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) start = System.nanoTime();
    }

    private void end(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ticks[count++] = System.nanoTime() - start;
        if (count != ticks.length) return;
        count = 0;
        Arrays.sort(ticks);
        LogUtils.getLogger().info("ForgeScale 1200 ticks (us): p50={} p95={} p99={} max={} over50ms={} parallelSave={}",
            ticks[599] / 1000, ticks[1139] / 1000, ticks[1187] / 1000, ticks[1199] / 1000,
            Arrays.stream(ticks).filter(t -> t > 50_000_000L).count(), Boolean.getBoolean("forgescale.parallelSave"));
    }
}
