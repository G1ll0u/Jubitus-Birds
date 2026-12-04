package com.jubitus.birds.species;

import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * One species at one time of day: properties.json (format 2) with its day or night block merged in.
 * File units are player units (seconds, blocks per second, degrees per second); the *Ticks / *PerTick
 * helpers are the only place they are converted. Ranges are [min, max] arrays.
 */
public class SpeciesProfile {

    public static final int FORMAT_VERSION = 2;
    private static final double TPS = 20.0;

    public int formatVersion = FORMAT_VERSION;
    public String name = "";
    public boolean enabled = true;

    public Activity activity = new Activity();
    public Spawning spawning = new Spawning();
    public Biomes biomes = new Biomes();
    public Flight flight = new Flight();
    public Modes modes = new Modes();
    public Flocking flocking = new Flocking();
    public Sound sound = new Sound();
    public Weather weather = new Weather();
    public Variation variation = new Variation();
    public Render render = new Render();
    public Silhouette silhouette = new Silhouette();

    /** Replaces missing blocks and out-of-range values; Gson leaves null where the JSON says null. */
    public void fix() {
        if (name == null) name = "";
        if (activity == null) activity = new Activity();
        if (spawning == null) spawning = new Spawning();
        if (biomes == null) biomes = new Biomes();
        if (flight == null) flight = new Flight();
        if (modes == null) modes = new Modes();
        if (flocking == null) flocking = new Flocking();
        if (sound == null) sound = new Sound();
        if (weather == null) weather = new Weather();
        if (variation == null) variation = new Variation();
        if (render == null) render = new Render();
        if (silhouette == null) silhouette = new Silhouette();

        activity.fix();
        spawning.fix();
        biomes.fix();
        flight.fix();
        modes.fix();
        flocking.fix();
        sound.fix();
        weather.fix();
        variation.fix();
        render.fix();
        silhouette.fix();
    }

    // ---- shared helpers ----

