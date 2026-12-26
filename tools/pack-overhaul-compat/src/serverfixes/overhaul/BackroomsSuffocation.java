package serverfixes.overhaul;

import fr.meulti.mbackrooms.config.BackroomsConfig;
import fr.meulti.mbackrooms.event.LevelTeleportingEvents.DimensionTeleporter;
import fr.meulti.mbackrooms.utils.ModLevelGetter;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraftforge.event.entity.living.LivingDeathEvent;

/** Suffocating to death in a wall sends the player to Level 0 instead of killing them. */
public final class BackroomsSuffocation {
    private BackroomsSuffocation() { }

    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !event.getSource().m_276093_(DamageTypes.f_268612_)
                || !BackroomsConfig.ALLOW_ENTERING_BACKROOMS_BY_SUFFOCATION.get()
                || ModLevelGetter.isClientInBackrooms(player)) return;
        event.setCanceled(true);
        player.m_21153_(player.m_21233_() / 2.0F);
        player.f_19789_ = 0.0F;
        DimensionTeleporter.teleportPlayer(player, ModLevelGetter.getLevelZero(), 4.0D, 1.0D, 4.0D);
    }
}
