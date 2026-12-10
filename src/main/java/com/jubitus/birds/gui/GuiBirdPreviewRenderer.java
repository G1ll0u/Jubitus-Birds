package com.jubitus.birds.gui;

import com.jubitus.birds.render.BirdMesh;
import com.jubitus.birds.render.BirdSilhouetteCache;
import com.jubitus.birds.species.SpeciesProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;

/** Draws a species turning on itself in a GUI, with the game's own mesh. */
public final class GuiBirdPreviewRenderer {

    private static final int REST_WIDTH_BIN = (int) Math.round(BirdMesh.REST_HALF_WIDTH * 20.0);

    private GuiBirdPreviewRenderer() {
    }

    /** All state changes go through GlStateManager, so its cache stays in step with OpenGL. */
    public static boolean drawSilhouetteTurntable(ResourceLocation tex,
                                                  SpeciesProfile.Silhouette sil,
                                                  int centerX, int centerY,
                                                  int sizePx,
                                                  float yawDeg) {
        if (tex == null) return false;
        SpeciesProfile.Silhouette fixed = sil != null ? sil.copy() : new SpeciesProfile.Silhouette();
        fixed.fix();

        BirdSilhouetteCache.Shape shape = BirdSilhouetteCache.getOrBuild(tex, fixed);
        if (shape == null || shape.outer == null) return false;

        GlStateManager.pushMatrix();
        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.disableLighting();
        GlStateManager.color(1f, 1f, 1f, 1f);
        Minecraft.getMinecraft().getTextureManager().bindTexture(tex);

        GlStateManager.translate((float) centerX, (float) centerY, 250.0F);
        float s = sizePx / 2.0F;
        GlStateManager.scale(s, s, s);
        GlStateManager.rotate(25.0F, 1.0F, 0.0F, 0.0F);
        GlStateManager.rotate(yawDeg, 0.0F, 1.0F, 0.0F);

        // the GUI projection flips the y axis
        shape.mesh(0, REST_WIDTH_BIN, true).draw(true, true);

        GlStateManager.popMatrix();
        return true;
    }
}
