package com.jubitus.birds.render;

import com.jubitus.birds.util.BirdMath;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import org.lwjgl.opengl.GL11;

/**
 * The bird body, for the game and the editor preview alike: the silhouette lofted into a closed hull (four faces per
 * ring, pointed caps), textured, plus an optional plain-coloured inner hull. Built once, replayed every frame.
 */
public final class BirdMesh {

    /** Wing half-span of the editor preview and of a bird at rest. */
    public static final double REST_HALF_WIDTH = 1.2;

    private static final double HALF_LENGTH = 0.7;
    private static final double BASE_THICKNESS = 0.22;
    private static final double CAP_OFFSET = 0.06;

    private final BufferBuilder.State outer;
    private final BufferBuilder.State core;

    BirdMesh(double halfW, SilhouetteProfile outer, SilhouetteProfile core, int coreRgb) {
        this.outer = build(DefaultVertexFormats.POSITION_TEX_NORMAL, outer, halfW, CAP_OFFSET, 0);
        this.core = core != null ? build(DefaultVertexFormats.POSITION_COLOR, core, halfW, CAP_OFFSET * 0.9, coreRgb) : null;
    }

    /**
     * Draws with the bound texture and the current colour. Leaves culling off, as entity rendering expects.
     * @param mirrored the projection flips the image (GUI), so the outward faces are the clockwise ones
     */
    public void draw(boolean withCore, boolean mirrored) {
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();

        if (withCore && core != null) {
            GlStateManager.disableCull();
            GlStateManager.disableTexture2D();
            buf.begin(GL11.GL_TRIANGLES, DefaultVertexFormats.POSITION_COLOR);
            buf.setVertexState(core);
            tess.draw();
            GlStateManager.enableTexture2D();
        }

        GlStateManager.enableCull();
        GlStateManager.cullFace(mirrored ? GlStateManager.CullFace.FRONT : GlStateManager.CullFace.BACK);
        buf.begin(GL11.GL_TRIANGLES, DefaultVertexFormats.POSITION_TEX_NORMAL);
        buf.setVertexState(outer);
        tess.draw();
        GlStateManager.cullFace(GlStateManager.CullFace.BACK);
        GlStateManager.disableCull();
    }

    private static BufferBuilder.State build(VertexFormat format, SilhouetteProfile p, double halfW, double capOffset, int rgb) {
        BufferBuilder buf = Tessellator.getInstance().getBuffer();
        buf.begin(GL11.GL_TRIANGLES, format);
        Emitter e = new Emitter(buf, format == DefaultVertexFormats.POSITION_TEX_NORMAL, rgb);

        // Outward faces are counter-clockwise; head at +z.
        for (int i = 0; i < p.count() - 1; i++) {
            double[][] a = ring(p, i, halfW);
            double[][] b = ring(p, i + 1, halfW);
            e.quad(a[L], b[L], b[T], a[T]);
            e.quad(a[T], b[T], b[R], a[R]);
            e.quad(a[R], b[R], b[B], a[B]);
            e.quad(a[B], b[B], b[L], a[L]);
        }

        double[][] head = ring(p, p.count() - 1, halfW);
        double[] tip = tipOf(head, capOffset);
        e.tri(head[R], head[T], tip);
        e.tri(head[B], head[R], tip);
        e.tri(head[L], head[B], tip);
        e.tri(head[T], head[L], tip);

        double[][] tail = ring(p, 0, halfW);
        double[] end = tipOf(tail, -capOffset);
        e.tri(tail[T], tail[R], end);
        e.tri(tail[L], tail[T], end);
        e.tri(tail[B], tail[L], end);
        e.tri(tail[R], tail[B], end);

        buf.finishDrawing();
        return buf.getVertexState();
    }

    private static final int L = 0, T = 1, R = 2, B = 3;

    /** The ring's four corners {x, y, z, u, v}: left, top, right, bottom. */
    private static double[][] ring(SilhouetteProfile p, int i, double halfW) {
        double z = BirdMath.lerp(-HALF_LENGTH, HALF_LENGTH, p.t[i]);
        double xL = (p.uMin[i] - 0.5) * 2.0 * halfW;
        double xR = (p.uMax[i] - 0.5) * 2.0 * halfW;
        double xC = (p.uC[i] - 0.5) * 2.0 * halfW;
        double th = BASE_THICKNESS * p.thickMul[i];
        double v = p.v[i];
        return new double[][]{
                {xL, 0, z, p.uMin[i], v},
                {xC, th, z, p.uC[i], v},
                {xR, 0, z, p.uMax[i], v},
                {xC, -th, z, p.uC[i], v}
        };
    }

    private static double[] tipOf(double[][] ring, double dz) {
        double[] top = ring[T];
        return new double[]{top[0], 0, top[2] + dz, top[3], top[4]};
    }

    private static final class Emitter {
        private final BufferBuilder buf;
        private final boolean textured;
        private final int r, g, b;

        Emitter(BufferBuilder buf, boolean textured, int rgb) {
            this.buf = buf;
            this.textured = textured;
            this.r = (rgb >> 16) & 255;
            this.g = (rgb >> 8) & 255;
            this.b = rgb & 255;
        }

        void quad(double[] p1, double[] p2, double[] p3, double[] p4) {
            tri(p1, p2, p3);
            tri(p1, p3, p4);
        }

        void tri(double[] p1, double[] p2, double[] p3) {
            if (!textured) {
                for (double[] p : new double[][]{p1, p2, p3}) buf.pos(p[0], p[1], p[2]).color(r, g, b, 255).endVertex();
                return;
            }
            // flat normal, for shader packs (vanilla draws birds unlit)
            double ax = p2[0] - p1[0], ay = p2[1] - p1[1], az = p2[2] - p1[2];
            double bx = p3[0] - p1[0], by = p3[1] - p1[1], bz = p3[2] - p1[2];
            double nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
            double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len > 1e-9) {
                nx /= len;
                ny /= len;
                nz /= len;
            } else {
                nx = 0;
                ny = 1;
                nz = 0;
            }
            for (double[] p : new double[][]{p1, p2, p3}) {
                buf.pos(p[0], p[1], p[2]).tex(p[3], p[4]).normal((float) nx, (float) ny, (float) nz).endVertex();
            }
        }
    }
}
