package clientfixes.emi;

import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiRecipe;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraftforge.common.MinecraftForge;

/**
 * EMIffect makes each status effect page as tall as its description, but EMI clips pages to the window, so long
 * descriptions spill out of the panel. Those pages are swapped for {@link ScrollingEffectInfo}, which shows a fixed
 * number of lines with a scroll bar.
 */
@EmiEntrypoint
public final class EffectInfoScrollPlugin implements EmiPlugin {
    static final String INFO = "io.github.prismwork.emiffect.recipe.StatusEffectInfo";
    static final String STACK = "io.github.prismwork.emiffect.util.stack.StatusEffectEmiStack";
    private static boolean listening;

    @Override
    public void register(EmiRegistry registry) {
        Class<?> info;
        Constructor<?> create;
        Method stackOf;
        try {
            info = Class.forName(INFO);
            Class<?> stack = Class.forName(STACK);
            create = info.getConstructor(MobEffect.class, stack);
            stackOf = stack.getMethod("of", MobEffect.class);
        } catch (ReflectiveOperationException | LinkageError error) {
            return;
        }
        Font font = Minecraft.m_91087_().f_91062_;
        Set<ResourceLocation> replaced = new HashSet<>();
        for (MobEffect effect : BuiltInRegistries.f_256974_) {
            ResourceLocation id = BuiltInRegistries.f_256974_.m_7981_(effect);
            if (id == null) continue;
            Component description = Component.m_237115_("effect." + id.m_135827_() + "." + id.m_135815_() + ".description");
            if (font.m_92923_(description, ScrollingEffectInfo.FULL_WIDTH).size() <= ScrollingEffectInfo.VISIBLE) continue;
            try {
                EmiRecipe original = (EmiRecipe) create.newInstance(effect, stackOf.invoke(null, effect));
                registry.addRecipe(new ScrollingEffectInfo(original, effect,
                    font.m_92923_(description, ScrollingEffectInfo.TEXT_WIDTH)));
                replaced.add(original.getId());
            } catch (ReflectiveOperationException | RuntimeException error) {
                // Leave EMIffect's own page in place.
            }
        }
        registry.removeRecipes(recipe -> recipe.getClass() == info && replaced.contains(recipe.getId()));
        if (!listening) {
            listening = true;
            MinecraftForge.EVENT_BUS.addListener(ScrollingEffectInfo::onMouseScrolled);
        }
    }
}
