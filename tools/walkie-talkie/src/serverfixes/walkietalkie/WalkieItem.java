package serverfixes.walkietalkie;

import java.util.List;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

public final class WalkieItem extends Item {
    public WalkieItem() {
        super(new Item.Properties().m_41487_(1));
    }

    public static String channel(ItemStack stack) {
        String stored = stack.m_41783_() == null ? "" : stack.m_41783_().m_128461_("channel");
        return stored.isEmpty() ? Radio.DEFAULT_CHANNEL : stored;
    }

    public static boolean on(ItemStack stack) {
        return stack.m_41783_() == null || !stack.m_41783_().m_128471_("off");
    }

    static void set(ItemStack stack, String channel, boolean on) {
        stack.m_41784_().m_128359_("channel", channel);
        stack.m_41784_().m_128379_("off", !on);
    }

    /** A dimension's own name when some mod translates it, otherwise one made from its id. */
    static Component name(String dimension) {
        String key = "dimension." + dimension.replace(':', '.');
        return Language.m_128107_().m_6722_(key) ? Component.m_237115_(key)
            : Component.m_237113_(Radio.title(dimension));
    }

    @Override
    public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.m_21120_(hand);
        if (level.f_46443_) DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> RadioScreen.open(hand));
        return InteractionResultHolder.m_19092_(stack, level.f_46443_);
    }

    @Override
    public void m_7373_(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(name(channel(stack)));
        lines.add(Component.m_237115_(on(stack) ? "walkie_talkie.on" : "walkie_talkie.off"));
        lines.add(Component.m_237115_("walkie_talkie.hint"));
    }
}
