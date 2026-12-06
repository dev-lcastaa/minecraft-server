package serverfixes.overhaul;

import net.minecraft.world.entity.LivingEntity;

/** Makes End of Herobrine's glowing-obsidian letter structures rare; skipped Builders leave a sign instead. */
public final class HerobrineLetters {
    public static final int LETTER_ODDS = 10;

    private HerobrineLetters() {
    }

    public static boolean skipLetter(LivingEntity builder) {
        return builder.m_217043_().m_188503_(LETTER_ODDS) != 0;
    }
}
