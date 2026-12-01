package serverfixes.skillet;

import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import vectorwing.farmersdelight.common.registry.ModBlockEntityTypes;

final class SkilletClient {
    private SkilletClient() { }

    static void register() {
        FMLJavaModLoadingContext.get().getModEventBus().addListener(SkilletClient::setup);
    }

    private static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            MenuScreens.m_96206_(SkilletCompat.SKILLET_MENU.get(), SkilletScreen::new);
            BlockEntityRenderers.m_173590_(ModBlockEntityTypes.SKILLET.get(), SkilletRenderer::new);
        });
    }
}
