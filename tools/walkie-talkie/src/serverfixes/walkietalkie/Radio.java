package serverfixes.walkietalkie;

/** Who hears whom over the air. Plain values, so the voice thread never touches the world. */
public final class Radio {
    public static final int CHANNELS = 12;
    /** Closer than this, ordinary voice chat (48 blocks) carries well enough on its own. */
    public static final double NEARBY = 32.0;

    /** held is the channel of the radio in a hand, or 0; carried has bit n set for each channel on the player. */
    public record State(int held, int carried, String dimension, double x, double y, double z) { }

    private Radio() { }

    public static int next(int channel, boolean back) {
        return Math.floorMod(channel - 1 + (back ? -1 : 1), CHANNELS) + 1;
    }

    public static boolean overTheAir(State speaker, State listener) {
        if (speaker.held() == 0 || (listener.carried() & 1 << speaker.held()) == 0) return false;
        if (!speaker.dimension().equals(listener.dimension())) return true;
        double dx = speaker.x() - listener.x(), dy = speaker.y() - listener.y(), dz = speaker.z() - listener.z();
        return dx * dx + dy * dy + dz * dz > NEARBY * NEARBY;
    }
}
