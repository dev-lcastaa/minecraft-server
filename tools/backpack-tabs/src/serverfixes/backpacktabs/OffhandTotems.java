package serverfixes.backpacktabs;

import com.faboslav.friendsandfoes.common.modcompat.ModChecker;
import com.faboslav.friendsandfoes.common.modcompat.ModCompat;
import dev.fallingcloud.betterinventory.inv.PlayerLoadout;
import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Shows Friends and Foes the totems in Better Inventory's stored off-hand slots. Its freezing and
 * illusion totems look before any damage event fires, too early for offhand_totems.js to swap one in.
 */
final class OffhandTotems implements ModCompat {
    static void register() {
        ModChecker.CUSTOM_EQUIPMENT_SLOTS_COMPATS.add(new OffhandTotems());
    }

    @Override
    public ItemStack getEquippedItemFromCustomSlots(Entity entity, Predicate<ItemStack> wanted) {
        if (!(entity instanceof Player player)) return null;
        PlayerLoadout loadout = PlayerLoadout.of(player);
        for (int slot = 0; slot < 4; slot++) {
            // The selected slot is the real off hand, which is searched already.
            if (slot == loadout.activeOffhand) continue;
            ItemStack stack = loadout.offhandStore.getStackInSlot(slot);
            if (!stack.m_41619_() && wanted.test(stack)) {
                // The caller uses up the stack it is given.
                loadout.dirty = true;
                return stack;
            }
        }
        return null;
    }
}
