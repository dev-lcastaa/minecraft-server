package serverfixes.overhaul;

import net.minecraftforge.client.event.ScreenEvent;

/** Carry On closes every container screen; a waystone's destination list has to stay. */
public final class CarryScreens {
    private CarryScreens() { }

    public static boolean allowed(ScreenEvent.Init.Pre event) {
        return event.getScreen() != null
            && event.getScreen().getClass().getName().startsWith("net.blay09.mods.waystones.client.");
    }
}
