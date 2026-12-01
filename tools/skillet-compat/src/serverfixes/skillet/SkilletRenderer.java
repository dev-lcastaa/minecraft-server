package serverfixes.skillet;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import vectorwing.farmersdelight.common.block.entity.SkilletBlockEntity;

public final class SkilletRenderer extends vectorwing.farmersdelight.client.renderer.SkilletRenderer {
    public SkilletRenderer(net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override public void render(SkilletBlockEntity skillet, float partialTick, PoseStack pose,
                                 MultiBufferSource buffers, int packedLight, int packedOverlay) {
        super.render(skillet, partialTick, pose, buffers, packedLight, packedOverlay);
        if (skillet.m_58904_() == null) return;

        SkilletState state = SkilletState.of(skillet);
        ItemStack output = state.inventory.getStackInSlot(11);
        if (!output.m_41619_()) {
            renderItem(output, skillet, pose, buffers, packedLight, packedOverlay, 0.5D, 0.22D, 0.5D, 0.38F, 12);
            return;
        }

        for (int slot = 0; slot < 9; slot++) {
            ItemStack ingredient = state.inventory.getStackInSlot(slot);
            if (ingredient.m_41619_()) continue;
            int row = slot / 3;
            int column = slot % 3;
            renderItem(ingredient, skillet, pose, buffers, packedLight, packedOverlay,
                0.5D + (column - 1) * 0.19D, 0.18D, 0.5D + (row - 1) * 0.19D,
                0.22F, slot + 1);
        }
    }

    private static void renderItem(ItemStack stack, SkilletBlockEntity skillet, PoseStack pose,
                                   MultiBufferSource buffers, int packedLight, int packedOverlay,
                                   double x, double y, double z, float scale, int seed) {
        pose.m_85836_();
        pose.m_85837_(x, y, z);
        pose.m_85841_(scale, scale, scale);
        Minecraft.m_91087_().m_91291_().m_269128_(stack, ItemDisplayContext.FIXED,
            packedLight, packedOverlay, pose, buffers, skillet.m_58904_(), seed);
        pose.m_85849_();
    }
}
