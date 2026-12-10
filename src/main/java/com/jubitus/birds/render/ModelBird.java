package com.jubitus.birds.render;

import net.minecraft.util.math.MathHelper;

import com.jubitus.birds.flight.ClientBird;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;


public class ModelBird extends ModelBase {

    private static final double LOD_HYST = 8.0;

    private static final byte LOD_HIGH = 0;
    private static final byte LOD_MED = 1;
    private static final byte LOD_LOW = 2;
    private static final byte LOD_ULTRA = 3;
    /** Rings kept per level of detail; 0 = all. */
    private static final int[] LOD_RINGS = {0, 6, 5, 4};

    private static final double CORE_MAX_DIST2 = 64.0 * 64.0;
    private static final int HALF_W_BIN_MIN = 16;
    private static final int HALF_W_BIN_MAX = 32;
    private static final float FADE_IN_TICKS = 20.0f;

    @Override
    public void render(Entity entity,
                       float limbSwing,
                       float limbSwingAmount,
                       float ageInTicks,
                       float netHeadYaw,
                       float headPitch,
                       float scale) {
        if (!(entity instanceof ClientBird)) return;

        ClientBird bird = (ClientBird) entity;
        ResourceLocation tex = bird.texture;
        if (tex == null) return;

        BirdSilhouetteCache.Shape shape = BirdSilhouetteCache.getOrBuild(tex, bird.species.base().silhouette);
        if (shape == null || shape.outer == null) return;

        double dx = bird.posX - Minecraft.getMinecraft().getRenderManager().viewerPosX;
        double dy = bird.posY - Minecraft.getMinecraft().getRenderManager().viewerPosY;
        double dz = bird.posZ - Minecraft.getMinecraft().getRenderManager().viewerPosZ;
        double dist2 = dx * dx + dy * dy + dz * dz;

        float alpha = fadeAlpha(bird, dx, dz);
        if (alpha <= 0.0f) return;

        byte lod = pickLodHysteresis(bird, dist2);

        // the core's colour is baked into its vertices and cannot fade: left out while fading
        boolean includeCore = shape.core != null && lod <= LOD_MED && dist2 <= CORE_MAX_DIST2 && alpha >= 1.0f;

        double time = Minecraft.getMinecraft().world.getTotalWorldTime() + Minecraft.getMinecraft().getRenderPartialTicks();
        double flap = bird.getFlapAmplitude() * Math.sin((time + (bird.getId() & 255L)) * bird.getFlapSpeed());
        int widthBin = MathHelper.clamp((int) Math.round((BirdMesh.REST_HALF_WIDTH + flap) * 20.0), HALF_W_BIN_MIN, HALF_W_BIN_MAX);

        BirdMesh mesh = shape.mesh(LOD_RINGS[lod], widthBin, includeCore);
        if (alpha >= 1.0f) {
            mesh.draw(includeCore, false);
            return;
        }
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        GlStateManager.color(1.0f, 1.0f, 1.0f, alpha);
        mesh.draw(false, false);
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        GlStateManager.disableBlend();
    }

    /**
     * Birds fade in when they appear and fade out towards the render distance by themselves, so they never pop,
     * whether the fog is there or not (Distant Horizons and similar mods remove it). They appear and leave past it.
     */
    private static float fadeAlpha(ClientBird bird, double dx, double dz) {
        float age = (bird.ticksExisted + Minecraft.getMinecraft().getRenderPartialTicks()) / FADE_IN_TICKS;
        double end = Minecraft.getMinecraft().gameSettings.renderDistanceChunks * 16.0 - 8.0;
        double start = end - Math.max(32.0, end * 0.25);
        double byDistance = (end - Math.sqrt(dx * dx + dz * dz)) / (end - start);
        return (float) MathHelper.clamp(Math.min(age, byDistance), 0.0, 1.0);
    }

    private static byte pickLodHysteresis(ClientBird bird, double dist2) {
        byte lod = (bird.renderLod < 0) ? LOD_HIGH : bird.renderLod;

        double highOut = sqr(32.0 + LOD_HYST);
        double medOut = sqr(64.0 + LOD_HYST);
        double lowOut = sqr(128.0 + LOD_HYST);

        double highIn = sqr(32.0 - LOD_HYST);
        double medIn = sqr(64.0 - LOD_HYST);
        double lowIn = sqr(128.0 - LOD_HYST);

        if (lod == LOD_HIGH && dist2 > highOut) lod = LOD_MED;
        else if (lod == LOD_MED && dist2 > medOut) lod = LOD_LOW;
        else if (lod == LOD_LOW && dist2 > lowOut) lod = LOD_ULTRA;
        else if (lod == LOD_ULTRA && dist2 < lowIn) lod = LOD_LOW;
        else if (lod == LOD_LOW && dist2 < medIn) lod = LOD_MED;
        else if (lod == LOD_MED && dist2 < highIn) lod = LOD_HIGH;

        bird.renderLod = lod;
        return lod;
    }

    private static double sqr(double v) {
        return v * v;
    }
}