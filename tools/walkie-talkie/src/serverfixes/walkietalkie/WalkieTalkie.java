package serverfixes.walkietalkie;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod("walkie_talkie")
public final class WalkieTalkie {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "walkie_talkie");
    static final RegistryObject<Item> WALKIE = ITEMS.register("walkie_talkie", WalkieItem::new);

    /** Replaced whole on the server thread and read by the voice chat thread. */
    static volatile Map<UUID, Radio.State> radios = Map.of();

    public WalkieTalkie() {
        var bus = FMLJavaModLoadingContext.get().getModEventBus();
        ITEMS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.f_256869_) event.accept(WALKIE);
        });
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END && event.getServer().m_129921_() % 4 == 0) {
                Map<UUID, Radio.State> next = new HashMap<>();
                for (ServerPlayer player : event.getServer().m_6846_().m_11314_()) next.put(player.m_20148_(), state(player));
                radios = Map.copyOf(next);
            }
        });
    }

    private static int channelOf(ItemStack stack) {
        return stack.m_150930_(WALKIE.get()) ? WalkieItem.channel(stack) : 0;
    }

    private static Radio.State state(ServerPlayer player) {
        int held = channelOf(player.m_21205_());
        if (held == 0) held = channelOf(player.m_21206_());
        int carried = 0;
        var inventory = player.m_150109_();
        for (int slot = 0; slot < inventory.m_6643_(); slot++) {
            int channel = channelOf(inventory.m_8020_(slot));
            if (channel != 0) carried |= 1 << channel;
        }
        return new Radio.State(held, carried, player.m_9236_().m_46472_().m_135782_().toString(),
            player.m_20185_(), player.m_20186_(), player.m_20189_());
    }
}
