package serverfixes.overhaul;

import net.minecraft.resources.ResourceLocation;

public final class PhotoPayload {
    public static int limit(ResourceLocation channel) {
        // 256x256 grayscale pixels, three VarInts, array length, and Forge message ID.
        return "old_glass_photograph".equals(channel.m_135827_()) && "main".equals(channel.m_135815_())
            ? 65555 : 32767;
    }
}
