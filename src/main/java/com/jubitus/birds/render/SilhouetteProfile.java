package com.jubitus.birds.render;

/** The body read from a silhouette PNG, ring by ring from tail to head. */
public final class SilhouetteProfile {
    // t: 0 tail .. 1 head; v: texture V per ring; uMin/uMax/uC: texture U of the left, right and centre edges;
    // thickMul: 0..1 thickness multiplier
    public final float[] t, v, uMin, uMax, uC, thickMul;

    public SilhouetteProfile(float[] t, float[] v, float[] uMin, float[] uMax, float[] uC, float[] thickMul) {
        this.t = t;
        this.v = v;
        this.uMin = uMin;
        this.uMax = uMax;
        this.uC = uC;
        this.thickMul = thickMul;
    }

    public int count() {
        return t.length;
    }
}
