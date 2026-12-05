package serverfixes.overhaul;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;

/**
 * VanillaBackport 1.2.2 checks for movement at the tail of Entity.setPosRaw, after the new position is stored, so
 * a moving player never pushes Locator Bar updates. Push them here once per tick whenever a player has moved.
 */
public final class LocatorBarSync {
    static final String MANAGER = "com.blackgear.vanillabackport.common.api.modules.waypoints.ServerWaypointManager";
    static final String TRANSMITTER = "com.blackgear.vanillabackport.common.api.modules.waypoints.WaypointTransmitter";
    private static final Map<ServerPlayer, Vec3> LAST = new WeakHashMap<>();
    private static MethodHandle get;
    private static MethodHandle update;
    private static boolean missing;

    private LocatorBarSync() {
    }

    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer player
                && player.m_9236_() instanceof ServerLevel level) {
            sync(player, level);
        }
    }

    static void sync(ServerPlayer player, ServerLevel level) {
        Vec3 position = player.m_20182_();
        if (position.equals(LAST.put(player, position)) || !bind()) return;
        try {
            update.invoke(get.invoke(level), player);
        } catch (Throwable ignored) {
            // Never let a Locator Bar refresh break the player tick.
        }
    }

    private static boolean bind() {
        if (missing) return false;
        if (update != null) return true;
        try {
            Class<?> manager = Class.forName(MANAGER);
            Class<?> transmitter = Class.forName(TRANSMITTER);
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            get = lookup.findStatic(manager, "get", MethodType.methodType(manager, ServerLevel.class))
                .asType(MethodType.methodType(Object.class, ServerLevel.class));
            update = lookup.findVirtual(manager, "updateWaypoint", MethodType.methodType(void.class, transmitter))
                .asType(MethodType.methodType(void.class, Object.class, ServerPlayer.class));
            return true;
        } catch (ReflectiveOperationException | LinkageError error) {
            missing = true;
            return false;
        }
    }
}
