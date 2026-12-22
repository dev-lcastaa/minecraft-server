package serverfixes.forgescale;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.RandomSupport;

// Keep the legacy sequence, including the Gaussian spare, under one per-level lock.
public final class LevelRandom extends LegacyRandomSource {
    public static final boolean ENABLED = Boolean.getBoolean("forgescale.levelRandom");

    LevelRandom(long seed) {
        super(seed);
    }

    public static RandomSource create(boolean client) {
        return ENABLED && !client ? new LevelRandom(RandomSupport.m_224599_()) : RandomSource.m_216327_();
    }

    @Override public synchronized void m_188584_(long seed) { super.m_188584_(seed); }
    @Override public synchronized int m_64707_(int bits) { return super.m_64707_(bits); }
    @Override public synchronized long m_188505_() { return super.m_188505_(); }
    @Override public synchronized double m_188500_() { return super.m_188500_(); }
    @Override public synchronized double m_188583_() { return super.m_188583_(); }
    @Override public synchronized int m_188503_(int bound) { return super.m_188503_(bound); }
}
