package com.jubitus.birds.species;

import com.jubitus.birds.JubitusBirds;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.common.BiomeDictionary;
import net.minecraftforge.common.BiomeManager;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

/** Turns a species' biome names into the sets BirdSpeciesRegistry checks. */
final class BiomeRuleResolver {

    private BiomeRuleResolver() {
    }

    static void resolve(BirdSpecies s) {
        SpeciesProfile.Biomes b = s.base().biomes;

        BiomeNameResolver.ResolvedBiomeLists ids = BiomeNameResolver.resolveLists(b.names, b.excludeNames, s.name);
        s.biomeIds.addAll(ids.whitelistRegistryIds);
        s.excludedBiomeIds.addAll(ids.blacklistRegistryIds);

        parse(s, "temperatureCategories", b.temperatureCategories, s.tempCategories, Biome.TempCategory::valueOf);
        parse(s, "biomeManagerTypes", b.biomeManagerTypes, s.biomeManagerTypes, BiomeManager.BiomeType::valueOf);
        parse(s, "types", b.types, s.biomeTypes, BiomeDictionary.Type::getType);
        parse(s, "excludeTypes", b.excludeTypes, s.excludedBiomeTypes, BiomeDictionary.Type::getType);
    }

    private static <T> void parse(BirdSpecies s, String field, Collection<String> names, Set<T> out, Function<String, T> parser) {
        for (String n : names) {
            T t = null;
            try {
                if (n != null) t = parser.apply(n.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
            }
            if (t != null) out.add(t);
            else JubitusBirds.LOGGER.warn("[JubitusBirds] Species '{}' has unknown biomes.{} entry '{}'.", s.name, field, n);
        }
    }
}
