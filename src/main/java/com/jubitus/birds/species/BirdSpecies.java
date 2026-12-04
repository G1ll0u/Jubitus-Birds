package com.jubitus.birds.species;

import net.minecraft.util.ResourceLocation;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.common.BiomeDictionary;
import net.minecraftforge.common.BiomeManager;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** A loaded species: its day and night profiles, textures and resolved biome rules. */
public class BirdSpecies {

    public final String folderName;
    public final String soundKey;
    public final String name;
    public final boolean enabled;

    private final SpeciesProfile day;
    private final SpeciesProfile night;

    public final List<ResourceLocation> textures = new ArrayList<>();

    // Biome rules resolved by the loader
    public final Set<String> biomeIds = new HashSet<>();
    public final Set<String> excludedBiomeIds = new HashSet<>();
    public final Set<Biome.TempCategory> tempCategories = new HashSet<>();
    public final Set<BiomeManager.BiomeType> biomeManagerTypes = new HashSet<>();
    public final Set<BiomeDictionary.Type> biomeTypes = new HashSet<>();
    public final Set<BiomeDictionary.Type> excludedBiomeTypes = new HashSet<>();

    public BirdSpecies(String folderName, String soundKey, SpeciesProfile day, SpeciesProfile night) {
        this.folderName = folderName;
        this.soundKey = soundKey;
        this.name = day.name.trim().isEmpty() ? folderName : day.name.trim();
        this.enabled = day.enabled;
        this.day = day;
        this.night = night;
    }

    public SpeciesProfile profile(boolean isDay) {
        return isDay ? day : night;
    }

    /** For biomes and silhouette, which the day/night blocks cannot change. */
    public SpeciesProfile base() {
        return day;
    }

    /** Deterministic selection based on birdSeed */
    public ResourceLocation pickTexture(long birdSeed) {
        if (textures.isEmpty()) return null;
        Random r = new Random(birdSeed ^ 0xBEEFL);
        return textures.get(r.nextInt(textures.size()));
    }
}
