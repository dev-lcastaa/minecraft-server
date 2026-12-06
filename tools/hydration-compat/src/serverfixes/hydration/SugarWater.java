package serverfixes.hydration;

import dev.ghen.thirst.content.purity.ContainerWithPurity;
import dev.ghen.thirst.content.purity.WaterPurity;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Bumblezone sugar water joins Thirst's purity system: it shows and applies purity like water,
 * comes out of the world no cleaner than Acceptable, and is purified by cooking (data/thirst recipes).
 */
public final class SugarWater {
    public static final ResourceLocation BOTTLE = new ResourceLocation("the_bumblezone", "sugar_water_bottle");
    public static final int MAX_WORLD_PURITY = 2;
    /** Bumblezone gives Haste I for 600 ticks; the pack shortens it to 15 seconds. */
    public static final int HASTE_TICKS = 300;

    private SugarWater() { }

    /** Appended to WaterPurity.registerContainers, after Thirst's own water bottle so glass bottles still fill with water. */
    public static void register() {
        Item bottle = ForgeRegistries.ITEMS.getValue(BOTTLE);
        if (bottle == null || bottle == Items.f_41852_) return;
        WaterPurity.addContainer(new ContainerWithPurity(new ItemStack(Items.f_42590_), new ItemStack(bottle))
            .canHarvestRunningWater(false));
    }

    public static int worldPurity(int purity) {
        return Math.max(0, Math.min(purity, MAX_WORLD_PURITY));
    }

    /** Bottles filled from sugar water use Thirst's world purity for that spot, capped at Acceptable. */
    public static ItemStack filled(ItemStack stack, Level level, BlockPos pos) {
        if (!stack.m_41619_()) stack.m_41784_().m_128405_("Purity", worldPurity(WaterPurity.getBlockPurity(level, pos)));
        return stack;
    }
}
