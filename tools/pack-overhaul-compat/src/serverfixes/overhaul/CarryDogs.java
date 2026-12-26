package serverfixes.overhaul;

import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.registries.ForgeRegistries;

/** Lets Carry On pick up another player's Doggy Talents dog; every other tamed animal stays with its owner. */
public final class CarryDogs {
    private static final ResourceLocation DOG = new ResourceLocation("doggytalents", "dog");

    private CarryDogs() { }

    public static boolean mayCarry(UUID owner, UUID player, Entity pet) {
        return owner.equals(player)
            || PackConfig.OTHER_PLAYERS_DOGS.get() && DOG.equals(ForgeRegistries.ENTITY_TYPES.getKey(pet.m_6095_()));
    }
}
