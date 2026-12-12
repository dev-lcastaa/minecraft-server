package serverfixes.overhaul;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

public final class CarriedEntityHealth {
    public static Entity restore(Entity entity, CompoundTag saved) {
        if (!(entity instanceof LivingEntity living) || !entity.m_9236_().f_46443_ || saved == null) {
            return entity;
        }
        // Client NBT loading skips attributes and can clamp health before tame/level bonuses load.
        if (saved.m_128425_("Attributes", 9)) {
            living.m_21204_().m_22168_(saved.m_128437_("Attributes", 10));
        }
        if (saved.m_128425_("Health", 99)) {
            living.m_21153_(saved.m_128457_("Health"));
        }
        return entity;
    }
}
