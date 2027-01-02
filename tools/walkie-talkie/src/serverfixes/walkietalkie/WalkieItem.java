package serverfixes.walkietalkie;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

public final class WalkieItem extends Item {
    public WalkieItem() {
        super(new Item.Properties().m_41487_(1));
    }

    public static int channel(ItemStack stack) {
        int stored = stack.m_41783_() == null ? 0 : stack.m_41783_().m_128451_("channel");
        return stored >= 1 && stored <= Radio.CHANNELS ? stored : 1;
    }

    @Override
    public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.m_21120_(hand);
        if (!level.f_46443_) {
            int channel = Radio.next(channel(stack), player.m_6144_());
            stack.m_41784_().m_128405_("channel", channel);
            player.m_5661_(Component.m_237110_("walkie_talkie.channel", channel), true);
        }
        return InteractionResultHolder.m_19092_(stack, level.f_46443_);
    }

    @Override
    public void m_7373_(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.m_237110_("walkie_talkie.channel", channel(stack)));
        lines.add(Component.m_237115_("walkie_talkie.hint"));
    }
}
