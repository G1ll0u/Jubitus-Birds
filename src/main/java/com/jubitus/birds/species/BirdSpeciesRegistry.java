package com.jubitus.birds.species;

import com.jubitus.birds.environment.BirdEnvironment;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.common.BiomeDictionary;
import net.minecraftforge.common.BiomeManager;

import java.util.*;
import java.util.function.Predicate;

public class BirdSpeciesRegistry {

    private static final Map<String, BirdSpecies> BY_NAME = new LinkedHashMap<>();

    public static void clear() {
        BY_NAME.clear();
    }

    public static void register(BirdSpecies s) {
        BY_NAME.put(s.name.toLowerCase(Locale.ROOT), s);
    }

    public static Collection<BirdSpecies> all() {
        return BY_NAME.values();
    }


    private static boolean isBiomeAllowed(BirdSpecies s, Biome biome) {
        if (biome == null) return false;

        String biomeId = (biome.getRegistryName() != null) ? biome.getRegistryName().toString() : "";
        if (s.excludedBiomeIds.contains(biomeId)) return false;
        if (!s.biomeIds.isEmpty() && !s.biomeIds.contains(biomeId)) return false;

        SpeciesProfile.Biomes r = s.base().biomes;

        float temp = biome.getDefaultTemperature();
        if (r.temperatureRange != null && (temp < r.temperatureRange[0] || temp > r.temperatureRange[1])) return false;

        if (!s.tempCategories.isEmpty() && !s.tempCategories.contains(biome.getTempCategory())) return false;
        if (r.rain != null && r.rain != biome.canRain()) return false;
        if (r.snow != null && r.snow != biome.getEnableSnow()) return false;
        if (r.ocean != null && r.ocean != BiomeDictionary.hasType(biome, BiomeDictionary.Type.OCEAN)) return false;

        if (!s.biomeManagerTypes.isEmpty()) {
            boolean ok = false;
            for (BiomeManager.BiomeType t : s.biomeManagerTypes) {
                if (BiomeManager.getBiomes(t).stream().anyMatch(e -> e.biome == biome)) {
                    ok = true;
                    break;
                }
            }
            if (!ok) return false;
        }

        for (BiomeDictionary.Type t : s.excludedBiomeTypes) {
            if (BiomeDictionary.hasType(biome, t)) return false;
        }

        if (!s.biomeTypes.isEmpty()) {
            for (BiomeDictionary.Type t : s.biomeTypes) {
                if (BiomeDictionary.hasType(biome, t)) return true;
            }
            return false;
        }
        return true;
    }

    /**
     * Weighted pick among the species allowed in this biome. The environment multiplier scales each weight once;
     * when it lowers the total (rain, night) the missing share means "no bird this time", so it lowers the frequency.
     */
    public static BirdSpecies pick(World world, Biome biome, Random rng, boolean isDay, Predicate<BirdSpecies> available) {
        if (biome == null) return null;

        List<BirdSpecies> candidates = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        double base = 0.0;
        double total = 0.0;

        for (BirdSpecies s : BY_NAME.values()) {
            if (!s.enabled || !isBiomeAllowed(s, biome)) continue;
            double w = s.profile(isDay).spawning.weight;
            if (w <= 0) continue;
            base += w;
            if (!available.test(s)) continue;
            double effective = w * BirdEnvironment.spawnMultiplier(world, s, isDay);
            if (effective <= 0) continue;
            candidates.add(s);
            weights.add(effective);
            total += effective;
        }

        double roll = rng.nextDouble() * Math.max(base, total);
        for (int i = 0; i < candidates.size(); i++) {
            roll -= weights.get(i);
            if (roll < 0) return candidates.get(i);
        }
        return null;
    }
}
