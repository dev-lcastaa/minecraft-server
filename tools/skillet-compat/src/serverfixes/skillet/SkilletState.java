package serverfixes.skillet;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import vectorwing.farmersdelight.common.block.entity.SkilletBlockEntity;

final class SkilletState {
    static final int OUTPUT = 11;
    static final int SIZE = 20;
    private static final String DATA_KEY = "SkilletCompat";
    private static final Map<SkilletBlockEntity, SkilletState> STATES = new WeakHashMap<>();

    static SkilletState of(SkilletBlockEntity skillet) {
        return STATES.computeIfAbsent(skillet, SkilletState::new);
    }

    private final WeakReference<SkilletBlockEntity> blockEntity;
    final ItemStackHandler inventory;
    int cookTime;
    int cookTimeTotal;
    float pendingExperience;
    String currentRecipeId;
    private boolean batchUpdate;

    private SkilletState(SkilletBlockEntity blockEntity) {
        this.blockEntity = new WeakReference<>(blockEntity);
        CompoundTag data = blockEntity.getPersistentData().m_128469_(DATA_KEY);
        inventory = new ItemStackHandler(SIZE) {
            @Override protected void onContentsChanged(int slot) {
                if (!batchUpdate) save();
            }

            @Override public boolean isItemValid(int slot, ItemStack stack) {
                return slot < 9;
            }
        };
        if (data.m_128403_("Items")) {
            CompoundTag items = data.m_128469_("Items").m_6426_();
            items.m_128405_("Size", SIZE);
            inventory.deserializeNBT(items);
            // Old slot 9 was a generated preview, never a real item.
            batchUpdate = true;
            inventory.setStackInSlot(9, ItemStack.f_41583_);
            batchUpdate = false;
        }
        cookTime = data.m_128451_("CookTime");
        cookTimeTotal = data.m_128451_("CookTimeTotal");
        pendingExperience = data.m_128457_("PendingExperience");
        currentRecipeId = data.m_128461_("CurrentRecipe");
    }

    static int remainderSlot(int i) {
        // Keep the old container and output indices for existing worlds.
        return i == 0 ? 10 : OUTPUT + i;
    }

    void returnContainers(Player player) {
        if (!(player instanceof ServerPlayer)) return;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = inventory.extractItem(remainderSlot(i), Integer.MAX_VALUE, false);
            if (!stack.m_41619_()) player.m_150109_().m_150079_(stack);
        }
    }

    void beginBatchUpdate() {
        batchUpdate = true;
    }

    void endBatchUpdate() {
        batchUpdate = false;
        save();
    }

    void save() {
        SkilletBlockEntity entity = blockEntity.get();
        if (entity == null) return;
        CompoundTag data = new CompoundTag();
        data.m_128365_("Items", inventory.serializeNBT());
        data.m_128405_("CookTime", cookTime);
        data.m_128405_("CookTimeTotal", cookTimeTotal);
        data.m_128350_("PendingExperience", pendingExperience);
        data.m_128359_("CurrentRecipe", currentRecipeId == null ? "" : currentRecipeId);
        entity.getPersistentData().m_128365_(DATA_KEY, data);
        entity.m_6596_();
    }
}
