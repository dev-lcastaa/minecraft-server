package serverfixes.hydration;

import com.mojang.logging.LogUtils;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraftforge.fluids.FluidStack;
import org.slf4j.Logger;
import umpaz.farmersrespite.common.crafting.KettleRecipe;

/**
 * Farmer's Respite divides the tank volume by the recipe's base fluid amount. A brewing recipe whose base reads as
 * empty (0 mB) matches an empty kettle and crashes the server tick with "/ by zero"; such recipes never brew instead.
 */
public final class KettleBrewing {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<Object> REPORTED = ConcurrentHashMap.newKeySet();

    private KettleBrewing() { }

    public static boolean validBase(int baseAmount) {
        return baseAmount > 0;
    }

    public static boolean canBrew(KettleRecipe recipe) {
        FluidStack base = recipe.getFluidIn();
        if (base != null && validBase(base.getAmount())) return true;
        if (REPORTED.add(recipe.m_6423_()))
            LOGGER.warn("Skipping kettle recipe {} with an empty base fluid ({})", recipe.m_6423_(), base);
        return false;
    }
}
