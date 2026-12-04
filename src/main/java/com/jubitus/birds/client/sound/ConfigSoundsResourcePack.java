package com.jubitus.birds.client.sound;

import com.jubitus.birds.JubitusBirds;
import com.jubitus.jubitusbirds.Tags;
import net.minecraft.client.resources.IResourcePack;
import net.minecraft.client.resources.data.IMetadataSection;
import net.minecraft.client.resources.data.MetadataSerializer;
import net.minecraft.util.ResourceLocation;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Set;

public class ConfigSoundsResourcePack implements IResourcePack {

    private final Set<String> domains = Collections.singleton(Tags.MOD_ID);

    @Override
    public InputStream getInputStream(ResourceLocation location) throws IOException {
        // sounds.json
        if ("pack.mcmeta".equals(location.getPath())) {
            String mcmeta = "{ \"pack\": { \"pack_format\": 3, \"description\": \"JubitusBirds Config Sounds\" } }";
            return new ByteArrayInputStream(mcmeta.getBytes(StandardCharsets.UTF_8));
        }

        if ("sounds.json".equals(location.getPath())) {
            String json = BirdSoundSystem.buildSoundsJson();
            return new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8));
        }

        String p = location.getPath();

        Path file = BirdSoundSystem.fileForResource(p);
        if (file != null && Files.isRegularFile(file)) {
            // FileInputStream, not an NIO channel: the sound thread can be interrupted (ClosedByInterruptException)
            return new BufferedInputStream(new FileInputStream(file.toFile()));
        }
        if (p.endsWith(".ogg")) JubitusBirds.LOGGER.warn("[JubitusBirds] Sound file not found for {}", p);

        throw new FileNotFoundException(location.toString());
    }

    @Override
    public boolean resourceExists(ResourceLocation location) {
        if ("pack.mcmeta".equals(location.getPath())) return true;
        if ("sounds.json".equals(location.getPath())) return true;

        Path file = BirdSoundSystem.fileForResource(location.getPath());
        return file != null && Files.isRegularFile(file);
    }

    @Override
    public Set<String> getResourceDomains() {
        return domains;
    }

    @Override
    public <T extends IMetadataSection> T getPackMetadata(MetadataSerializer serializer, String metadataSectionName) {
        return null; // no pack.mcmeta needed for this use
    }

    @Override
    public BufferedImage getPackImage() {
        return null;
    }

    @Override
    public String getPackName() {
        return "JubitusBirds Config Sounds";
    }
}
