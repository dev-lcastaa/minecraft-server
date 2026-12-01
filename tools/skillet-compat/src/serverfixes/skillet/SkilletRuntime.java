package serverfixes.skillet;

import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import vectorwing.farmersdelight.common.block.entity.SkilletBlockEntity;

public final class SkilletRuntime {
    private static final Logger LOGGER = LoggerFactory.getLogger(SkilletRuntime.class);
    private static final AbstractContainerMenu RECIPE_MENU = new AbstractContainerMenu(null, -1) {
        @Override public ItemStack m_7648_(Player player, int index) { return ItemStack.f_41583_; }
        @Override public boolean m_6875_(Player player) { return false; }
    };
    private SkilletRuntime() { }

    public static void tick(Level level, BlockPos pos, BlockState blockState, SkilletBlockEntity skillet) {
        if (level.m_5776_()) return;

        SkilletState state = SkilletState.of(skillet);
        CraftingContainer grid = new TransientCraftingContainer(RECIPE_MENU, 3, 3);
        for (int slot = 0; slot < 9; slot++) {
            grid.m_6836_(slot, state.inventory.getStackInSlot(slot).m_41777_());
        }

        Optional<SkilletRecipe> matched =
            level.m_7465_().m_44015_(SkilletRecipe.TYPE, grid, level);
        if (matched.isEmpty()) {
            clearRecipe(state);
            return;
        }

        SkilletRecipe recipe = matched.get();
        String recipeId = recipe.m_6423_().toString();
        if (!recipeId.equals(state.currentRecipeId)) {
            state.currentRecipeId = recipeId;
            state.cookTime = 0;
        }
        state.cookTimeTotal = recipe.cookTime();

        if (!skillet.isHeated()) {
            state.save();
            return;
        }

        if (state.cookTime < state.cookTimeTotal) state.cookTime++;
        if (state.cookTime >= state.cookTimeTotal && state.inventory.getStackInSlot(SkilletState.OUTPUT).m_41619_()) {
            finishCook(state, recipe, grid, level, pos);
        } else {
            state.save();
        }
    }

    private static void clearRecipe(SkilletState state) {
        boolean changed = state.currentRecipeId != null && !state.currentRecipeId.isEmpty()
            || state.cookTime != 0 || state.cookTimeTotal != 0;
        if (!changed) return;
        state.currentRecipeId = "";
        state.cookTime = 0;
        state.cookTimeTotal = 0;
        state.save();
    }

    private static void finishCook(SkilletState state, SkilletRecipe recipe, CraftingContainer grid, Level level,
                                   BlockPos pos) {
        ItemStack result = recipe.m_5874_(grid, level.m_9598_());
        if (result.m_41619_()) return;

        NonNullList<ItemStack> remainders = recipe.m_7457_(grid);
        int[] remainderSlots = allocateRemainders(state, remainders);
        if (remainderSlots == null) return;
        int experiencePoints;

        state.beginBatchUpdate();
        try {
            for (int slot = 0; slot < 9; slot++) {
                if (!state.inventory.getStackInSlot(slot).m_41619_()) state.inventory.extractItem(slot, 1, false);
            }
            for (int i = 0; i < remainders.size(); i++) {
                ItemStack remainder = remainders.get(i);
                if (remainder.m_41619_()) continue;
                state.inventory.setStackInSlot(remainderSlots[i], remainder);
            }
            state.inventory.setStackInSlot(SkilletState.OUTPUT, result);
            float totalExperience = state.pendingExperience + recipe.experience();
            experiencePoints = (int) Math.floor(totalExperience);
            state.pendingExperience = totalExperience;
            state.cookTime = 0;
        } finally {
            state.endBatchUpdate();
        }
        if (experiencePoints > 0) awardExperience(level, pos, state, experiencePoints);
    }

    private static void awardExperience(Level level, BlockPos pos, SkilletState state, int points) {
        ExperienceOrb orb = new ExperienceOrb(level,
            pos.m_123341_() + 0.5D, pos.m_123342_() + 0.65D, pos.m_123343_() + 0.5D, points);
        if (level.m_7967_(orb)) {
            state.pendingExperience -= points;
            state.save();
        } else {
            state.save();
            LOGGER.error("Could not spawn skillet experience orb at {}; keeping {} XP points queued.",
                pos, state.pendingExperience);
        }
    }

    private static int[] allocateRemainders(SkilletState state, NonNullList<ItemStack> remainders) {
        int next = 0;
        int[] targets = new int[remainders.size()];
        for (int i = 0; i < remainders.size(); i++) {
            if (remainders.get(i).m_41619_()) continue;
            while (next < 9 && !state.inventory.getStackInSlot(SkilletState.remainderSlot(next)).m_41619_()) next++;
            if (next == 9) return null;
            targets[i] = SkilletState.remainderSlot(next++);
        }
        return targets;
    }

    public static void dropContents(Level level, BlockPos pos, SkilletBlockEntity skillet, boolean creative) {
        SkilletState state = SkilletState.of(skillet);
        state.beginBatchUpdate();
        try {
            for (int slot = 0; slot < SkilletState.SIZE; slot++) {
                if (slot == 9) continue;
                ItemStack stack = state.inventory.extractItem(slot, Integer.MAX_VALUE, false);
                if (creative || stack.m_41619_()) continue;
                ItemEntity item = new ItemEntity(level,
                    pos.m_123341_() + 0.5D, pos.m_123342_() + 0.65D, pos.m_123343_() + 0.5D, stack);
                if (!level.m_7967_(item)) {
                    state.inventory.setStackInSlot(slot, stack);
                    LOGGER.error("Could not drop skillet inventory at {}; preserving {} in slot {}.",
                        pos, stack, slot);
                }
            }
            state.cookTime = 0;
            state.cookTimeTotal = 0;
            state.pendingExperience = 0;
            state.currentRecipeId = "";
        } finally {
            state.endBatchUpdate();
        }
    }

}
