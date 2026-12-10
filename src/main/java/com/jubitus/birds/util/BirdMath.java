package com.jubitus.birds.util;

/** Small math the mod needs and MathHelper lacks. Clamping: MathHelper.clamp; grid cells: Math.floorDiv. */
public final class BirdMath {

    private BirdMath() {
    }

    public static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    public static double clamp01(double v) {
        return v < 0.0 ? 0.0 : (v > 1.0 ? 1.0 : v);
    }

    public static float clamp01(float v) {
        return v < 0.0F ? 0.0F : (v > 1.0F ? 1.0F : v);
    }
}
