package serverfixes.walkietalkie;

import dev.fallingcloud.betterinventory.inv.PlayerLoadout;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod("walkie_talkie")
public final class WalkieTalkie {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "walkie_talkie");
    static final RegistryObject<Item> WALKIE = ITEMS.register("walkie_talkie", WalkieItem::new);

    /** Replaced whole on the server thread and read by the voice chat thread. */
    static volatile Map<UUID, Radio.State> radios = Map.of();

    private static final String PROTOCOL = "1";
    static final SimpleChannel NETWORK = NetworkRegistry.newSimpleChannel(
        new ResourceLocation("walkie_talkie", "tune"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    public WalkieTalkie() {
        NETWORK.registerMessage(0, Tune.class, Tune::write, Tune::read, (tune, context) -> {
            context.get().enqueueWork(() -> {
                ServerPlayer player = context.get().getSender();
                if (player != null) tune.apply(player);
            });
            context.get().setPacketHandled(true);
        });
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

    /** The channel of a switched-on radio, or null. */
    private static String channelOf(ItemStack stack) {
        return stack.m_150930_(WALKIE.get()) && WalkieItem.on(stack) ? WalkieItem.channel(stack) : null;
    }

    private static Radio.State state(ServerPlayer player) {
        String held = channelOf(player.m_21205_());
        if (held == null) held = channelOf(player.m_21206_());
        Set<String> carried = new HashSet<>();
        var inventory = player.m_150109_();
        for (int slot = 0; slot < inventory.m_6643_(); slot++) {
            String channel = channelOf(inventory.m_8020_(slot));
            if (channel != null) carried.add(channel);
        }
        // Better Inventory's stored off-hand slots count as held too; the selected one is the real off hand.
        PlayerLoadout loadout = PlayerLoadout.of(player);
        for (int slot = 0; slot < 4; slot++) {
            if (slot == loadout.activeOffhand) continue;
            String channel = channelOf(loadout.offhandStore.getStackInSlot(slot));
            if (channel == null) continue;
            carried.add(channel);
            if (held == null) held = channel;
        }
        return new Radio.State(held, Set.copyOf(carried));
    }
}
