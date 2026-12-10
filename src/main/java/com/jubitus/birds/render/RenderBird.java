package com.jubitus.birds.render;

import com.jubitus.birds.flight.ClientBird;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderLivingBase;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;


public class RenderBird extends RenderLivingBase<ClientBird> {

    public RenderBird(RenderManager renderManager) {
        super(renderManager, createModel(), 0.0F);
    }

    private static ModelBase createModel() {
        return new ModelBird();
    }

    @Override
    protected ResourceLocation getEntityTexture(ClientBird entity) {
        return entity != null ? entity.texture : null;
    }

    @Override
    protected void preRenderCallback(ClientBird entity, float partialTickTime) {
        double scale = entity.getScale();
        GlStateManager.scale(scale, scale, scale);
    }

    @Override
    protected void applyRotations(ClientBird entity, float ageInTicks, float rotationYaw, float partialTicks) {
        // Shortest way round: across the ±180° seam a plain lerp spins the bird a full turn in one frame.
        float yaw = entity.prevRotationYaw + MathHelper.wrapDegrees(entity.rotationYaw - entity.prevRotationYaw) * partialTicks;
        float pitch = entity.prevRotationPitch + (entity.rotationPitch - entity.prevRotationPitch) * partialTicks;
        float roll = entity.getRoll(partialTicks);

        GlStateManager.rotate(yaw, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotate(pitch, 1.0F, 0.0F, 0.0F);
        GlStateManager.rotate(roll, 0.0F, 0.0F, 1.0F);
    }

    @Override
    protected void renderModel(ClientBird entity,
                               float limbSwing,
                               float limbSwingAmount,
                               float ageInTicks,
                               float netHeadYaw,
                               float headPitch,
                               float scaleFactor) {
        GlStateManager.disableLighting();
        try {
            super.renderModel(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch, scaleFactor);
        } finally {
            GlStateManager.enableLighting();
        }
    }

    @Override
    protected float handleRotationFloat(ClientBird livingBase, float partialTicks) {
        return 0.0F;
    }

    @Override
    protected boolean canRenderName(ClientBird entity) {
        return false;
    }
}