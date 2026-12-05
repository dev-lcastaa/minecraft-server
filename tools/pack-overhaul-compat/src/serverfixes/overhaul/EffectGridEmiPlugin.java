package serverfixes.overhaul;

import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.widget.Bounds;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;

/** Keeps EMI's item list and favorites from drawing over the side effect column. */
@EmiEntrypoint
public final class EffectGridEmiPlugin implements EmiPlugin {
    @Override
    public void register(EmiRegistry registry) {
        registry.addExclusionArea(InventoryScreen.class, (screen, consumer) -> {
            if (!EffectGrid.applies(screen)) return;
            int[][] cells = EffectGrid.cells(screen, EffectGrid.visibleEffects().size());
            if (cells.length == 0) return;
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
            for (int[] cell : cells) {
                minX = Math.min(minX, cell[0]);
                minY = Math.min(minY, cell[1]);
                maxX = Math.max(maxX, cell[0] + EffectGrid.TILE);
                maxY = Math.max(maxY, cell[1] + EffectGrid.TILE);
            }
            consumer.accept(new Bounds(minX, minY, maxX - minX, maxY - minY));
        });
    }
}
