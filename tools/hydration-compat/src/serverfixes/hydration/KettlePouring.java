package serverfixes.hydration;

import java.util.Comparator;
import java.util.stream.Stream;
import umpaz.farmersrespite.common.crafting.KettlePouringRecipe;

public final class KettlePouring {
    private KettlePouring() { }

    public static Stream<KettlePouringRecipe> preferBottleServing(
            Stream<KettlePouringRecipe> recipes, boolean emptyTank) {
        // Alternate brewing chains can pour the same item from different volumes of private fluid.
        // Reverse pouring into an empty kettle should use its smallest serving, not recipe iteration order.
        return emptyTank ? recipes.sorted(Comparator.comparingInt(KettlePouringRecipe::getAmount)
                .thenComparing(recipe -> recipe.m_6423_().toString())) : recipes;
    }
}
