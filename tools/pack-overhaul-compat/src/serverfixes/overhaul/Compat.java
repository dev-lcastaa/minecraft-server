package serverfixes.overhaul;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.ForgeRegistries;

@Mod("pack_overhaul_compat")
public final class Compat {
    public Compat() {
        Zombification.register(FMLJavaModLoadingContext.get().getModEventBus());
        PackConfig.register();
        MinecraftForge.EVENT_BUS.addListener(LocatorBarSync::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, VillagerRestock::onVillagerTrades);
        MinecraftForge.EVENT_BUS.addListener(VillagerRestock::onEntityJoin);
        if (ModList.get().isLoaded("moonlight")) {
            MinecraftForge.EVENT_BUS.addListener(JarPotionExtract::onStackedOn);
        }
        if (ModList.get().isLoaded("mbackrooms")) {
            MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, BackroomsSuffocation::onDeath);
            MinecraftForge.EVENT_BUS.addListener(BackroomsReset::onServerAboutToStart);
            MinecraftForge.EVENT_BUS.addListener(BackroomsReset::onLevelLoad);
        }
        if (ModList.get().isLoaded("doggytalents")) {
            FMLJavaModLoadingContext.get().getModEventBus().addListener(DogFood::onCommonSetup);
            MinecraftForge.EVENT_BUS.addListener(DogFood::onLivingTick);
        }
        if (FMLEnvironment.dist == Dist.CLIENT) {
            MinecraftForge.EVENT_BUS.addListener(DogInventoryLink::onScreenInit);
            MinecraftForge.EVENT_BUS.addListener(EffectGrid::onScreenInit);
            MinecraftForge.EVENT_BUS.addListener(EffectGrid::onScreenClosing);
            MinecraftForge.EVENT_BUS.addListener(EffectGrid::onRenderPre);
            MinecraftForge.EVENT_BUS.addListener(EffectGrid::onVanillaEffects);
            MinecraftForge.EVENT_BUS.addListener(EffectGrid::onRenderPost);
        }
    }

    public static List<EnchantmentInstance> select(RandomSource random, ItemStack stack, int power, boolean treasure) {
        List<EnchantmentInstance> result = new ArrayList<>();
        int enchantability = stack.m_41720_().m_6473_();
        if (enchantability <= 0) return result;
        int level = power + 1 + random.m_188503_(enchantability / 4 + 1)
            + random.m_188503_(enchantability / 4 + 1);
        float spread = (random.m_188501_() + random.m_188501_() - 1.0F) * 0.15F;
        level = Math.max(1, Math.round(level + level * spread));
        List<EnchantmentInstance> candidates = candidates(stack, level, power >= 30, treasure);
        while (!candidates.isEmpty()) {
            EnchantmentInstance chosen = candidates.remove(random.m_188503_(candidates.size()));
            result.add(chosen);
            candidates.removeIf(candidate -> !chosen.f_44947_.m_44695_(candidate.f_44947_));
            if (random.m_188503_(50) > level) break;
            level /= 2;
        }
        return result;
    }

    public static List<EnchantmentInstance> candidates(ItemStack stack, int power, boolean topTier, boolean treasure) {
        List<EnchantmentInstance> result = new ArrayList<>();
        boolean book = stack.m_150930_(Items.f_42517_);
        for (Enchantment enchantment : ForgeRegistries.ENCHANTMENTS) {
            ResourceLocation id = ForgeRegistries.ENCHANTMENTS.getKey(enchantment);
            boolean modded = !id.m_135827_().equals("minecraft");
            if (!modded && ((!treasure && enchantment.m_6591_()) || !enchantment.m_6592_())) continue;
            if (book ? !enchantment.isAllowedOnBooks()
                    : !(enchantment.canApplyAtEnchantingTable(stack) || (modded && enchantment.m_6081_(stack)))) continue;
            int selected = 0;
            for (int tier = enchantment.m_6586_(); tier >= enchantment.m_44702_(); tier--) {
                if (power >= enchantment.m_6183_(tier) && (modded || power <= enchantment.m_6175_(tier))) {
                    selected = tier;
                    break;
                }
            }
            // Some modded treasure enchants start above the table's attainable power.
            if (selected == 0 && modded && topTier) selected = enchantment.m_44702_();
            if (selected > 0) result.add(new EnchantmentInstance(enchantment, selected));
        }
        return result;
    }
}
