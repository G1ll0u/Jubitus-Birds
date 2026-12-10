package com.jubitus.birds.sound;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.jubitus.birds.JubitusBirds;
import com.jubitus.jubitusbirds.Tags;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IResourcePack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import net.minecraftforge.fml.common.Loader;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which call sounds exist: each species' single and flock pools, the real file behind each one, their hearing
 * distance, and the sounds.json that the injected resource pack serves for them.
 */
public final class BirdSoundRegistry {
    // sounds.json events are not Forge-registered: a SoundEvent with the right name is enough
    private static final Map<ResourceLocation, SoundEvent> EVENT_CACHE = new ConcurrentHashMap<>();

    private static final int DEFAULT_ATTENUATION_DISTANCE = 128;
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final boolean SOUND_PHYSICS_INSTALLED = Loader.isModLoaded("soundphysics");
    /** Species sound key -> its single and flock pools (sound names). */
    private static final Map<String, SpeciesPools> SPECIES_SOUNDS = new LinkedHashMap<>();
    private static final Map<String, Path> FILES_BY_RESOURCE = new ConcurrentHashMap<>();
    private static final Map<String, EnumMap<BirdCallType, Integer>> ATTENUATION_BY_SPECIES =
            new ConcurrentHashMap<>();

    private static IResourcePack installedPack = null;

    private BirdSoundRegistry() {
    }

    public static boolean isSoundPhysicsInstalled() {
        return SOUND_PHYSICS_INSTALLED;
    }

    public static SoundEvent getOrCreateEvent(ResourceLocation rl) {
        // In 1.12: events defined in sounds.json are NOT in SoundEvent.REGISTRY.
        // Creating a SoundEvent with the correct RL is enough for SoundHandler to resolve it.
        return EVENT_CACHE.computeIfAbsent(rl, SoundEvent::new);
    }

    /**
     * Call once during client init. Safe to call multiple times.
     */
    public static void installResourcePackOnce() {
        if (installedPack != null) return;

        installedPack = new ConfigSoundsResourcePack();
        injectPackIntoMinecraft(installedPack);

        // 🔥 IMPORTANT: make ResourceManager rebuild pack list so sounds.json is discovered
        Minecraft mc = Minecraft.getMinecraft();
        try {
            mc.refreshResources(); // heavy, but do it only once
        } catch (Exception e) {
            JubitusBirds.LOGGER.error("[JubitusBirds] refreshResources failed after pack install", e);
        }

        JubitusBirds.LOGGER.info("[JubitusBirds] Installed ConfigSoundsResourcePack for config-based .ogg sounds.");
    }

    /**
     * 1.12.2: Minecraft has a private List<IResourcePack> defaultResourcePacks.
     * We inject our pack via reflection.
     */
    @SuppressWarnings("unchecked")
    private static void injectPackIntoMinecraft(IResourcePack pack) {
        Minecraft mc = Minecraft.getMinecraft();

        Field f = null;
        try {
            // Dev name (MCP)
            f = Minecraft.class.getDeclaredField("defaultResourcePacks");
        } catch (NoSuchFieldException ignored) {
        }

        try {
            // Reobf/SRG name commonly used in 1.12.2
            if (f == null) f = Minecraft.class.getDeclaredField("field_110449_ao");
        } catch (NoSuchFieldException ignored) {
        }

        if (f == null) {
            JubitusBirds.LOGGER.error("[JubitusBirds] Could not find Minecraft.defaultResourcePacks field (dev or SRG). Sounds pack not installed.");
            return;
        }

        try {
            f.setAccessible(true);
            List<IResourcePack> list = (List<IResourcePack>) f.get(mc);

            if (!list.contains(pack)) {
                list.add(pack);
                JubitusBirds.LOGGER.info("[JubitusBirds] Injected ConfigSoundsResourcePack into defaultResourcePacks (size now {}).", list.size());
            }

        } catch (Throwable t) {
            JubitusBirds.LOGGER.error("[JubitusBirds] Failed to inject ConfigSoundsResourcePack. Sounds will not work.", t);
        }
    }

    /**
     * Called by BirdSpeciesLoader while loading species: sound name (lower case, as sounds.json and
     * ResourceLocation need it) -> the real file on disk, whatever its case.
     */
    public static void setSpeciesSounds(String soundKey, BirdCallType type, Map<String, Path> files) {
        String key = safe(soundKey);
        SpeciesPools pools = SPECIES_SOUNDS.computeIfAbsent(key, k -> new SpeciesPools());
        List<String> names = new ArrayList<>(files.keySet());
        if (type == BirdCallType.FLOCK) pools.flock = names;
        else pools.single = names;
        for (Map.Entry<String, Path> e : files.entrySet()) {
            FILES_BY_RESOURCE.put(resourcePath(key, type, e.getKey()), e.getValue());
        }
    }

