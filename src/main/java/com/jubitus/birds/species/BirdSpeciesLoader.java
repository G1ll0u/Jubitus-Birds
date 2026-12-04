package com.jubitus.birds.species;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.jubitus.birds.JubitusBirds;
import com.jubitus.birds.sound.BirdCallType;
import com.jubitus.birds.sound.BirdSoundSystem;
import com.jubitus.birds.render.BirdSilhouetteCache;
import com.jubitus.jubitusbirds.Tags;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.util.ResourceLocation;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public class BirdSpeciesLoader {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Pattern FLAT_ARRAY = Pattern.compile("\\[([^\\[\\]{}]*)\\]");

    public static void loadAllSpecies() {
        BirdSpeciesRegistry.clear();
        com.jubitus.birds.render.BirdSilhouetteCache.clear();
        com.jubitus.birds.render.BirdMeshStateCache.clear();

        BirdSoundSystem.clearAllSpeciesSounds(); // IMPORTANT: avoid stale keys after reload


        Path root = getRootConfigDir();
        if (!Files.exists(root)) {
            JubitusBirds.LOGGER.warn("[JubitusBirds] Species folder does not exist yet: {}", root.toAbsolutePath());
            return;
        }

        try (DirectoryStream<Path> ds = Files.newDirectoryStream(root)) {
            for (Path speciesDir : ds) {
                if (!Files.isDirectory(speciesDir)) continue;

                String folderName = speciesDir.getFileName().toString();

                Path props = speciesDir.resolve("properties.json");
                Path texDir = speciesDir.resolve("textures");

                if (!Files.exists(props)) {
                    JubitusBirds.LOGGER.warn("[JubitusBirds] Skipping {} (missing properties.json)", speciesDir.getFileName());
                    continue;
                }
                if (!Files.isDirectory(texDir)) {
                    JubitusBirds.LOGGER.warn("[JubitusBirds] Skipping {} (missing textures/ folder)", speciesDir.getFileName());
                    continue;
                }

                String soundKey = folderName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_\\-]", "_");
                BirdSpecies s = readSpecies(folderName, soundKey, props);
                if (s == null) continue;

                int texCount = loadTexturesForSpecies(s, texDir);
                if (texCount <= 0) {
                    JubitusBirds.LOGGER.warn("[JubitusBirds] Skipping {} (no valid PNGs in textures/)", s.name);
                    continue;
                }

                Map<String, Path> singleSounds = loadSoundsForPool(soundKey, "single", speciesDir.resolve("sounds_single"));
                Map<String, Path> flockSounds = loadSoundsForPool(soundKey, "flock", speciesDir.resolve("sounds_flock"));
                BirdSoundSystem.setSpeciesSounds(soundKey, BirdCallType.SINGLE, singleSounds);
                BirdSoundSystem.setSpeciesSounds(soundKey, BirdCallType.FLOCK, flockSounds);

                // sounds.json has one distance per event: the larger of day and night
                SpeciesProfile.Sound day = s.profile(true).sound;
                SpeciesProfile.Sound night = s.profile(false).sound;
                BirdSoundSystem.setAttenuationDistance(soundKey, BirdCallType.SINGLE, Math.max(day.single.maxDistance, night.single.maxDistance));
                BirdSoundSystem.setAttenuationDistance(soundKey, BirdCallType.FLOCK, Math.max(day.flock.maxDistance, night.flock.maxDistance));

                BiomeRuleResolver.resolve(s);
                BirdSpeciesRegistry.register(s);

                JubitusBirds.LOGGER.info("[JubitusBirds] Species '{}' soundKey='{}' singleSounds={} flockSounds={}",
                        s.name, s.soundKey, singleSounds.size(), flockSounds.size());

                JubitusBirds.LOGGER.info("[JubitusBirds] Loaded species '{}' with {} texture(s).", s.name, s.textures.size());
            }
        } catch (IOException e) {
            JubitusBirds.LOGGER.error("[JubitusBirds] Failed scanning species folder.", e);
        }

        if (BirdSpeciesRegistry.all().isEmpty()) {
            JubitusBirds.LOGGER.error("[JubitusBirds] No species loaded! Birds will not spawn.");
        }
    }

    /**
     * config/jubitusbirds/
     */
    public static Path getRootConfigDir() {
        // 1.12.2: config folder is relative to game dir
        File gameDir = Minecraft.getMinecraft().gameDir;
        return gameDir.toPath().resolve("config").resolve("jubitusbirds/species");
    }

    private static BirdSpecies readSpecies(String folderName, String soundKey, Path props) {
        JsonObject root;
        try {
            JsonElement el = new JsonParser().parse(new String(Files.readAllBytes(props), StandardCharsets.UTF_8));
            if (el == null || !el.isJsonObject()) {
                JubitusBirds.LOGGER.warn("[JubitusBirds] {} is not a JSON object, species skipped.", props);
                return null;
            }
            root = el.getAsJsonObject();
        } catch (JsonParseException | IOException e) {
            JubitusBirds.LOGGER.warn("[JubitusBirds] Cannot read {}, species skipped: {}", props, e.getMessage());
            return null;
        }

        if (SpeciesMigration.needsMigration(root)) {
            root = SpeciesMigration.toV2(root);
            try {
                Path backup = props.resolveSibling("properties.json.v1.bak");
                if (!Files.exists(backup)) Files.copy(props, backup);
                Files.write(props, toJsonText(root).getBytes(StandardCharsets.UTF_8));
                JubitusBirds.LOGGER.info("[JubitusBirds] Converted {} to format {} (old file kept as {}).",
                        props, SpeciesProfile.FORMAT_VERSION, backup.getFileName());
            } catch (IOException e) {
                JubitusBirds.LOGGER.warn("[JubitusBirds] Could not save converted {}: {}", props, e.getMessage());
            }
        }

        try {
            return new BirdSpecies(folderName, soundKey, profile(root, "day"), profile(root, "night"));
        } catch (RuntimeException e) {
            JubitusBirds.LOGGER.warn("[JubitusBirds] Wrong value type in {}, species skipped: {}", props, e.getMessage());
            return null;
        }
    }

    /** The base settings with the day or night block laid over them; that block cannot change biomes or silhouette. */
    private static SpeciesProfile profile(JsonObject root, String time) {
        JsonObject base = copy(root);
        base.remove("day");
        base.remove("night");
        JsonElement block = root.get(time);
        if (block != null && block.isJsonObject()) {
            JsonObject over = copy(block.getAsJsonObject());
            over.remove("biomes");
            over.remove("silhouette");
            mergeInto(base, over);
        }
        SpeciesProfile p = GSON.fromJson(base, SpeciesProfile.class);
        p.fix();
        return p;
    }

    /** Pretty JSON with short arrays such as [min, max] kept on one line. */
    public static String toJsonText(JsonObject root) {
        Matcher m = FLAT_ARRAY.matcher(GSON.toJson(root));
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String items = m.group(1).trim().replaceAll(",\\s+", ", ");
            m.appendReplacement(sb, Matcher.quoteReplacement("[" + items + "]"));
        }
        m.appendTail(sb);
        return sb.append('\n').toString();
    }

    /** Minecraft's Gson (2.8.0) has no public deepCopy. */
    private static JsonObject copy(JsonObject o) {
        return new JsonParser().parse(o.toString()).getAsJsonObject();
    }

    /** Lays override onto base, recursing into objects; arrays and values are replaced whole. */
    public static JsonObject mergeInto(JsonObject base, JsonObject override) {
        for (Map.Entry<String, JsonElement> e : override.entrySet()) {
            JsonElement v = e.getValue();
            JsonElement cur = base.get(e.getKey());
            if (v != null && v.isJsonObject() && cur != null && cur.isJsonObject()) {
                mergeInto(cur.getAsJsonObject(), v.getAsJsonObject());
            } else {
                base.add(e.getKey(), v);
            }
        }
        return base;
    }

    private static int loadTexturesForSpecies(BirdSpecies s, Path texDir) {
        int ok = 0;

        try {
            Files.list(texDir).forEach(p -> {
                String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                if (!n.endsWith(".png")) return;

                ResourceLocation rl = registerRuntimeTexture(s, p);
                if (rl != null) {
                    s.textures.add(rl);
                }
            });

            ok = s.textures.size();
        } catch (Exception e) {
            JubitusBirds.LOGGER.warn("[JubitusBirds] Error reading textures for {}: {}", s.name, texDir.toAbsolutePath(), e);
        }

        return ok;
    }

    private static Map<String, Path> loadSoundsForPool(String speciesKey, String poolName, Path soundDir) {
        Map<String, Path> out = new LinkedHashMap<>();
        if (!Files.isDirectory(soundDir)) return out;

        try (Stream<Path> files = Files.list(soundDir)) {
            files.sorted().forEach(p -> {
                String n = p.getFileName().toString();
                if (!n.toLowerCase(Locale.ROOT).endsWith(".ogg")) return;

                String codec = detectOggCodec(p);
                if (!"vorbis".equals(codec)) {
                    JubitusBirds.LOGGER.error("[JubitusBirds] Skipping {} sound for species='{}' file={} (codec={}). Minecraft 1.12 needs VORBIS.",
                            poolName, speciesKey, p.toAbsolutePath(), codec);
                    return;
                }

                // sounds.json names go through ResourceLocation, which lower-cases them
                String name = n.substring(0, n.length() - 4).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_\\-.]", "_");
                if (out.putIfAbsent(name, p) != null) {
                    JubitusBirds.LOGGER.warn("[JubitusBirds] Skipping {}: same name as {} once lower-cased.", p, out.get(name));
                }
            });
        } catch (IOException e) {
            JubitusBirds.LOGGER.warn("[JubitusBirds] Error reading {} sounds for speciesKey='{}' dir={} err={}",
                    poolName, speciesKey, soundDir.toAbsolutePath(), e.getMessage());
        }
        return out;
    }

    private static ResourceLocation registerRuntimeTexture(BirdSpecies s, Path pngPath) {
        try (InputStream in = Files.newInputStream(pngPath)) {

            // Use Minecraft's own PNG reader (more reliable than ImageIO in modded envs)
            BufferedImage img = TextureUtil.readBufferedImage(in);
            if (img == null) {
                JubitusBirds.LOGGER.warn("[JubitusBirds] '{}' is not a readable PNG (TextureUtil returned null).", pngPath.getFileName());
                return null;
            }

            DynamicTexture dyn = new DynamicTexture(img);

            String safeSpecies = s.name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_\\-]", "_");
            String safeFile = pngPath.getFileName().toString().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_\\-\\.]", "_");

            ResourceLocation rl = new ResourceLocation(Tags.MOD_ID, "jubitusbirds/" + safeSpecies + "/" + safeFile);
