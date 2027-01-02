package serverfixes.overhaul;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

public final class BackroomsDeath {
    private static final Logger LOGGER = LogUtils.getLogger();

    private BackroomsDeath() {}

    private static boolean backrooms(ResourceKey<Level> dimension) {
        return dimension.m_135782_().m_135827_().equals("faithfulbackrooms");
    }

    public static boolean protectedPlayer(Entity entity) {
        return entity instanceof ServerPlayer && backrooms(entity.m_9236_().m_46472_());
    }

    public static boolean keepInventory(GameRules rules, GameRules.Key<GameRules.BooleanValue> key, Player player) {
        return (key == GameRules.f_46133_ && protectedPlayer(player)) || rules.m_46207_(key);
    }

    public static void prepareRespawn(ServerPlayer player, boolean alive) {
        if (!alive && protectedPlayer(player) && backrooms(player.m_8963_())) {
            // Old saves may already have had their bed spawn overwritten by a teleporter.
            LOGGER.warn("Backrooms death: saved spawn is inside the Backrooms; using Overworld spawn");
            player.m_9158_(Level.f_46428_, null, 0.0F, false, false);
        }
    }
}
