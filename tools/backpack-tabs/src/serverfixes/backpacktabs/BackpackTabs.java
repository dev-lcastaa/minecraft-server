package serverfixes.backpacktabs;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** Backpack page buttons on container screens. Server and clients both need it. */
@Mod("backpack_tabs")
public final class BackpackTabs {
    private static final String PROTOCOL = "1";
    static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
        new ResourceLocation("backpack_tabs", "view"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    /** Tab 0 shows the player's own inventory; 1-5 show that backpack page from the given row. */
    record Show(int containerId, int tab, int row) {
        static void write(Show show, FriendlyByteBuf buffer) {
            buffer.writeInt(show.containerId);
            buffer.writeByte(show.tab);
            buffer.writeByte(show.row);
        }

        static Show read(FriendlyByteBuf buffer) {
            return new Show(buffer.readInt(), buffer.readByte(), buffer.readByte());
        }
    }

    public BackpackTabs() {
        FMLJavaModLoadingContext.get().getModEventBus().addListener((FMLLoadCompleteEvent event) -> {
            if (ModList.get().isLoaded("friendsandfoes")) event.enqueueWork(OffhandTotems::register);
        });
        CHANNEL.registerMessage(0, Show.class, Show::write, Show::read, (show, context) -> {
            context.get().enqueueWork(() -> {
                ServerPlayer player = context.get().getSender();
                if (player != null) Views.showOnServer(player, show.containerId, show.tab, show.row);
            });
            context.get().setPacketHandled(true);
        });
    }
}
