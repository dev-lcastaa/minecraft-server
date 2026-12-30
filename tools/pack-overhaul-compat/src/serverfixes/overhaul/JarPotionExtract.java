package serverfixes.overhaul;

import net.mehvahdjukaar.moonlight.api.fluids.SoftFluidTank;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraftforge.event.ItemStackedOnOtherEvent;
import net.minecraftforge.registries.ForgeRegistries;

/** Right-click a Supplementaries jar with an empty bottle (or the reverse) to bottle one potion. */
public final class JarPotionExtract {
    // Only bounds the loaded amount; the jar's own contents are never larger than this.
    private static final int MAX_BOTTLES = 1024;

    public static void onStackedOn(ItemStackedOnOtherEvent event) {
        if (event.getClickAction() != ClickAction.SECONDARY) return;
        Slot slot = event.getSlot();
        SlotAccess cursor = event.getCarriedSlotAccess();
        Player player = event.getPlayer();
        // Read both stacks from their holders: Forge's two stack getters are easy to confuse.
        ItemStack held = cursor.m_142196_();
        ItemStack clicked = slot.m_7993_();
        boolean jarInSlot = isJar(clicked) && held.m_150930_(Items.f_42590_);
        if (!jarInSlot && !(isJar(held) && clicked.m_150930_(Items.f_42590_))) return;
        ItemStack jar = jarInSlot ? clicked : held;
        ItemStack bottles = jarInSlot ? held : clicked;
        CompoundTag data = jar.m_41737_("BlockEntityTag");
        if (jar.m_41613_() != 1 || data == null || !slot.m_150651_(player)) return;

        SoftFluidTank tank = SoftFluidTank.create(MAX_BOTTLES);
        tank.load(data.m_6426_());
        if (tank.isEmpty()) return;
        ItemStack potion = tank.fillBottle(player.m_9236_(), player.m_20183_()).m_19095_();
        if (!(potion.m_41720_() instanceof PotionItem)) return;

        if (tank.isEmpty()) {
            // Leave an emptied jar identical to a new one so the two stack.
            data.m_128473_("FluidHolder");
            if (data.m_128456_()) jar.m_41749_("BlockEntityTag");
        } else {
            tank.save(data);
        }
        bottles.m_41774_(1);
        if (bottles.m_41619_()) {
            if (jarInSlot) cursor.m_142104_(potion);
            else slot.m_5852_(potion);
        } else if (!player.m_150109_().m_36054_(potion)) {
            player.m_36176_(potion, false);
        }
        slot.m_6654_();
        event.setCanceled(true);
    }

    private static boolean isJar(ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.m_41720_());
        return id != null && id.m_135827_().equals("supplementaries")
            && (id.m_135815_().equals("jar") || id.m_135815_().equals("jar_tinted"));
    }
}