    /** Path inside the jubitusbirds domain that SoundManager asks the resource pack for. */
    private static String resourcePath(String speciesKey, BirdCallType type, String soundName) {
        return "sounds/species/" + speciesKey + "/" + type.soundsSubdir + "/" + soundName + ".ogg";
    }

    /** The real .ogg file behind a requested resource path, or null. */
    public static Path fileForResource(String resourcePath) {
        return FILES_BY_RESOURCE.get(resourcePath);
    }

    private static String safe(String s) {
        if (s == null) return "unknown";
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_\\-]", "_");
    }

    /**
     * Clear all mapped sounds (called on reload before re-registering).
     */
    public static void clearAllSpeciesSounds() {
        SPECIES_SOUNDS.clear();
        FILES_BY_RESOURCE.clear();
    }

    /** The sounds.json served by the resource pack: one event per species and call type that has sounds. */
    public static String buildSoundsJson() {
        JsonObject root = new JsonObject();
        for (Map.Entry<String, SpeciesPools> e : SPECIES_SOUNDS.entrySet()) {
            addEvent(root, e.getKey(), BirdCallType.SINGLE, e.getValue().single);
            addEvent(root, e.getKey(), BirdCallType.FLOCK, e.getValue().flock);
        }
        return JSON.toJson(root);
    }

    private static void addEvent(JsonObject root, String speciesKey, BirdCallType type, List<String> sounds) {
        if (sounds.isEmpty()) return;
        JsonArray list = new JsonArray();
        for (String name : sounds) {
            JsonObject sound = new JsonObject();
            sound.addProperty("name", Tags.MOD_ID + ":species/" + speciesKey + "/" + type.soundsSubdir + "/" + name);
            sound.addProperty("attenuation_distance", getAttenuationDistance(speciesKey, type));
            list.add(sound);
        }
        JsonObject event = new JsonObject();
        event.addProperty("category", "ambient");
        event.add("sounds", list);
        root.add("species." + speciesKey + "." + type.eventSuffix, event);
    }

    private static int getAttenuationDistance(String speciesKey, BirdCallType type) {
        EnumMap<BirdCallType, Integer> m = ATTENUATION_BY_SPECIES.get(speciesKey);
        Integer v = (m != null) ? m.get(type) : null;
        return (v != null) ? v : DEFAULT_ATTENUATION_DISTANCE;
    }

    /**
     * Do we have any sounds for this species + type?
     */
    public static boolean hasSounds(String soundKey, BirdCallType type) {
        SpeciesPools pools = SPECIES_SOUNDS.get(safe(soundKey));
        if (pools == null) return false;

        List<String> l = (type == BirdCallType.FLOCK) ? pools.flock : pools.single;
        return l != null && !l.isEmpty();
    }

    /**
     * ResourceLocation for the call event for a species + type.
     */
    public static ResourceLocation getCallEvent(String soundKey, BirdCallType type) {
        return new ResourceLocation(Tags.MOD_ID, "species." + safe(soundKey) + "." + type.eventSuffix);
    }

    /**
     * Debug: keys loaded.
     */
    public static java.util.Set<String> getAllSpeciesKeys() {
        return new java.util.LinkedHashSet<>(SPECIES_SOUNDS.keySet());
    }

    public static void setAttenuationDistance(String soundKey, BirdCallType type, double dist) {
        String key = safe(soundKey);
        int d = (int) Math.round(Math.max(4.0, Math.min(1024.0, dist)));
        ATTENUATION_BY_SPECIES
                .computeIfAbsent(key, k -> new EnumMap<>(BirdCallType.class))
                .put(type, d);
    }

    public static void reloadSoundsOnly() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.getSoundHandler() == null || mc.getResourceManager() == null) return;

        // This reloads ONLY the sound registry from the current resource packs (including your injected one).
        mc.getSoundHandler().onResourceManagerReload(mc.getResourceManager());

        JubitusBirds.LOGGER.info("[JubitusBirds] Reloaded sound system only (no full resource refresh).");
    }

    private static class SpeciesPools {
        List<String> single = Collections.emptyList();
        List<String> flock = Collections.emptyList();
    }
}
