package serverfixes.skillet;

import com.google.gson.JsonObject;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

public final class SkilletRecipe implements Recipe<CraftingContainer> {
    public static final RecipeType<SkilletRecipe> TYPE = new RecipeType<>() {
        @Override public String toString() { return "skillet_compat:skillet_crafting"; }
    };

    private final ResourceLocation id;
    private final Recipe<CraftingContainer> recipe;
    private final RecipeSerializer<?> recipeSerializer;
    private final ResourceLocation recipeSerializerId;
    private final int cookTime;
    private final float experience;

    private SkilletRecipe(ResourceLocation id, Recipe<CraftingContainer> recipe,
                          RecipeSerializer<?> recipeSerializer, ResourceLocation recipeSerializerId,
                          int cookTime, float experience) {
        this.id = id;
        this.recipe = recipe;
        this.recipeSerializer = recipeSerializer;
        this.recipeSerializerId = recipeSerializerId;
        this.cookTime = cookTime;
        this.experience = experience;
    }

    public int cookTime() { return cookTime; }
    public float experience() { return experience; }
    public Recipe<CraftingContainer> wrappedRecipe() { return recipe; }

    /**
     * Cook time by food tier, which the route's XP identifies (0.25 / 0.75 / 1.25 / 1.75 for Tiers 1-4):
     * 3, 4, 6 and 8 seconds. Small recipes keep their shorter ingredient-count time.
     */
    private static int cookTicks(long inputs, float experience) {
        int byTier = experience <= 0.25F ? 60 : experience <= 0.75F ? 80 : experience <= 1.25F ? 120 : 160;
        int byInputs = inputs <= 2 ? 60 : inputs <= 4 ? 100 : inputs <= 6 ? 140 : 180;
        return Math.min(byTier, byInputs);
    }

    static SkilletRecipe fromCrafting(CraftingRecipe recipe, float experience) {
        ResourceLocation original = recipe.m_6423_();
        ResourceLocation id = new ResourceLocation("skillet_compat",
            original.m_135827_() + "/" + original.m_135815_() + "__skillet_01");
        long inputs = recipe.m_7527_().stream().filter(ingredient -> ingredient != Ingredient.f_43901_).count();
        int ticks = cookTicks(inputs, experience);
        RecipeSerializer<?> serializer = recipe.m_7707_();
        return new SkilletRecipe(id, recipe, serializer, ForgeRegistries.RECIPE_SERIALIZERS.getKey(serializer),
                                 ticks, experience);
    }

    @Override public boolean m_5818_(CraftingContainer container, Level level) {
        return recipe.m_5818_(container, level);
    }

    @Override public ItemStack m_5874_(CraftingContainer container, net.minecraft.core.RegistryAccess registries) {
        return recipe.m_5874_(container, registries);
    }

    @Override public boolean m_8004_(int width, int height) {
        return width <= 3 && height <= 3 && recipe.m_8004_(width, height);
    }

    @Override public ItemStack m_8043_(net.minecraft.core.RegistryAccess registries) {
        return recipe.m_8043_(registries);
    }

    @Override public net.minecraft.core.NonNullList<ItemStack> m_7457_(CraftingContainer container) {
        return recipe.m_7457_(container);
    }

    @Override public net.minecraft.core.NonNullList<Ingredient> m_7527_() { return recipe.m_7527_(); }
    @Override public boolean m_5598_() { return recipe.m_5598_(); }
    @Override public boolean m_271738_() { return recipe.m_271738_(); }
    @Override public ItemStack m_8042_() { return recipe.m_8042_(); }
    @Override public ResourceLocation m_6423_() { return id; }
    @Override public RecipeSerializer<?> m_7707_() { return Serializer.INSTANCE; }
    @Override public RecipeType<?> m_6671_() { return TYPE; }

    public static final class Serializer implements RecipeSerializer<SkilletRecipe> {
        public static final Serializer INSTANCE = new Serializer();

        private Serializer() { }

        @Override public SkilletRecipe m_6729_(ResourceLocation id, JsonObject json) {
            JsonObject nested = json.getAsJsonObject("recipe");
            String type = nested.get("type").getAsString();
            ResourceLocation serializerId = new ResourceLocation(type);
            RecipeSerializer<?> serializer = ForgeRegistries.RECIPE_SERIALIZERS.getValue(serializerId);
            if (serializer == null) throw new IllegalArgumentException("Unknown nested recipe serializer: " + serializerId);
            Recipe<?> decoded = serializer.m_6729_(id, nested);
            if (!(decoded instanceof net.minecraft.world.item.crafting.CraftingRecipe)) {
                throw new IllegalArgumentException("Skillet recipe must wrap a crafting recipe: " + id);
            }
            @SuppressWarnings("unchecked")
            Recipe<CraftingContainer> crafting = (Recipe<CraftingContainer>) decoded;
            int cookTime = json.get("cook_time").getAsInt();
            float experience = json.has("experience") ? json.get("experience").getAsFloat() : 0.75F;
            if (cookTime <= 0 || experience < 0 || !Float.isFinite(experience)) {
                throw new IllegalArgumentException("Invalid skillet recipe timing or experience: " + id);
            }
            return new SkilletRecipe(id, crafting, serializer, serializerId, cookTime, experience);
        }

        @Override public SkilletRecipe m_8005_(ResourceLocation id, FriendlyByteBuf buffer) {
            ResourceLocation serializerId = buffer.m_130281_();
            RecipeSerializer<?> serializer = ForgeRegistries.RECIPE_SERIALIZERS.getValue(serializerId);
            if (serializer == null) throw new IllegalArgumentException("Unknown nested recipe serializer: " + serializerId);
            Recipe<?> decoded = serializer.m_8005_(id, buffer);
            if (!(decoded instanceof net.minecraft.world.item.crafting.CraftingRecipe)) {
                throw new IllegalArgumentException("Skillet recipe must wrap a crafting recipe: " + id);
            }
            @SuppressWarnings("unchecked")
            Recipe<CraftingContainer> crafting = (Recipe<CraftingContainer>) decoded;
            int cookTime = buffer.readInt();
            float experience = buffer.readFloat();
            return new SkilletRecipe(id, crafting, serializer, serializerId, cookTime, experience);
        }

        @Override public void m_6178_(FriendlyByteBuf buffer, SkilletRecipe recipe) {
            buffer.m_130085_(recipe.recipeSerializerId);
            writeWrappedRecipe(recipe.recipeSerializer, buffer, recipe.recipe);
            buffer.writeInt(recipe.cookTime);
            buffer.writeFloat(recipe.experience);
        }

        @SuppressWarnings("unchecked")
        private static void writeWrappedRecipe(RecipeSerializer<?> serializer, FriendlyByteBuf buffer,
                                               Recipe<CraftingContainer> recipe) {
            ((RecipeSerializer<Recipe<CraftingContainer>>) serializer).m_6178_(buffer, recipe);
        }
    }
}
