package com.jubitus.birds.species;

import com.jubitus.birds.JubitusBirds;
import com.jubitus.jubitusbirds.Tags;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

/**
 * Installs the bundled species into config/jubitusbirds/species. A missing folder is copied whole. An existing
 * properties.json the player never edited (it still equals a copy we shipped) is replaced by the new bundled one;
 * an edited one is left alone. Each install records the shipped file's hash in .bundled.sha256 for the next update.
 */
public final class DefaultSpeciesExtractor {

    private static final String SPECIES_PREFIX = "assets/" + Tags.MOD_ID + "/species/";
    private static final String RELEASED_LIST = "/assets/" + Tags.MOD_ID + "/released_species.txt";
    private static final String PROPS = "properties.json";
    private static final String HASH_FILE = ".bundled.sha256";

    private DefaultSpeciesExtractor() {
    }

    public static void extractMissingDefaults(FMLPreInitializationEvent event) {
        try {
            Path targetRoot = event.getModConfigurationDirectory().toPath().resolve("jubitusbirds").resolve("species");
            Files.createDirectories(targetRoot);

            Map<String, Map<String, byte[]>> bundled = readBundled(event.getSourceFile());
            Map<String, Set<String>> released = readReleasedHashes();

            for (Map.Entry<String, Map<String, byte[]>> e : bundled.entrySet()) {
                install(targetRoot.resolve(e.getKey()), e.getKey(), e.getValue(), released);
            }
        } catch (Exception e) {
            JubitusBirds.LOGGER.warn("[JubitusBirds] Failed installing bundled species.", e);
        }
    }

    private static void install(Path dir, String folder, Map<String, byte[]> files, Map<String, Set<String>> released) throws IOException {
        byte[] props = files.get(PROPS);
        if (props == null) return;
        String newHash = sha256(props);

        if (!Files.isDirectory(dir)) {
            for (Map.Entry<String, byte[]> f : files.entrySet()) {
                Path out = dir.resolve(f.getKey());
                Files.createDirectories(out.getParent());
                Files.write(out, f.getValue());
            }
            Files.write(dir.resolve(HASH_FILE), newHash.getBytes(StandardCharsets.UTF_8));
            JubitusBirds.LOGGER.info("[JubitusBirds] Installed bundled species '{}'.", folder);
            return;
        }

        Path propsFile = dir.resolve(PROPS);
        if (!Files.isRegularFile(propsFile)) return;
        String current = sha256(Files.readAllBytes(propsFile));
        if (current.equals(newHash)) return;

        Set<String> untouched = new HashSet<>(released.getOrDefault(folder, new HashSet<>()));
        Path hashFile = dir.resolve(HASH_FILE);
        if (Files.isRegularFile(hashFile)) untouched.add(new String(Files.readAllBytes(hashFile), StandardCharsets.UTF_8).trim());

        if (untouched.contains(current)) {
            Files.write(propsFile, props);
            Files.write(hashFile, newHash.getBytes(StandardCharsets.UTF_8));
            JubitusBirds.LOGGER.info("[JubitusBirds] Updated bundled species '{}' (it had not been edited).", folder);
        }
    }

    /** folder → (path inside the folder → bytes), from the jar or, in dev, the resources folder. */
    private static Map<String, Map<String, byte[]>> readBundled(File source) throws IOException {
        Map<String, Map<String, byte[]>> out = new TreeMap<>();
        if (source.isFile()) {
            try (JarFile jar = new JarFile(source)) {
                Enumeration<JarEntry> en = jar.entries();
                while (en.hasMoreElements()) {
                    JarEntry je = en.nextElement();
                    if (je.isDirectory() || !je.getName().startsWith(SPECIES_PREFIX)) continue;
                    try (InputStream in = jar.getInputStream(je)) {
                        put(out, je.getName().substring(SPECIES_PREFIX.length()), readAll(in));
                    }
                }
            }
        } else {
            Path root = findDevSpecies(source.toPath());
            if (root == null) {
                JubitusBirds.LOGGER.warn("[JubitusBirds] No bundled species found next to {}", source);
                return out;
            }
            try (Stream<Path> walk = Files.walk(root)) {
                for (Path p : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                    put(out, root.relativize(p).toString().replace(File.separatorChar, '/'), Files.readAllBytes(p));
                }
            }
        }
        return out;
    }

    private static void put(Map<String, Map<String, byte[]>> out, String rel, byte[] bytes) {
        int slash = rel.indexOf('/');
        if (slash <= 0) return;
        out.computeIfAbsent(rel.substring(0, slash), k -> new TreeMap<>()).put(rel.substring(slash + 1), bytes);
    }

    /** In dev the source is a classes folder; the resources sit in a sibling build folder. */
    private static Path findDevSpecies(Path from) {
        for (Path cur = from; cur != null; cur = cur.getParent()) {
            for (String sub : new String[]{"", "resources/main/", "build/resources/main/"}) {
                Path p = cur.resolve(sub + SPECIES_PREFIX);
                if (Files.isDirectory(p)) return p;
            }
        }
        return null;
    }

    private static Map<String, Set<String>> readReleasedHashes() throws IOException {
        Map<String, Set<String>> out = new TreeMap<>();
        try (InputStream in = DefaultSpeciesExtractor.class.getResourceAsStream(RELEASED_LIST)) {
            if (in == null) return out;
            for (String line : new String(readAll(in), StandardCharsets.UTF_8).split("\n")) {
                String[] parts = line.trim().split("\\s+");
                if (parts.length == 2 && !line.startsWith("#")) out.computeIfAbsent(parts[0], k -> new HashSet<>()).add(parts[1]);
            }
        }
        return out;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) > 0; ) buf.write(b, 0, n);
        return buf.toByteArray();
    }

    private static String sha256(byte[] data) {
        try {
            StringBuilder sb = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(data)) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
