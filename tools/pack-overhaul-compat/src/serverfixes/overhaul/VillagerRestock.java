package serverfixes.overhaul;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.village.VillagerTradesEvent;

public final class VillagerRestock {
    private static final String STOCK_BOOSTED = "pack_overhaul_compat.villager_stock_boosted";
    private static final Set<MerchantOffer> SCALED_OFFERS =
        Collections.newSetFromMap(new WeakHashMap<>());

    private VillagerRestock() { }

    public static void onVillagerTrades(VillagerTradesEvent event) {
        for (List<VillagerTrades.ItemListing> offers : event.getTrades().values()) {
            for (int i = 0; i < offers.size(); i++) {
                VillagerTrades.ItemListing original = offers.get(i);
                offers.set(i, (trader, random) -> {
                    MerchantOffer offer = original.m_213663_(trader, random);
                    if (offer == null) return null;
                    MerchantOffer boosted = doubleStock(offer);
                    if (trader instanceof Villager villager)
                        villager.getPersistentData().m_128379_(STOCK_BOOSTED, true);
                    return boosted;
                });
            }
        }
    }

    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().m_5776_() || !(event.getEntity() instanceof Villager villager)) return;
        CompoundTag data = villager.getPersistentData();
        if (data.m_128471_(STOCK_BOOSTED)) return;
        MerchantOffers offers = villager.m_6616_();
        if (offers.isEmpty()) return;

        for (int i = 0; i < offers.size(); i++) {
            MerchantOffer offer = offers.get(i);
            if (SCALED_OFFERS.contains(offer)) continue;
            offers.set(i, doubleStock(offer));
        }
        data.m_128379_(STOCK_BOOSTED, true);
    }

    private static MerchantOffer doubleStock(MerchantOffer offer) {
        CompoundTag data = offer.m_45384_();
        data.m_128405_("maxUses", offer.m_45373_() * 2);
        MerchantOffer boosted = new MerchantOffer(data);
        SCALED_OFFERS.add(boosted);
        return boosted;
    }
}
