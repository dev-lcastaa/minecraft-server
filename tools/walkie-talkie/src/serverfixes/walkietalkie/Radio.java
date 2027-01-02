package serverfixes.walkietalkie;

import java.util.Set;

/** Who hears whom over the air. Plain values, so the voice thread never touches the world. */
public final class Radio {
    /** Channels are named after dimensions; a new radio starts on this one. */
    public static final String DEFAULT_CHANNEL = "minecraft:overworld";

    /** held is the channel of a switched-on radio in a hand or off-hand slot, or null; carried lists every one on. */
    public record State(String held, Set<String> carried) { }

    private Radio() { }

    /** The radio replaces ordinary voice chat for these two, however close they are. */
    public static boolean overTheAir(State speaker, State listener) {
        return speaker.held() != null && listener.carried().contains(speaker.held());
    }

    /** "minecraft:the_nether" as "The Nether"; used when no mod names the dimension. */
    public static String title(String dimension) {
        StringBuilder title = new StringBuilder();
        for (String word : dimension.substring(dimension.indexOf(':') + 1).split("[_/]")) {
            if (word.isEmpty()) continue;
            if (title.length() > 0) title.append(' ');
            title.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return title.toString();
    }
}
