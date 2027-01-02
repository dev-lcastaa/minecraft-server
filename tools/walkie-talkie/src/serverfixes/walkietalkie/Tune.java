package serverfixes.walkietalkie;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/** The menu's choice for the radio in one hand. */
record Tune(boolean offHand, String channel, boolean on) {
    static void write(Tune tune, FriendlyByteBuf buffer) {
        buffer.writeBoolean(tune.offHand);
        buffer.m_130070_(tune.channel);
        buffer.writeBoolean(tune.on);
    }

    static Tune read(FriendlyByteBuf buffer) {
        return new Tune(buffer.readBoolean(), buffer.m_130136_(128), buffer.readBoolean());
    }

    void apply(ServerPlayer player) {
        ItemStack stack = player.m_21120_(offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (!stack.m_150930_(WalkieTalkie.WALKIE.get())) return;
        boolean known = player.f_8924_.m_129784_().stream()
            .anyMatch(level -> level.m_135782_().toString().equals(channel));
        if (known) WalkieItem.set(stack, channel, on);
    }
}
