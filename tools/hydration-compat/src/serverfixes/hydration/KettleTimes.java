package serverfixes.hydration;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

/** Shorter kettle brews, graded by how far along the drink is. */
public final class KettleTimes {
    private KettleTimes() { }

    public static int brewTime(FluidStack result, int original) {
        ResourceLocation id = ForgeRegistries.FLUIDS.getKey(result.getFluid());
        // Plain water boiling keeps its time; KettleBoil runs on the same value.
        if (id == null || id.m_135827_().equals("minecraft")) return original;
        return Math.min(original, ticks(id.m_135815_()));
    }

    /** 2 s for an intermediate stage, 4 s for a base drink, 5 s for long or spiced, 6 s for strong. */
    static int ticks(String path) {
        if (path.contains("_stage_")) return 40;
        if (path.contains("strong_")) return 120;
        if (path.startsWith("long_") || path.startsWith("thirst_nourished_")) return 100;
        return 80;
    }
}
