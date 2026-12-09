package serverfixes.hydration;

import dev.ghen.thirst.content.purity.WaterPurity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/**
 * Thirst only reads purity from registered water containers. On other drinks a Purity tag, or the empty tag
 * Thirst leaves behind when removing a default purity, just stops them stacking with bought or crafted copies.
 */
public final class DrinkTags {
    public static final int PURIFIED = 3;

    private DrinkTags() { }

    /** Cooked or processed drinks: purified only where Thirst tracks purity. */
    public static void purify(ItemStack stack) {
        if (WaterPurity.isWaterFilledContainer(stack)) stack.m_41784_().m_128405_("Purity", PURIFIED);
    }

    /** Appended to WaterPurity.addPurity(ItemStack, int), which Thirst's kettle, keg and spout mixins use. */
    public static ItemStack clean(ItemStack stack) {
        CompoundTag tag = stack.m_41783_();
        if (tag != null && cleanTag(tag, WaterPurity.isWaterFilledContainer(stack)) == null) stack.m_41751_(null);
        return stack;
    }

    /** Returns the tag to keep, or null when nothing but a meaningless Purity was left. */
    public static CompoundTag cleanTag(CompoundTag tag, boolean waterContainer) {
        if (!waterContainer) tag.m_128473_("Purity");
        return tag.m_128456_() ? null : tag;
    }
}
