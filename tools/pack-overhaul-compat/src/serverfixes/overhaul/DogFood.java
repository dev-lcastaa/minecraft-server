package serverfixes.overhaul;

import com.mojang.datafixers.util.Pair;
import doggytalents.api.feature.FoodHandler;
import doggytalents.api.inferface.AbstractDog;
import doggytalents.api.inferface.IDogFoodHandler;
import doggytalents.common.entity.Dog;
import doggytalents.common.entity.DogHungerManager;
import doggytalents.common.network.packet.ParticlePackets;
import java.lang.reflect.Field;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.registries.ForgeRegistries;

/** Lets Doggy Talents dogs eat dog-safe Delight foods (serverfixes:dog_food) with their saturation and good effects. */
public final class DogFood implements IDogFoodHandler {
    static final TagKey<Item> DOG_FOOD = ItemTags.create(new ResourceLocation("serverfixes", "dog_food"));
    static final ResourceLocation NOURISHMENT = new ResourceLocation("farmersdelight", "nourishment");
    // Same scale DTN uses for meat: one food point is five dog hunger points.
    static final int HUNGER_PER_FOOD = 5;
    private static Field hungerManager;
    private static Field hungerTick;
    private static Field saturation;
    private static MobEffect nourishment;

    public static void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(DogFood::register);
    }

    @SuppressWarnings("unchecked")
    static void register() {
        try {
            Field field = FoodHandler.class.getDeclaredField("commonHandlers");
            field.setAccessible(true);
            // Ahead of DTN's meat handler so Delight meats also grant saturation and effects.
            ((List<IDogFoodHandler>) field.get(null)).add(0, new DogFood());
            hungerManager = Dog.class.getDeclaredField("hungerManager");
            hungerManager.setAccessible(true);
            hungerTick = DogHungerManager.class.getDeclaredField("hungerTick");
            hungerTick.setAccessible(true);
            saturation = DogHungerManager.class.getDeclaredField("saturation");
            saturation.setAccessible(true);
        } catch (ReflectiveOperationException | RuntimeException error) {
            throw new IllegalStateException("Doggy Talents food handler layout changed", error);
        }
    }

    @Override
    public boolean isFood(ItemStack stack) {
        return stack.m_204117_(DOG_FOOD) && stack.m_41720_().m_41473_() != null;
    }

    @Override
    public boolean canConsume(AbstractDog dog, ItemStack stack, Entity feeder) {
        return isFood(stack) && !dog.isDefeated();
    }

    @Override
    public InteractionResult consume(AbstractDog dog, ItemStack stack, Entity feeder) {
        if (dog.m_9236_().f_46443_) return InteractionResult.SUCCESS;
        FoodProperties food = stack.m_41720_().m_41473_();
        if (food == null || !dog.canStillEat()) return InteractionResult.FAIL;
        Item item = stack.m_41720_();
        ItemStack remainder = stack.getCraftingRemainingItem();
        dog.addHunger(food.m_38744_() * HUNGER_PER_FOOD);
        addSaturation(dog, Math.round(food.m_38744_() * food.m_38745_() * 2.0F * HUNGER_PER_FOOD));
        for (Pair<MobEffectInstance, Float> effect : food.m_38749_()) {
            if (effect.getFirst().m_19544_().m_19483_() != MobEffectCategory.HARMFUL
                    && dog.m_217043_().m_188501_() < effect.getSecond()) {
                dog.m_7292_(new MobEffectInstance(effect.getFirst()));
            }
        }
        dog.consumeItemFromStack(feeder, stack);
        if (!remainder.m_41619_() && feeder instanceof Player player && !player.m_7500_()
                && !player.m_150109_().m_36054_(remainder.m_41777_())) {
            player.m_36176_(remainder.m_41777_(), false);
        }
        if (dog.m_9236_() instanceof ServerLevel) {
            ParticlePackets.DogEatingParticlePacket.sendDogEatingParticlePacketToNearby(dog, new ItemStack(item));
        }
        dog.m_5496_(SoundEvents.f_11912_, dog.m_6121_(),
            (dog.m_217043_().m_188501_() - dog.m_217043_().m_188501_()) * 0.2F + 1.0F);
        return InteractionResult.SUCCESS;
    }

    static void addSaturation(AbstractDog dog, int amount) {
        if (amount <= 0 || !(dog instanceof Dog real) || saturation == null) return;
        try {
            Object manager = hungerManager.get(real);
            int max = Math.round(real.getMaxHunger());
            saturation.setInt(manager, Math.min(max, saturation.getInt(manager) + amount));
        } catch (IllegalAccessException ignored) {
        }
    }

    /** Nourishment stops a dog's hunger from draining, as it does for players. */
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Dog dog) || dog.m_9236_().f_46443_ || hungerTick == null) return;
        if (nourishment == null) {
            nourishment = ForgeRegistries.MOB_EFFECTS.getValue(NOURISHMENT);
            if (nourishment == null) return;
        }
        if (!dog.m_21023_(nourishment)) return;
        try {
            hungerTick.setFloat(hungerManager.get(dog), 0.0F);
        } catch (IllegalAccessException ignored) {
        }
    }
}
