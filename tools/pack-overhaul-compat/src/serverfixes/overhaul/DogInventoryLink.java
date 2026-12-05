package serverfixes.overhaul;

import java.lang.reflect.Constructor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraftforge.client.event.ScreenEvent;

/** Adds Doggy Talents' dog inventory button to Better Inventory, which DTN only adds to the vanilla inventory. */
public final class DogInventoryLink {
    static final String BETTER_INVENTORY_SCREEN = "dev.fallingcloud.betterinventory.client.screen.BetterInventoryScreen";
    static final String DOG_INVENTORY_BUTTON = "doggytalents.client.screen.widget.DogInventoryButton";
    // Empty top-right corner of the 306-wide screen: right of the settings button, above the side tabs.
    static final int X = 287;
    static final int Y = 5;
    private static Constructor<?> button;
    private static boolean missing;

    private DogInventoryLink() {
    }

    public static void onScreenInit(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        if (!(screen instanceof AbstractContainerScreen<?> container)
                || !screen.getClass().getName().equals(BETTER_INVENTORY_SCREEN)) return;
        AbstractWidget widget = create(container.getGuiLeft() + X, container.getGuiTop() + Y, screen);
        if (widget != null) event.addListener(widget);
    }

    static AbstractWidget create(int x, int y, Screen parent) {
        if (missing) return null;
        try {
            if (button == null) button = Class.forName(DOG_INVENTORY_BUTTON).getConstructor(int.class, int.class, Screen.class);
            return (AbstractWidget) button.newInstance(x, y, parent);
        } catch (ReflectiveOperationException | LinkageError error) {
            missing = true;
            return null;
        }
    }
}
