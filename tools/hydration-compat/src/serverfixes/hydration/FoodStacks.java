package serverfixes.hydration;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

public final class FoodStacks {
    private static final Map<Item, Integer> CACHE = new ConcurrentHashMap<>();
    private static volatile Map<String, Integer> limits;

    private FoodStacks() { }

    public static int tierLimit(String tier) {
        if (tier == null) return 0;
        return switch (tier) {
            case "tier_1" -> 32;
            case "tier_2" -> 16;
            case "tier_3" -> 8;
            case "tier_4" -> 4;
            default -> 0;
        };
    }

    private static Map<String, Integer> limits() {
        Map<String, Integer> loaded = limits;
        if (loaded != null) return loaded;
        var stream = FoodStacks.class.getResourceAsStream("/food_rebalance.json");
        if (stream == null) throw new IllegalStateException("Missing food rebalance data");
        Map<String, Integer> result = new HashMap<>();
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            JsonObject foods = new Gson().fromJson(reader, JsonObject.class);
            for (Map.Entry<String, JsonElement> entry : foods.entrySet()) {
                JsonElement tier = entry.getValue().getAsJsonObject().get("tier");
                int limit = tier == null || tier.isJsonNull() ? 0 : tierLimit(tier.getAsString());
                if (limit > 0) result.put(entry.getKey(), limit);
            }
        } catch (IOException error) {
            throw new IllegalStateException("Cannot read food rebalance data", error);
        }
        // Raw ingredients (produce, dough, raw meat and fish) keep their normal stack size.
        var ingredients = FoodStacks.class.getResourceAsStream("/stackable_ingredients.json");
        if (ingredients == null) throw new IllegalStateException("Missing stackable ingredient data");
        try (var reader = new InputStreamReader(ingredients, StandardCharsets.UTF_8)) {
            for (JsonElement id : new Gson().fromJson(reader, com.google.gson.JsonArray.class))
                result.remove(id.getAsString());
        } catch (IOException error) {
            throw new IllegalStateException("Cannot read stackable ingredient data", error);
        }
        limits = Map.copyOf(result);
        return limits;
    }

    static int limit(Item item) {
        Integer cached = CACHE.get(item);
        if (cached != null) return cached;
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
        // Unregistered items resolve to air; don't cache them until they are registered.
        if (key == null || (item != Items.f_41852_ && key.equals(new ResourceLocation("minecraft", "air"))))
            return 0;
        int limit = limits().getOrDefault(key.toString(), 0);
        CACHE.put(item, limit);
        return limit;
    }

    public static int maxStackSize(int original, Item item) {
        int limit = limit(item);
        return limit > 0 ? limit : original;
    }

    public static int maxStackSize(int original, ItemStack stack) {
        return stack.m_41619_() ? original : maxStackSize(original, stack.m_41720_());
    }

    // Many food items return their bowl/plate in place of the eaten stack, which deletes the rest
    // of the stack once foods stack above one. Keep the remaining food and hand over the container.
    public static ItemStack finishEating(ItemStack result, LivingEntity entity, ItemStack eaten) {
        ItemStack held = entity.m_21211_();
        if (result == held || held.m_41619_() || result.m_41619_()
                || held.m_41613_() >= eaten.m_41613_() || limit(eaten.m_41720_()) == 0
                || !(entity instanceof Player player)) return result;
        if (!entity.m_9236_().f_46443_ && !player.m_150109_().m_36054_(result))
            player.m_36176_(result, false);
        return held;
    }
}
