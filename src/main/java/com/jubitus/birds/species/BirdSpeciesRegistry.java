package com.jubitus.birds.species;

import com.jubitus.birds.environment.BirdEnvironment;
import com.jubitus.birds.spawn.BirdSpawnController;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.common.BiomeDictionary;
import net.minecraftforge.common.BiomeManager;

import java.util.*;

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

    public static BirdSpecies pickForBiomeWithContext(net.minecraft.world.World world,
                                                      Biome biome,
                                                      Random rng,
                                                      boolean isDay,
                                                      BirdSpawnController controller,
                                                      long nowTick) {
        if (biome == null) return null;

        java.util.List<BirdSpecies> allowed = new java.util.ArrayList<>();
        java.util.List<Double> weights = new java.util.ArrayList<>();
        double totalW = 0.0;

        for (BirdSpecies s : BY_NAME.values()) {
            if (s == null || !s.enabled) continue;
            if (!isBiomeAllowed(s, biome)) continue;

            double w = s.profile(isDay).spawning.weight;
            if (w <= 0) continue;

            // NEW: day/night + weather + time-of-day realism multiplier
            double envMul = BirdEnvironment.spawnMultiplier(world, s, isDay);
            w *= envMul;

            if (w <= 0.0001) continue;

            // NEW: density controller gating (cooldown + per-species cap + global budget)
            if (controller != null && !controller.canStartSpeciesSpawn(s, nowTick)) continue;

            allowed.add(s);
            weights.add(w);
            totalW += w;
        }

        if (allowed.isEmpty()) return null;

        double roll = rng.nextDouble() * totalW;
        for (int i = 0; i < allowed.size(); i++) {
            roll -= weights.get(i);
            if (roll <= 0) return allowed.get(i);
        }
        return allowed.get(allowed.size() - 1);
    }


}