// Build silhouette profile + avg color once, using the BufferedImage we already have
            BirdSilhouetteCache.putBuilt(rl, s.base().silhouette, img);

            // This must run when the texture manager exists (we moved loadAllSpecies() to init)
            Minecraft.getMinecraft().getTextureManager().loadTexture(rl, dyn);
            return rl;

        } catch (Exception e) {
            // Log FULL stacktrace so we can see the real cause (NPE etc.)
            JubitusBirds.LOGGER.warn("[JubitusBirds] Failed loading texture: {}", pngPath.toAbsolutePath(), e);
            return null;
        }
    }

    private static String detectOggCodec(Path file) {
        try {
            if (!Files.isRegularFile(file)) return "not_a_file";
            long size = Files.size(file);
            if (size < 64) return "too_small";

            byte[] buf = new byte[4096];
            int n;
            try (InputStream in = new java.io.BufferedInputStream(new java.io.FileInputStream(file.toFile()))) {
                n = in.read(buf);
            }
            if (n <= 0) return "unreadable";

            // Ogg container magic
            if (!(buf[0] == 'O' && buf[1] == 'g' && buf[2] == 'g' && buf[3] == 'S')) {
                return "not_ogg_container";
            }

            String s = new String(buf, 0, n, java.nio.charset.StandardCharsets.ISO_8859_1);
            if (s.contains("vorbis")) return "vorbis";
            if (s.contains("OpusHead")) return "opus";
            if (s.contains("Speex")) return "speex";
            if (s.contains("FLAC")) return "flac_in_ogg";

            return "unknown_ogg_codec";

        } catch (Exception e) {
            return "error:" + e.getClass().getSimpleName();
        }
    }

}