    static double num(double v, double lo, double hi, double def) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return def;
        return MathHelper.clamp(v, lo, hi);
    }

    /** A valid [min, max] inside [lo, hi]; falls back to the default when malformed. */
    static double[] range(double[] r, double lo, double hi, double[] def) {
        if (r == null || r.length != 2) return def.clone();
        double a = num(r[0], lo, hi, def[0]);
        double b = num(r[1], lo, hi, def[1]);
        return new double[]{Math.min(a, b), Math.max(a, b)};
    }

    static <T> List<T> list(List<T> l) {
        return (l != null) ? l : new ArrayList<>();
    }

    public static double pick(double[] r, Random rng) {
        return r[0] + (r[1] - r[0]) * rng.nextDouble();
    }

    public static int ticks(double seconds) {
        return (int) Math.round(seconds * TPS);
    }

    /** Random duration in ticks from a [min, max] range in seconds. */
    public static int pickTicks(double[] secondsRange, Random rng) {
        int a = ticks(secondsRange[0]);
        int b = ticks(secondsRange[1]);
        return a + rng.nextInt(Math.max(0, b - a) + 1);
    }

    // ---- blocks ----

    /** Multipliers for this time of day (0 = never spawns / silent). */
    public static class Activity {
        public double spawn = 1.0;
        public double sound = 1.0;

        void fix() {
            spawn = num(spawn, 0.0, 8.0, 1.0);
            sound = num(sound, 0.0, 8.0, 1.0);
        }
    }

    public static class Spawning {
        public double weight = 1.0;
        /** Most birds of this species around the player; 0 = only the global cap. */
        public int maxAround = 0;
        /** Seconds before this species can spawn again after a spawn. */
        public double cooldown = 0.0;
        public int singlesMax = 8;
        public double flockChance = 0.45;
        public double[] flockSize = {3, 10};
        public double bigFlockChance = 0.35;
        public double[] bigFlockSize = {15, 40};
        /** Absolute Y range of the spawn point. */
        public double[] heightRange = {0, 255};
        public boolean needsSky = false;

        void fix() {
            weight = num(weight, 0.0, 1000.0, 1.0);
            maxAround = MathHelper.clamp(maxAround, 0, 4096);
            cooldown = num(cooldown, 0.0, 3600.0, 0.0);
            singlesMax = MathHelper.clamp(singlesMax, 0, 256);
            flockChance = num(flockChance, 0.0, 1.0, 0.45);
            flockSize = range(flockSize, 1, 256, new double[]{3, 10});
            bigFlockChance = num(bigFlockChance, 0.0, 1.0, 0.35);
            bigFlockSize = range(bigFlockSize, 1, 256, new double[]{15, 40});
            heightRange = range(heightRange, 0, 255, new double[]{0, 255});
        }

        public int cooldownTicks() {
            return ticks(cooldown);
        }
    }

    /** Where the species may appear. Read from the base file only: day/night blocks cannot change it. */
    public static class Biomes {
        /** Biome registry ids ("minecraft:plains") or names; empty = everywhere. */
        public List<String> names = new ArrayList<>();
        public List<String> excludeNames = new ArrayList<>();
        /** Forge BiomeDictionary types (PLAINS, FOREST, ...): at least one must match. */
        public List<String> types = new ArrayList<>();
        public List<String> excludeTypes = new ArrayList<>();
        /** OCEAN, COLD, MEDIUM, WARM. */
        public List<String> temperatureCategories = new ArrayList<>();
        /** Forge BiomeManager lists: DESERT, WARM, COOL, ICY. */
        public List<String> biomeManagerTypes = new ArrayList<>();
        /** Biome base temperature [min, max]; null = any. */
        public double[] temperatureRange = null;
        /** null = either. */
        public Boolean rain = null;
        public Boolean snow = null;
        public Boolean ocean = null;

        void fix() {
            names = list(names);
            excludeNames = list(excludeNames);
            types = list(types);
            excludeTypes = list(excludeTypes);
            temperatureCategories = list(temperatureCategories);
            biomeManagerTypes = list(biomeManagerTypes);
            if (temperatureRange != null) temperatureRange = range(temperatureRange, -10, 10, new double[]{-10, 10});
        }
    }

    public static class Flight {
        /** Blocks per second. */
        public double[] speed = {7, 12};
        /** Degrees per second. */
        public double turnRate = 80.0;
        /** Random steering wobble. */
        public double wobble = 0.04;
        /** Blocks above the ground. */
        public double[] altitude = {24, 96};
        public double preferredAltitude = 48.0;
        /** How quickly the bird corrects its altitude. */
        public double altitudeResponse = 0.004;

        void fix() {
            speed = range(speed, 0.2, 100, new double[]{7, 12});
            turnRate = num(turnRate, 1.0, 3600.0, 80.0);
            wobble = num(wobble, 0.0, 2.0, 0.04);
            altitude = range(altitude, 0, 255, new double[]{24, 96});
            preferredAltitude = num(preferredAltitude, 0, 255, 48.0);
            altitudeResponse = num(altitudeResponse, 0.0, 1.0, 0.004);
        }

        public double minSpeedPerTick() {
            return speed[0] / TPS;
        }

        public double maxSpeedPerTick() {
            return speed[1] / TPS;
        }

        public double turnDegPerTick() {
            return turnRate / TPS;
        }
    }

    public static class Modes {
        public GlideMode glide = new GlideMode();
        public CircleMode circle = new CircleMode();
        public SoarMode soar = new SoarMode();
        public DiveMode dive = new DiveMode();

        void fix() {
            if (glide == null) glide = new GlideMode();
            if (circle == null) circle = new CircleMode();
            if (soar == null) soar = new SoarMode();
            if (dive == null) dive = new DiveMode();
            glide.fix(0.55, new double[]{3, 7});
            circle.fix(0.45, new double[]{4, 11});
            soar.fix(0.0, new double[]{5, 13});
            dive.fix(0.0, new double[]{2.5, 6});
        }
    }

    /** Subclasses need a no-argument constructor: Gson skips field defaults otherwise. */
    public static class Mode {
        public double weight;
        /** Seconds. */
        public double[] duration;

        Mode(double weight, double durMin, double durMax) {
            this.weight = weight;
            this.duration = new double[]{durMin, durMax};
        }

        void fix(double defWeight, double[] defDuration) {
            weight = num(weight, 0.0, 10.0, defWeight);
            duration = range(duration, 0.5, 600, defDuration);
        }
    }

    public static class GlideMode extends Mode {
        GlideMode() {
            super(0.55, 3, 7);
        }
    }

    public static class CircleMode extends Mode {
        /** Blocks. */
        public double[] radius = {16, 64};

        CircleMode() {
            super(0.45, 4, 11);
        }

        @Override
        void fix(double defWeight, double[] defDuration) {
            super.fix(defWeight, defDuration);
            radius = range(radius, 2, 512, new double[]{16, 64});
        }
    }

    /** Circling in a thermal while climbing. */
    public static class SoarMode extends Mode {
        public double[] radius = {22, 80};
        /** Extra climb, blocks per second. */
        public double climbRate = 0.5;
        public double speedMul = 0.85;

        SoarMode() {
            super(0.0, 5, 13);
        }

        @Override
        void fix(double defWeight, double[] defDuration) {
            super.fix(defWeight, defDuration);
            radius = range(radius, 4, 512, new double[]{22, 80});
            climbRate = num(climbRate, 0.0, 4.0, 0.5);
            speedMul = num(speedMul, 0.2, 2.5, 0.85);
        }

        public double climbPerTick() {
            return climbRate / TPS;
        }
    }

    /** Dive, then pull up. */
    public static class DiveMode extends Mode {
        /** Blocks per second. */
        public double diveRate = 1.4;
        public double pullUpRate = 1.8;
        public double speedMul = 1.25;
        /** Never dives lower than this many blocks above the ground. */
        public double minAltitude = 10.0;

        DiveMode() {
            super(0.0, 2.5, 6);
        }

        @Override
        void fix(double defWeight, double[] defDuration) {
            super.fix(defWeight, defDuration);
            diveRate = num(diveRate, 0.0, 6.0, 1.4);
            pullUpRate = num(pullUpRate, 0.0, 6.0, 1.8);
            speedMul = num(speedMul, 0.2, 3.0, 1.25);
            minAltitude = num(minAltitude, 0.0, 255.0, 10.0);
        }

        public double diveRatePerTick() {
            return diveRate / TPS;
        }

        public double pullUpRatePerTick() {
            return pullUpRate / TPS;
        }
    }

    public static class Flocking {
        public double neighborRadius = 48.0;
        public double separationRadius = 6.0;
        public double cohesion = 1.35;
        public double alignment = 1.05;
        public double separation = 0.65;
        public double maxForce = 0.10;

        void fix() {
            neighborRadius = num(neighborRadius, 8.0, 256.0, 48.0);
            separationRadius = num(separationRadius, 0.5, neighborRadius, 6.0);
            cohesion = num(cohesion, 0.0, 10.0, 1.35);
            alignment = num(alignment, 0.0, 10.0, 1.05);
            separation = num(separation, 0.0, 10.0, 0.65);
            maxForce = num(maxForce, 0.0, 2.0, 0.10);
        }
    }

    public static class Sound {
        public boolean enabled = true;
        public Call single = new Call();
        public Call flock = new Call();
        public AntiSpam antiSpam = new AntiSpam();

        void fix() {
            if (single == null) single = new Call();
            if (flock == null) flock = new Call();
            if (antiSpam == null) antiSpam = new AntiSpam();
            single.fix();
            flock.fix();
            antiSpam.fix();
        }
    }

    public static class Call {
        public double pitch = 1.0;
        public double volume = 1.0;
        /** Average seconds between two calls of one bird. */
        public double interval = 30.0;
        /** 0 = regular, 1 = very irregular. */
        public double randomness = 0.55;
        /** Blocks. */
        public double maxDistance = 128.0;
        /** ± fraction (0.05 = ±5 %). */
        public double pitchVariation = 0.05;

        void fix() {
            pitch = num(pitch, 0.5, 2.0, 1.0);
            volume = num(volume, 0.0, 4.0, 1.0);
            interval = num(interval, 1.0, 3600.0, 30.0);
            randomness = num(randomness, 0.0, 1.0, 0.55);
            maxDistance = num(maxDistance, 4.0, 1024.0, 128.0);
            pitchVariation = num(pitchVariation, 0.0, 0.5, 0.05);
        }

        public int intervalTicks() {
            return ticks(interval);
        }
    }

    /** At most maxCalls calls of this species within radius blocks per cooldown seconds; also one bird's minimum gap. */
    public static class AntiSpam {
        public int maxCalls = 2;
        public double radius = 48.0;
        public double cooldown = 4.0;

        void fix() {
            maxCalls = MathHelper.clamp(maxCalls, 0, 64);
            radius = num(radius, 0.0, 256.0, 48.0);
            cooldown = num(cooldown, 0.0, 60.0, 4.0);
        }

        public int cooldownTicks() {
            return ticks(cooldown);
        }
    }

    public static class Weather {
        public double rainSpawn = 0.55;
        public double stormSpawn = 0.15;
        public double rainSound = 0.75;
        public double stormSound = 0.25;

        void fix() {
            rainSpawn = num(rainSpawn, 0.0, 8.0, 0.55);
            stormSpawn = num(stormSpawn, 0.0, 8.0, 0.15);
            rainSound = num(rainSound, 0.0, 8.0, 0.75);
            stormSound = num(stormSound, 0.0, 8.0, 0.25);
        }
    }

    /** Per-bird ± fractions (0.05 = ±5 %). */
    public static class Variation {
        public double scale = 0.05;
        public double speed = 0.07;
        public double flapAmplitude = 0.20;
        public double flapRate = 0.15;
        public double callPitch = 0.04;

        void fix() {
            scale = num(scale, 0.0, 0.9, 0.05);
            speed = num(speed, 0.0, 0.9, 0.07);
            flapAmplitude = num(flapAmplitude, 0.0, 0.9, 0.20);
            flapRate = num(flapRate, 0.0, 0.9, 0.15);
            callPitch = num(callPitch, 0.0, 0.9, 0.04);
        }
    }

    public static class Render {
        public double scale = 0.45;
        /** Wing beat strength; 0 = no flapping. */
        public double flapAmplitude = 0.08;
        /** Wing beats per second. */
        public double flapRate = 1.11;

        void fix() {
            scale = num(scale, 0.01, 10.0, 0.45);
            flapAmplitude = num(flapAmplitude, 0.0, 1.0, 0.08);
            flapRate = num(flapRate, 0.0, 20.0, 1.11);
        }

        /** Radians per tick for the wing sine. */
        public double flapRadPerTick() {
            return flapRate * 2.0 * Math.PI / TPS;
        }
    }

    /** How the 3D body is lofted from the texture's alpha. */
    public static class Silhouette {
        public int alphaThreshold = 12;
        public int smoothRadius = 1;
        /** Higher = thinner wings. */
        public float densityPow = 1.8f;
        /** Higher = more taper at head and tail. */
        public float bellPow = 1.2f;
        public float thickGain = 0.48f;
        public float coreWidthFact = 0.4f;
        public float coreThickFact = 0.80f;
        public int ringCount = 7;

        public void fix() {
            alphaThreshold = MathHelper.clamp(alphaThreshold, 0, 250);
            smoothRadius = MathHelper.clamp(smoothRadius, 0, 6);
            ringCount = MathHelper.clamp(ringCount, 3, 64);
            densityPow = MathHelper.clamp(densityPow, 0.01f, 8.0f);
            bellPow = MathHelper.clamp(bellPow, 0.01f, 8.0f);
            thickGain = MathHelper.clamp(thickGain, 0.0f, 4.0f);
            coreWidthFact = MathHelper.clamp(coreWidthFact, 0.0f, 1.0f);
            coreThickFact = MathHelper.clamp(coreThickFact, 0.0f, 1.0f);
        }

        public Silhouette copy() {
            Silhouette c = new Silhouette();
            c.alphaThreshold = alphaThreshold;
            c.smoothRadius = smoothRadius;
            c.densityPow = densityPow;
            c.bellPow = bellPow;
            c.thickGain = thickGain;
            c.coreWidthFact = coreWidthFact;
            c.coreThickFact = coreThickFact;
            c.ringCount = ringCount;
            return c;
        }

        /** Cache key: same values = same mesh. */
        public int stableHash() {
            int h = 1;
            h = 31 * h + alphaThreshold;
            h = 31 * h + smoothRadius;
            h = 31 * h + ringCount;
            h = 31 * h + Float.floatToIntBits(densityPow);
            h = 31 * h + Float.floatToIntBits(bellPow);
            h = 31 * h + Float.floatToIntBits(thickGain);
            h = 31 * h + Float.floatToIntBits(coreWidthFact);
            h = 31 * h + Float.floatToIntBits(coreThickFact);
            return h;
        }
    }
}
