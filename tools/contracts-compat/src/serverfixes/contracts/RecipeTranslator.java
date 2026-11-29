package serverfixes.contracts;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/**
 * Rewrites station recipes into the JSON shapes Farmer's Contracts' RecipeCostSolver already prices.
 * Kettle fluids become pseudo items in 250 mB units, so a bottle costs its share of the brew.
 */
public final class RecipeTranslator {
    public static final String FLUID_ITEM = "contracts_compat:fluid/";
    public static final int UNIT_MB = 250;
    private static final String SHAPELESS = "minecraft:crafting_shapeless";

    private RecipeTranslator() { }

    public static String fluidItem(String fluid) {
        int colon = fluid.indexOf(':');
        String namespace = colon < 0 ? "minecraft" : fluid.substring(0, colon);
        return FLUID_ITEM + namespace + "/" + fluid.substring(colon + 1);
    }

    public static int units(int millibuckets) {
        return Math.max(1, Math.round(millibuckets / (float) UNIT_MB));
    }

    public static Map<ResourceLocation, JsonElement> translateAll(Map<ResourceLocation, JsonElement> recipes,
                                                                  Map<String, String> buckets) {
        Map<ResourceLocation, JsonElement> out = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, JsonElement> entry : recipes.entrySet()) {
            List<JsonElement> translated = translate(entry.getValue());
            if (translated.size() == 1) out.put(entry.getKey(), translated.get(0));
            else for (int i = 0; i < translated.size(); i++)
                out.put(new ResourceLocation(entry.getKey() + "_branch_" + i), translated.get(i));
        }
        out.put(new ResourceLocation("contracts_compat:fluid_source/minecraft/water"),
            shapeless(new JsonArray(), fluidItem("minecraft:water"), 1));
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("minecraft:milk", "minecraft:milk_bucket");
        sources.putAll(buckets);
        Set<String> brewed = brewedFluids(out);
        for (Map.Entry<String, String> bucket : sources.entrySet()) {
            String fluid = fluidItem(bucket.getKey());
            // Bucket fallbacks only price fluids that no kettle recipe produces.
            if (bucket.getKey().equals("minecraft:water") || brewed.contains(fluid)) continue;
            JsonArray ingredients = new JsonArray();
            ingredients.add(item(bucket.getValue()));
            out.put(new ResourceLocation("contracts_compat:fluid_source/" + fluid.substring(FLUID_ITEM.length())),
                shapeless(ingredients, fluid, 1000 / UNIT_MB));
        }
        return out;
    }

    private static Set<String> brewedFluids(Map<ResourceLocation, JsonElement> recipes) {
        Set<String> brewed = new HashSet<>();
        for (JsonElement recipe : recipes.values()) {
            if (!recipe.isJsonObject() || !recipe.getAsJsonObject().has("result")) continue;
            JsonElement result = recipe.getAsJsonObject().get("result");
            if (result.isJsonObject() && result.getAsJsonObject().has("item")
                    && result.getAsJsonObject().get("item").isJsonPrimitive()) {
                String id = result.getAsJsonObject().get("item").getAsString();
                if (id.startsWith(FLUID_ITEM)) brewed.add(id);
            }
        }
        return brewed;
    }

    public static List<JsonElement> translate(JsonElement raw) {
        List<JsonElement> out = new ArrayList<>();
        if (!raw.isJsonObject()) {
            out.add(raw);
            return out;
        }
        JsonObject json = raw.getAsJsonObject();
        String type = json.has("type") ? json.get("type").getAsString() : "";
        switch (type) {
            case "forge:conditional" -> {
                if (json.has("recipes")) for (JsonElement branch : json.getAsJsonArray("recipes"))
                    if (branch.isJsonObject() && branch.getAsJsonObject().has("recipe"))
                        out.addAll(translate(branch.getAsJsonObject().get("recipe")));
            }
            case "farmersrespite:brewing" -> {
                JsonObject result = json.getAsJsonObject("result");
                JsonArray ingredients = json.has("ingredients") ? json.getAsJsonArray("ingredients").deepCopy() : new JsonArray();
                if (json.has("base") && json.get("base").isJsonObject()) {
                    JsonObject base = json.getAsJsonObject("base");
                    addFluid(ingredients, base.get("fluid").getAsString(), amount(base));
                }
                out.add(shapeless(ingredients, fluidItem(result.get("fluid").getAsString()), units(amount(result))));
            }
            case "farmersrespite:kettle_pouring" -> {
                // Containers are ignored, matching the solver's treatment of cooking-pot bowls.
                JsonArray ingredients = new JsonArray();
                addFluid(ingredients, json.get("fluid").getAsString(),
                    json.has("amount") ? json.get("amount").getAsInt() : UNIT_MB);
                JsonObject output = json.getAsJsonObject("output");
                out.add(shapeless(ingredients, output.get("item").getAsString(),
                    output.has("count") ? output.get("count").getAsInt() : 1));
            }
            case "dungeonsdelight:monster_cooking" -> {
                JsonObject copy = json.deepCopy();
                copy.addProperty("type", "farmersdelight:cooking");
                out.add(copy);
            }
            default -> out.add(json);
        }
        return out;
    }

    public static JsonObject shapeless(JsonArray ingredients, String result, int count) {
        JsonObject json = new JsonObject();
        json.addProperty("type", SHAPELESS);
        json.add("ingredients", ingredients);
        JsonObject output = new JsonObject();
        output.addProperty("item", result);
        output.addProperty("count", Math.max(1, count));
        json.add("result", output);
        return json;
    }

    public static JsonObject item(String id) {
        JsonObject json = new JsonObject();
        json.addProperty("item", id);
        return json;
    }

    private static int amount(JsonObject fluid) {
        if (fluid.has("count")) return fluid.get("count").getAsInt();
        if (fluid.has("amount")) return fluid.get("amount").getAsInt();
        return 1000;
    }

    private static void addFluid(JsonArray ingredients, String fluid, int millibuckets) {
        JsonObject unit = item(fluidItem(fluid));
        for (int i = 0; i < units(millibuckets); i++) ingredients.add(unit.deepCopy());
    }
}
