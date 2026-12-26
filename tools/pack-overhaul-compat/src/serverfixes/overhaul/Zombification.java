package serverfixes.overhaul;

import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.brewing.BrewingRecipeRegistry;
import net.minecraftforge.common.brewing.IBrewingRecipe;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class Zombification extends MobEffect {
    private static final int POTION_TICKS = 1200;
    private static final String TIMER = "pack_overhaul_compat.zombification_ticks";
    private static final DeferredRegister<MobEffect> EFFECTS =
        DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, "pack_overhaul_compat");
    private static final DeferredRegister<Potion> POTIONS =
        DeferredRegister.create(ForgeRegistries.POTIONS, "pack_overhaul_compat");
    public static final RegistryObject<MobEffect> EFFECT = EFFECTS.register("zombification", Zombification::new);
    public static final RegistryObject<Potion> POTION = POTIONS.register("zombification",
        () -> new Potion(new MobEffectInstance(EFFECT.get(), POTION_TICKS)));

    public Zombification() {
        super(MobEffectCategory.HARMFUL, 0x567D38);
        m_19472_(Attributes.f_22279_, "b7fd0c45-70cb-4472-87ab-5b8a37e3d5c6",
            -0.15D, AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    public static void register(IEventBus bus) {
        EFFECTS.register(bus);
        POTIONS.register(bus);
        bus.addListener(Zombification::setup);
        MinecraftForge.EVENT_BUS.addListener(Zombification::onArrowHit);
    }

    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> BrewingRecipeRegistry.addRecipe(new Recipe()));
    }

    public static boolean hasGlint(ItemStack stack) {
        return stack.m_41720_() instanceof PotionItem && PotionUtils.m_43579_(stack) == POTION.get();
    }

    /** Tipped arrows normally give an eighth of the potion's time (7 seconds); these give 3 minutes. */
    private static final int ARROW_TICKS = 3600;

    public static float arrowTooltipScale(ItemStack stack) {
        return PotionUtils.m_43579_(stack) == POTION.get() ? (float) ARROW_TICKS / POTION_TICKS : 0.125F;
    }

    private static void onArrowHit(LivingHurtEvent event) {
        if (!(event.getSource().m_7640_() instanceof Arrow arrow)) return;
        String potion = arrow.m_20240_(new CompoundTag()).m_128461_("Potion");
        if (!potion.equals(POTION.getId().toString())) return;
        // The arrow adds its own shorter instance afterwards, which never shortens this one.
        event.getEntity().m_147207_(new MobEffectInstance(EFFECT.get(), ARROW_TICKS), event.getSource().m_7639_());
    }

    @Override
    public boolean m_6584_(int duration, int amplifier) {
        return true;
    }

    @Override
    public void m_6742_(LivingEntity entity, int amplifier) {
        if (!(entity.m_9236_() instanceof ServerLevel level) || !entity.m_6084_()) return;
        // Delegate Hunger V's exhaustion without adding a second status effect.
        MobEffects.f_19612_.m_6742_(entity, 4);
        if (!(entity instanceof Mob source)) return;
        EntityType<? extends Mob> target = target(entity);
        if (target == null) return;
        int ticks = Math.min(200, entity.getPersistentData().m_128451_(TIMER) + 1);
        entity.getPersistentData().m_128405_(TIMER, ticks);
        if (ticks < 200) return;
        if (!ForgeEventFactory.canLivingConvert(source, target,
                remaining -> source.getPersistentData().m_128405_(TIMER, 200 - Math.max(1, remaining)))) return;
        Mob converted = source.m_21406_(target, true);
        if (converted == null) {
            LogUtils.getLogger().warn("Zombification conversion failed for {}", source);
            source.getPersistentData().m_128405_(TIMER, 0);
            return;
        }
        converted.m_6863_(source.m_6162_());
        if (source instanceof Villager villager && converted instanceof ZombieVillager zombie) {
            zombie.m_6518_(level, level.m_6436_(zombie.m_20183_()), MobSpawnType.CONVERSION, null, null);
            zombie.m_6863_(villager.m_6162_());
            zombie.m_34375_(villager.m_7141_());
            zombie.m_34391_(villager.m_35517_().m_262795_(NbtOps.f_128958_));
            zombie.m_34411_(villager.m_6616_().m_45388_());
            zombie.m_34373_(villager.m_7809_());
        }
        ForgeEventFactory.onLivingConvert(source, converted);
        level.m_5898_(null, 1026, converted.m_20183_(), 0);
    }

    private static EntityType<? extends Mob> target(LivingEntity entity) {
        if (entity instanceof Villager) return EntityType.f_20530_;
        if (entity instanceof AbstractPiglin) return EntityType.f_20531_;
        if (entity instanceof Hoglin) return EntityType.f_20500_;
        return null;
    }

    @Override
    public void m_6386_(LivingEntity entity, AttributeMap attributes, int amplifier) {
        super.m_6386_(entity, attributes, amplifier);
        entity.getPersistentData().m_128473_(TIMER);
    }

    public static final class Recipe implements IBrewingRecipe {
        @Override
        public boolean isInput(ItemStack input) {
            return (input.m_150930_(Items.f_42589_) || input.m_150930_(Items.f_42736_)
                || input.m_150930_(Items.f_42739_)) && PotionUtils.m_43579_(input) == Potions.f_43602_;
        }

        @Override
        public boolean isIngredient(ItemStack ingredient) {
            return ingredient.m_150930_(Items.f_42681_);
        }

        @Override
        public ItemStack getOutput(ItemStack input, ItemStack ingredient) {
            if (!isInput(input) || !isIngredient(ingredient)) return ItemStack.f_41583_;
            return PotionUtils.m_43549_(input.m_41777_(), POTION.get());
        }
    }
}
