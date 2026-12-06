package serverfixes.lunar;

import net.minecraft.world.level.Level;

/** Replaces Level.getDayTime() inside Enhanced Celestials' LunarForecast (coremods/moon_night_clock.js). */
public final class LunarClock {
    private LunarClock() { }

    public static long dayTime(Level level) {
        return Rules.moonClock(level.m_46468_());
    }
}
