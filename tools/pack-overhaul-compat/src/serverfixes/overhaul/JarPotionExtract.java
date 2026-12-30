package serverfixes.overhaul;

import net.mehvahdjukaar.moonlight.api.fluids.SoftFluidTank;
import net.mehvahdjukaar.supplementaries.configs.CommonConfigs;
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

/**
 * Inventory potion handling for Supplementaries jars: right-click a jar with an empty bottle (or the
 * reverse) to bottle one potion, or left-click a jar with a potion to pour it in.
 */
public final class JarPotionExtract {
    // Only bounds the loaded amount; the jar's own contents are never larger than this.
    private static final int MAX_BOTTLES = 1024;

    public static void onStackedOn(ItemStackedOnOtherEvent event) {
        if (event.getClickAction() == ClickAction.PRIMARY) {
            pour(event);
            return;
        }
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
        } else {
            give(player, potion);
        }
        slot.m_6654_();
        event.setCanceled(true);
    }

    private static void pour(ItemStackedOnOtherEvent event) {
        Slot slot = event.getSlot();
        SlotAccess cursor = event.getCarriedSlotAccess();
        Player player = event.getPlayer();
        ItemStack potion = cursor.m_142196_();
        ItemStack jar = slot.m_7993_();
        if (!isJar(jar) || !(potion.m_41720_() instanceof PotionItem) || !slot.m_150651_(player)
                || !CommonConfigs.Functional.JAR_LIQUIDS.get()) return;
        CompoundTag existing = jar.m_41737_("BlockEntityTag");
        // A jar holding a mob, fish or cookies takes no liquid.
        if (existing != null && (existing.m_128441_("MobHolder") || existing.m_128441_("BucketHolder")
                || !existing.m_128437_("Items", 10).isEmpty())) return;

        SoftFluidTank tank = SoftFluidTank.create(CommonConfigs.Functional.JAR_CAPACITY.get());
        if (existing != null) tank.load(existing.m_6426_());
        // The tank only accepts into an empty jar or onto the same fluid and potion tags, while there is room.
        ItemStack bottle = tank.drainItem(potion.m_255036_(1), player.m_9236_(), player.m_20183_(), false)
            .m_19095_();
        if (bottle.m_41619_()) return;

        // Empty jars stack, so fill only one of them.
        ItemStack filled = jar.m_41613_() == 1 ? jar : jar.m_255036_(1);
        tank.save(filled.m_41698_("BlockEntityTag"));
        if (filled != jar) {
            jar.m_41774_(1);
            give(player, filled);
        }
        potion.m_41774_(1);
        if (potion.m_41619_()) cursor.m_142104_(bottle);
        else give(player, bottle);
        slot.m_6654_();
        event.setCanceled(true);
    }

    private static void give(Player player, ItemStack stack) {
        if (!player.m_150109_().m_36054_(stack)) player.m_36176_(stack, false);
    }

    private static boolean isJar(ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.m_41720_());
        return id != null && id.m_135827_().equals("supplementaries")
            && (id.m_135815_().equals("jar") || id.m_135815_().equals("jar_tinted"));
    }
}
