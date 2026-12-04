package com.jubitus.birds.environment;

import net.minecraft.util.math.MathHelper;

import com.jubitus.birds.species.BirdSpecies;
import com.jubitus.birds.species.SpeciesProfile;
import net.minecraft.world.World;

public final class BirdEnvironment {
    private BirdEnvironment() {
    }

    /**
     * Combined spawn multiplier: day/night + weather + time-of-day curve
     */
    public static double spawnMultiplier(World world, BirdSpecies species, boolean isDay) {
        if (world == null || species == null) return 1.0;

        SpeciesProfile p = species.profile(isDay);
        double mul = p.activity.spawn;
        if (isStorm(world)) mul *= p.weather.stormSpawn;
        else if (isRain(world)) mul *= p.weather.rainSpawn;

        // realism: dawn boost + noon dip
        mul *= timeSpawnCurve(world, isDay);

        return MathHelper.clamp(mul, 0.0, 8.0);
    }

    public static boolean isStorm(World world) {
        return world != null && world.isThundering();
    }

    public static boolean isRain(World world) {
        return world != null && world.isRaining();
    }

    private static double timeSpawnCurve(World world, boolean isDay) {
        long t = world.getWorldTime() % 24000L;

        // Dawn peaks around 0 and 24000
        double dawn = gaussian(t, 0.0, 900.0) + gaussian(t, 24000.0, 900.0);

        // Noon dip around 6000
        double noon = gaussian(t, 6000.0, 2200.0);

        double mul = 1.0 + 0.20 * dawn - 0.12 * noon;

        // slight general reduction at night (species can override via night.spawnMul)
        if (!isDay) mul *= 0.75;

        return MathHelper.clamp(mul, 0.0, 2.0);
    }


    private static double gaussian(double t, double center, double width) {
        double x = (t - center) / width;
        return Math.exp(-x * x);
    }

    /**
     * Combined sound multiplier: day/night + weather + time-of-day curve
     */
    public static double soundMultiplier(World world, BirdSpecies species, boolean isDay) {
        if (world == null || species == null) return 1.0;

        SpeciesProfile p = species.profile(isDay);
        double mul = p.activity.sound;
        if (isStorm(world)) mul *= p.weather.stormSound;
        else if (isRain(world)) mul *= p.weather.rainSound;

        // realism curve
        mul *= timeSoundCurve(world, isDay);

        return MathHelper.clamp(mul, 0.0, 8.0);
    }

    private static double timeSoundCurve(World world, boolean isDay) {
        long t = world.getWorldTime() % 24000L;

        double dawn = gaussian(t, 0.0, 1000.0) + gaussian(t, 24000.0, 1000.0);
        double noon = gaussian(t, 6000.0, 2400.0);

        double mul = 1.0 + 0.55 * dawn - 0.25 * noon;

        if (!isDay) mul *= 0.70;

        return MathHelper.clamp(mul, 0.0, 2.5);
    }
}
