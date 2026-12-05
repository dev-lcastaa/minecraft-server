package serverfixes.skillet;

import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.NetworkHooks;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import vectorwing.farmersdelight.common.block.entity.SkilletBlockEntity;
import vectorwing.farmersdelight.common.block.FeastBlock;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Map;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.event.AddReloadListenerEvent;

@Mod(SkilletCompat.MOD_ID)
public final class SkilletCompat {
    public static final String MOD_ID = "skillet_compat";
    private static final ResourceLocation SKILLET_INVENTORY =
        new ResourceLocation(MOD_ID, "skillet_inventory");
    private static final Map<String, Map<String, Float>> MEALS = loadMeals();

    private static Map<String, Map<String, Float>> loadMeals() {
        var stream = SkilletCompat.class.getResourceAsStream("/skillet_meals.json");
        if (stream == null) throw new IllegalStateException("Missing skillet meal routes");
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return new Gson().fromJson(reader, new TypeToken<Map<String, Map<String, Float>>>() {}.getType());
        } catch (IOException error) {
            throw new IllegalStateException("Cannot read skillet meal routes", error);
        }
    }

    @SubscribeEvent
    public void routeMeals(AddReloadListenerEvent event) {
        // Wrap the effective recipe after vanilla, Forge conditions, datapacks and KubeJS.
        event.addListener((ResourceManagerReloadListener) resources -> {
            var manager = event.getServerResources().m_206887_();
            var recipes = new ArrayList<Recipe<?>>();
            for (Recipe<?> recipe : manager.m_44051_()) {
                var outputs = MEALS.get(recipe.m_6423_().toString());
                if (outputs != null && recipe instanceof CraftingRecipe meal && meal.m_8004_(3, 3)) {
                    var result = meal.m_8043_(event.getRegistryAccess());
                    var outputKey = ForgeRegistries.ITEMS.getKey(result.m_41720_());
                    Float experience = outputKey == null ? null : outputs.get(outputKey.toString());
                    // Special recipes such as suspicious stew only know their output when assembled.
                    if (experience == null && result.m_41619_() && outputs.size() == 1)
                        experience = outputs.values().iterator().next();
                    if (experience != null) {
                        // Routed meals are skillet-only; the crafting grid copy is dropped.
                        recipes.add(SkilletRecipe.fromCrafting(meal, experience));
                        continue;
                    }
                }
                recipes.add(recipe);
            }
            manager.m_44024_(recipes);
        });
    }
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
        DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS =
        DeferredRegister.create(ForgeRegistries.MENU_TYPES, MOD_ID);
    private static final DeferredRegister<Block> BLOCKS =
        DeferredRegister.create(ForgeRegistries.BLOCKS, MOD_ID);
    private static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, MOD_ID);
    private static final RegistryObject<Item> BBQ_RIBS_SERVING = ITEMS.register("bbq_ribs_serving",
        () -> new Item(new Item.Properties().m_41489_(
            new FoodProperties.Builder().m_38760_(10).m_38758_(0.7F).m_38767_())));
    private static final RegistryObject<FeastBlock> BBQ_RIBS_FEAST = BLOCKS.register("bbq_ribs_feast",
        () -> new FeastBlock(BlockBehaviour.Properties.m_284310_().m_60911_(0.5F),
            BBQ_RIBS_SERVING::get, false, true));
    private static final RegistryObject<Item> BBQ_RIBS_FEAST_ITEM = ITEMS.register("bbq_ribs_feast",
        () -> new BlockItem(BBQ_RIBS_FEAST.get(), new Item.Properties()));
    static final RegistryObject<Item> ULTIMATE_COOKBOOK =
        ITEMS.register("ultimate_cookbook", UltimateCookbookItem::new);
    private static final RegistryObject<SkilletRecipe.Serializer> SKILLET_SERIALIZER =
        SERIALIZERS.register("skillet_crafting", () -> SkilletRecipe.Serializer.INSTANCE);
    static final RegistryObject<MenuType<SkilletMenu>> SKILLET_MENU =
        MENUS.register("skillet", () -> IForgeMenuType.create(SkilletMenu::new));

    public SkilletCompat() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        SERIALIZERS.register(modBus);
        MENUS.register(modBus);
        modBus.addListener(this::registerRecipeTypes);
        modBus.addListener(this::addCreativeItems);
        MinecraftForge.EVENT_BUS.register(this);
        DistExecutor.safeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT, () -> SkilletClient::register);
    }

    private void addCreativeItems(net.minecraftforge.event.BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(net.minecraft.world.item.CreativeModeTabs.f_256869_))
            event.m_246326_(ULTIMATE_COOKBOOK.get());
    }

    private void registerRecipeTypes(net.minecraftforge.registries.RegisterEvent event) {
        if (event.getRegistryKey().equals(ForgeRegistries.Keys.RECIPE_TYPES)) {
            event.register(ForgeRegistries.Keys.RECIPE_TYPES, helper ->
                helper.register("skillet_crafting", SkilletRecipe.TYPE));
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onSkilletRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !event.getEntity().m_6144_()) return;
        if (!(event.getLevel().m_7702_(event.getPos()) instanceof SkilletBlockEntity skillet)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getLevel().m_5776_() || !(event.getEntity() instanceof ServerPlayer player)) return;
        NetworkHooks.openScreen(player,
            new SimpleMenuProvider((id, inventory, ignored) -> new SkilletMenu(id, inventory, skillet),
                Component.m_237115_("container.skillet_compat.skillet")),
            buffer -> buffer.m_130064_(event.getPos()));
    }

    @SubscribeEvent
    public void attachSkilletInventory(AttachCapabilitiesEvent<BlockEntity> event) {
        if (!(event.getObject() instanceof SkilletBlockEntity skillet)) return;
        SkilletCapability capability = new SkilletCapability(skillet);
        event.addCapability(SKILLET_INVENTORY, capability);
        event.addListener(capability::invalidate);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onSkilletBreak(BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof net.minecraft.world.level.Level level)
                || level.m_5776_()) return;
        if (!(level.m_7702_(event.getPos()) instanceof SkilletBlockEntity skillet)) return;
        SkilletRuntime.dropContents(level, event.getPos(), skillet, event.getPlayer().m_7500_());
    }
}
