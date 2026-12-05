package serverfixes.skillet;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;

/** Opens the client-side cookbook screen, which the EMI add-on installs into {@link #opener}. */
public final class UltimateCookbookItem extends Item {
    public static volatile Runnable opener;

    UltimateCookbookItem() {
        super(new Item.Properties().m_41487_(1).m_41497_(Rarity.UNCOMMON));
    }

    @Override
    public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.m_21120_(hand);
        if (level.m_5776_()) {
            Runnable open = opener;
            if (open != null) open.run();
            else player.m_5661_(Component.m_237115_("item.skillet_compat.ultimate_cookbook.needs_emi"), true);
        }
        return InteractionResultHolder.m_19092_(stack, level.m_5776_());
    }
}
