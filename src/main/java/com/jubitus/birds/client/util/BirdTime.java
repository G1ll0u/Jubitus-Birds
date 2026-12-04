package com.jubitus.birds.client.util;

import net.minecraft.world.World;

/** The one day/night answer for birds. World.isDaytime() is frozen on the client (skylight only computed at world load). */
public final class BirdTime {

    private BirdTime() {
    }

    /** Same threshold as vanilla isDaytime in clear weather; rain and storms are handled by the weather multipliers. */
    public static boolean isDay(World world) {
        float angle = world.getCelestialAngle(1.0F);
        float dark = 1.0F - (float) (Math.cos(angle * Math.PI * 2.0) * 2.0 + 0.5);
        dark = Math.max(0.0F, Math.min(1.0F, dark));
        return (int) (dark * 11.0F) < 4;
    }
}
