package com.jubitus.birds.gui;


import com.google.gson.*;
import com.jubitus.birds.spawn.BirdManager;
import com.jubitus.birds.sound.BirdSoundSystem;
import com.jubitus.birds.species.BirdSpecies;
import com.jubitus.birds.species.SpeciesProfile;
import com.jubitus.birds.species.BirdSpeciesLoader;
import com.jubitus.birds.species.BirdSpeciesRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.text.TextComponentString;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.*;

public class GuiSpeciesEditorScreen extends GuiScreen {

    // ---------------------------------------------------
// Tooltips (hover descriptions for entries)
// ---------------------------------------------------
    private static final Map<String, String[]> ENTRY_TOOLTIPS = new HashMap<>();
    // ----- tweakables -----
    private static final int PAD = 10;
    private static final int TITLE_H = 24;
    private static final int BTN_H = 24;
    private static final int LIST_ROW_H = 22;
    private static final int PANEL_W_MIN = 170;
    private static final int PANEL_W_MAX = 260;
    private static final int PREVIEW_H = 200; // right panel height
    private static final int PREVIEW_TEX_SIZE = 120;
    private final GuiScreen parent;
    private final String speciesFolder;
    private final List<JsonEntry> entries = new ArrayList<>();
    // re-layout guard
    private final int lastW = -1;
    private final int lastH = -1;
    // Keep last silhouette settings that successfully built a preview
    private SpeciesProfile.Silhouette lastGoodPreviewSil = new SpeciesProfile.Silhouette();
    private boolean previewDirty = false;
    private long previewRebuildAtMs = 0L;
    // optional: keep last good json snapshot so preview never “dies”
    private JsonObject lastGoodPreviewJson = null;
    private BirdSpecies species;
    private JsonObject rootJson;
    private EntrySlotList entryList;
    private GuiButton btnSave;
    private GuiButton btnCancel;
    private GuiButton btnReloadFromDisk;
    private int previewX, previewY, previewW, previewH;
    private int lastPreviewSilHash = Integer.MIN_VALUE;
    private SpeciesProfile.Silhouette previewSil = new SpeciesProfile.Silhouette();


    public GuiSpeciesEditorScreen(GuiScreen parent, BirdSpecies species) {
        this.parent = parent;
        this.species = species;
        this.speciesFolder = (species != null) ? species.folderName : "unknown";
    }


    private static void putTip(String key, String... lines) {
        ENTRY_TOOLTIPS.put(key, lines);
    }

    private static void initTooltipsOnce() {
        if (!ENTRY_TOOLTIPS.isEmpty()) return;

        putTip("formatVersion", "File format version. Do not change.");
        putTip("name", "Display name of the species.");
        putTip("enabled", "If false, this species never appears.");

        putTip("activity.spawn", "How much this species appears at this time of day.", "0 = never, 1 = normal.");
        putTip("activity.sound", "How much this species calls at this time of day.", "0 = silent, 1 = normal.");

        putTip("spawning.weight", "Chance of being picked among the species allowed here.", "Higher = more common.");
        putTip("spawning.maxAround", "Most birds of this species around you at once.", "0 = no limit of its own.");
        putTip("spawning.cooldown", "Seconds before this species can appear again.");
        putTip("spawning.singlesMax", "Most lone birds per spawn.");
        putTip("spawning.flockChance", "Chance that a spawn is a flock instead of lone birds.", "0 = never, 1 = always.");
        putTip("spawning.flockSize", "Flock size [min, max].");
        putTip("spawning.bigFlockChance", "Chance that a flock is a big one.");
        putTip("spawning.bigFlockSize", "Big flock size [min, max].");
        putTip("spawning.heightRange", "World height where birds may appear [min, max].");
        putTip("spawning.needsSky", "If true, only appears where the sky is visible.");

        putTip("biomes.names", "Only in these biomes (ids like minecraft:plains, or names).", "Empty = everywhere.");
        putTip("biomes.excludeNames", "Never in these biomes. Wins over the list above.");
        putTip("biomes.types", "Biome types (PLAINS, FOREST, OCEAN...): at least one must match.");
        putTip("biomes.excludeTypes", "Never in biomes of these types.");
        putTip("biomes.temperatureCategories", "OCEAN, COLD, MEDIUM, WARM. Empty = any.");
        putTip("biomes.biomeManagerTypes", "DESERT, WARM, COOL, ICY. Empty = any.");

        putTip("flight.speed", "Flight speed in blocks per second [min, max].");
        putTip("flight.turnRate", "How fast the bird can turn, in degrees per second.");
        putTip("flight.wobble", "Random wandering in its path. Higher = more erratic.");
        putTip("flight.altitude", "Height above the ground in blocks [min, max].");
        putTip("flight.preferredAltitude", "Usual cruising height above the ground.");
        putTip("flight.altitudeResponse", "How quickly it returns to its height. Small = gentle.");

        putTip("modes.glide.weight", "How often the bird glides in a straight line.");
        putTip("modes.glide.duration", "Seconds spent gliding [min, max].");
        putTip("modes.circle.weight", "How often the bird circles.");
        putTip("modes.circle.duration", "Seconds spent circling [min, max].");
        putTip("modes.circle.radius", "Circle radius in blocks [min, max].");
        putTip("modes.soar.weight", "How often the bird climbs in circles on a thermal. 0 = never.");
        putTip("modes.soar.duration", "Seconds spent soaring [min, max].");
        putTip("modes.soar.radius", "Soaring circle radius in blocks [min, max].");
        putTip("modes.soar.climbRate", "Extra climb while soaring, blocks per second.");
        putTip("modes.soar.speedMul", "Speed while soaring (1 = normal).");
        putTip("modes.dive.weight", "How often the bird dives then pulls up. 0 = never.");
        putTip("modes.dive.duration", "Seconds a dive lasts [min, max].");
        putTip("modes.dive.diveRate", "Dropping speed, blocks per second.");
        putTip("modes.dive.pullUpRate", "Climbing speed after the dive, blocks per second.");
        putTip("modes.dive.speedMul", "Speed while diving (1 = normal).");
        putTip("modes.dive.minAltitude", "Never dives lower than this above the ground.");

        putTip("flocking.neighborRadius", "How far a bird looks for flock mates.");
        putTip("flocking.separationRadius", "Distance it keeps from its neighbours.");
        putTip("flocking.cohesion", "Pull towards the flock centre.");
        putTip("flocking.alignment", "Urge to fly the same way as the flock.");
        putTip("flocking.separation", "Push away from neighbours that are too close.");
        putTip("flocking.maxForce", "How hard these urges can steer the bird.");

        putTip("sound.enabled", "If false, this species never calls.");
        for (String type : new String[]{"single", "flock"}) {
            String who = type.equals("single") ? "lone bird" : "flock";
            putTip("sound." + type + ".pitch", "Pitch of " + who + " calls (1 = normal).");
            putTip("sound." + type + ".volume", "Volume of " + who + " calls (1 = normal).");
            putTip("sound." + type + ".interval", "Average seconds between two calls of a " + who + ".");
            putTip("sound." + type + ".randomness", "0 = regular calls, 1 = very irregular.");
            putTip("sound." + type + ".maxDistance", "Farthest distance (blocks) the call is heard.");
            putTip("sound." + type + ".pitchVariation", "Random pitch change per call (0.05 = 5 %).");
        }
        putTip("sound.antiSpam.maxCalls", "Most calls of this species nearby within the cooldown.");
        putTip("sound.antiSpam.radius", "Blocks counted as nearby.");
        putTip("sound.antiSpam.cooldown", "Seconds; also the shortest gap between two calls of one bird.");

        putTip("weather.rainSpawn", "How much it appears in rain (1 = as usual).");
        putTip("weather.stormSpawn", "How much it appears in a thunderstorm.");
        putTip("weather.rainSound", "How much it calls in rain.");
        putTip("weather.stormSound", "How much it calls in a thunderstorm.");

        putTip("variation.scale", "Size difference between birds (0.05 = 5 %).");
        putTip("variation.speed", "Speed difference between birds.");
        putTip("variation.flapAmplitude", "Wing beat strength difference between birds.");
        putTip("variation.flapRate", "Wing beat speed difference between birds.");
        putTip("variation.callPitch", "Voice pitch difference between birds.");

        putTip("render.scale", "Size of the bird.");
        putTip("render.flapAmplitude", "Wing beat strength. 0 = no flapping.");
        putTip("render.flapRate", "Wing beats per second.");

        putTip("silhouette.alphaThreshold", "Pixels at least this opaque count as body.");
        putTip("silhouette.smoothRadius", "Outline smoothing. Higher = smoother, less detail.");
        putTip("silhouette.densityPow", "Higher = thinner wings.");
        putTip("silhouette.bellPow", "Higher = fatter middle, thinner head and tail.");
        putTip("silhouette.thickGain", "Overall body thickness.");
        putTip("silhouette.coreWidthFact", "Width of the inner core compared to the outline (0 to 1).");
        putTip("silhouette.coreThickFact", "Thickness of the inner core (0 to 1).");
        putTip("silhouette.ringCount", "Model detail. Higher = rounder but slower.");
    }

    private static void setJsonValue(JsonObject root, String dottedPath, JsonElement value) {
        String[] parts = dottedPath.split("\\.");
        JsonObject cur = root;

        for (int i = 0; i < parts.length - 1; i++) {
            String k = parts[i];
            JsonElement next = cur.get(k);
            if (next == null || !next.isJsonObject()) {
                JsonObject created = new JsonObject();
                cur.add(k, created);
                cur = created;
            } else {
                cur = next.getAsJsonObject();
            }
        }

        cur.add(parts[parts.length - 1], value);
    }

    private static JsonObject deepCopyJson(JsonObject src) {
        if (src == null) return new JsonObject();
        return new JsonParser().parse(src.toString()).getAsJsonObject();
    }

    /**
     * returns null if not parseable (but partial typing is handled separately)
     */
    private static Double tryParseDoubleStrict(String s) {
        if (s == null) return null;
        s = s.trim();
        if (s.isEmpty()) return null;
        try {
            return Double.parseDouble(s);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Supports:
     * - direct keys like "spawnWeight"
     * - day/night override paths like "day.spawnWeight" / "night.spawnWeight"
     */
    private java.util.List<String> tooltipForPath(String path) {
        if (path == null) return null;

        initTooltipsOnce();

        String prefix = null;
        String key = path;

        if (path.startsWith("day.")) {
            prefix = "Day override:";
            key = path.substring("day.".length());
        } else if (path.startsWith("night.")) {
            prefix = "Night override:";
            key = path.substring("night.".length());
        }

        String[] base = ENTRY_TOOLTIPS.get(key);
        if (base == null) return null;

        java.util.ArrayList<String> lines = new java.util.ArrayList<>();
        if (prefix != null) {
            lines.add(prefix + " only applies during that time.");
            lines.addAll(Arrays.asList(base));
        } else {
            lines.addAll(Arrays.asList(base));
        }
        return lines;
    }

    private void drawEntryTooltips(int mouseX, int mouseY) {
        if (entries == null || entries.isEmpty()) return;

        // Find first hovered entry and draw tooltip
        for (JsonEntry e : entries) {
            if (e == null) continue;
            if (e.kind == JsonEntry.Kind.HEADER) continue;

            if (e.isMouseOver(mouseX, mouseY)) {
                java.util.List<String> tip = tooltipForPath(e.path);
                if (tip != null && !tip.isEmpty()) {
                    this.drawHoveringText(tip, mouseX, mouseY);
                }
                return; // only show one tooltip at a time
            }
        }
    }

    private Path propertiesPath() {
        return BirdSpeciesLoader.getRootConfigDir()
                .resolve(species.folderName)
                .resolve("properties.json");
    }

    private void loadJsonFromDisk() {
        Path p = propertiesPath();
        try {
            String raw = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
            JsonElement el = new JsonParser().parse(raw);
            if (el != null && el.isJsonObject()) {
                rootJson = el.getAsJsonObject();
            } else {
                rootJson = new JsonObject();
            }
        } catch (Exception e) {
            rootJson = new JsonObject();
            Minecraft.getMinecraft().player.sendMessage(new TextComponentString("§c[JubitusBirds] Failed reading: " + p));
        }
    }

    private void buildEntriesFromJson() {
        entries.clear();

        // 1) schema defines ALL possible fields
        JsonObject schema = buildDefaultSchemaJson();

        // 2) merge actual json into schema (actual values win)
        JsonObject merged = BirdSpeciesLoader.mergeInto(schema, rootJson);

        // 3) keep merged as the editable base
        rootJson = merged;

        // 4) flatten merged so even missing sections appear (day/night will exist)
        flatten("", rootJson);
    }

    private void flatten(String path, JsonObject obj) {
        for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            String key = e.getKey();
            JsonElement val = e.getValue();
            String p = path.isEmpty() ? key : (path + "." + key);

            if (val == null || val.isJsonNull()) {
                JsonEntry je = JsonEntry.forString(p, "");
                je.wasNull = true;
                entries.add(je);
                continue;
            }


            if (val.isJsonObject()) {
                // add a header row (non-editable) for readability
                entries.add(JsonEntry.header(p));
                flatten(p, val.getAsJsonObject());
                continue;
            }

            if (val.isJsonArray()) {
                entries.add(JsonEntry.forArray(p, val.getAsJsonArray()));
                continue;
            }

            if (val.isJsonPrimitive()) {
                JsonPrimitive prim = val.getAsJsonPrimitive();
                if (prim.isBoolean()) {
                    entries.add(JsonEntry.forBoolean(p, prim.getAsBoolean()));
                } else if (prim.isNumber()) {
                    // store as string; we’ll parse on save
                    entries.add(JsonEntry.forNumber(p, prim.getAsNumber().toString()));
                } else {
                    entries.add(JsonEntry.forString(p, prim.getAsString()));
                }
            }
        }
    }

    private void applyEntriesToJson() {
        for (JsonEntry en : entries) {
            if (en.kind == JsonEntry.Kind.HEADER) continue;

            String p = en.path;
            if (p == null || p.trim().isEmpty()) continue;

            setJsonValue(rootJson, p, en.toJsonElement());
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        com.jubitus.birds.gui.GuiGlStateReset.reset();
        this.drawDefaultBackground();


        // title + UI
        String title = "Edit Species: " + (species.name != null ? species.name : species.folderName);
        this.drawString(this.fontRenderer, title, 10, 10, 0xFFFFFF);

        if (entryList != null) entryList.drawScreen(mouseX, mouseY, partialTicks);

        // ✅ if enough time passed since last typing, attempt preview rebuild safely
        if (previewDirty && Minecraft.getSystemTime() >= previewRebuildAtMs) {
            previewDirty = false;
            rebuildPreviewSafely();
        }

        drawPreviewBox(partialTicks);

        super.drawScreen(mouseX, mouseY, partialTicks);

        for (JsonEntry e : entries) {
            if (e != null) e.drawTextField();
        }

        drawEntryTooltips(mouseX, mouseY);
        com.jubitus.birds.gui.GuiGlStateReset.reset();
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        // let textfields eat input first
        for (JsonEntry e : entries) {
            if (e != null && e.keyTyped(typedChar, keyCode)) {
                // ✅ schedule preview rebuild (debounce)
                previewDirty = true;
                previewRebuildAtMs = Minecraft.getSystemTime() + 150L; // 150ms after last input
                return;
            }
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);


        for (JsonEntry e : entries) {
            if (e != null) e.mouseClicked(mouseX, mouseY, mouseButton);
        }
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        super.mouseReleased(mouseX, mouseY, state);
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button.id == 2) {
            this.mc.displayGuiScreen(parent);
            return;
        }

        if (button.id == 3) {
            BirdSpeciesLoader.loadAllSpecies();
            refreshSpeciesFromRegistry();
            this.initGui();
            return;
        }

        if (button.id == 1) {
            applyEntriesToJson();

            try {
                Gson g = new GsonBuilder().setPrettyPrinting().create();
                String out = g.toJson(rootJson);
                Files.write(propertiesPath(), out.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);

                BirdSpeciesLoader.loadAllSpecies();
                refreshSpeciesFromRegistry();

                BirdSoundSystem.reloadSoundsOnly();
                if (BirdManager.INSTANCE != null) BirdManager.INSTANCE.clearAllBirds();

                if (mc.player != null) {
                    mc.player.sendMessage(new TextComponentString("§a[JubitusBirds] Saved + reloaded " + species.folderName));
                }

                this.mc.displayGuiScreen(parent);

            } catch (Exception ex) {
                if (mc.player != null) {
                    mc.player.sendMessage(new TextComponentString("§c[JubitusBirds] Save failed: " + ex.getMessage()));
                }
            }
        }
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        this.entries.clear();

        int panelW = MathHelper.clamp(this.width / 4, PANEL_W_MIN, PANEL_W_MAX);

        int top = TITLE_H;
        int bottom = this.height - BTN_H - 4;

        int listLeft = PAD;
        int listRight = this.width - panelW - PAD;
        int listW = Math.max(60, listRight - listLeft);

        // right preview panel
        this.previewX = this.width - panelW + PAD;
        this.previewY = TITLE_H;
        this.previewW = panelW - PAD * 2;
        this.previewH = PREVIEW_H;

        // Buttons
        int panelX = this.width - panelW;
        int btnY = this.height - BTN_H;

// spacing between buttons
        int gap = 4;

// button widths
        int wSave = 55;
        int wCancel = 60;
        int wReload = 55;

// total width of the 3-button group
        int totalW = wSave + gap + wCancel + gap + wReload;

// right-aligned, but never starts left of PAD
        int x0 = Math.max(PAD, this.width - PAD - totalW);

        btnSave = new GuiButton(1, x0, btnY, wSave, 20, "Save");
        btnCancel = new GuiButton(2, x0 + wSave + gap, btnY, wCancel, 20, "Cancel");
        btnReloadFromDisk = new GuiButton(3, x0 + wSave + gap + wCancel + gap, btnY, wReload, 20, "Reload");

        this.buttonList.add(btnSave);
        this.buttonList.add(btnCancel);
        this.buttonList.add(btnReloadFromDisk);

        // Load + build
        loadJsonFromDisk();
        buildEntriesFromJson();

        // IMPORTANT: pass screen size + listLeft/listW so GuiSlot aligns correctly
        this.entryList = new EntrySlotList(
                this.mc,
                this.width, this.height,
                top, bottom,
                LIST_ROW_H, // or 22
                listLeft, listW,
                entries
        );
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        if (entryList != null) entryList.handleMouseInput();
    }

    @Override
    public void onGuiClosed() {
        super.onGuiClosed();
    }

    @Override
    public void onResize(Minecraft mcIn, int w, int h) {
        super.onResize(mcIn, w, h);
        this.initGui(); // ✅ only rebuild layout when MC tells us the window resized
    }

    private void rebuildPreviewSafely() {
        // 1) GUI -> JSON
        applyEntriesToJson();

        // 2) Validate number fields BEFORE doing expensive silhouette rebuild
        //    If any number field currently has invalid text (not even partial), skip rebuild.
        for (JsonEntry e : entries) {
            if (e == null) continue;
            if (e.kind != JsonEntry.Kind.NUMBER) continue;
            if (e.tf == null) continue;

            String t = e.tf.getText();
            if (!isPartialNumberText(t)) {
                // keep last good preview; do not rebuild
                return;
            }
        }

        // 3) Optional: keep a snapshot of last good JSON to use for preview (super stable)
        if (lastGoodPreviewJson == null) lastGoodPreviewJson = deepCopyJson(rootJson);

        // 4) Now check if all numbers are actually parseable (not just "partial")
        //    If some are partial ("" or "-" or "0."), we also skip rebuild.
        for (JsonEntry e : entries) {
            if (e == null) continue;
            if (e.kind != JsonEntry.Kind.NUMBER) continue;
            if (e.tf == null) continue;

            String t = e.tf.getText().trim();
            if (t.isEmpty() || t.equals("-") || t.equals(".") || t.equals("-.")) {
                return; // still typing -> don't rebuild yet
            }
            if (tryParseDoubleStrict(t) == null) {
                return; // shouldn't happen due to step 2, but safe
            }
        }

        // 5) If we reached here, the JSON is “good enough” to apply.
        lastGoodPreviewJson = deepCopyJson(rootJson);

        // 6) Apply silhouette settings to the species used for preview
        //    This depends on how you implemented per-species silhouette settings.
        //    The usual pattern is: species.silhouette = parse from json.
        //    If your BirdSpeciesLoader already loads it, just call your parser here.

        // EASIEST: reload only this species from current rootJson
        // (you can write a helper "BirdSpeciesLoader.applyJsonToExistingSpecies(species, rootJson)")
        // For now, we just trigger a full reload (simple but heavier):
        BirdSpeciesLoader.loadAllSpecies();

        // 7) Purge birds so in-world matches (optional)
        // if (BirdManager.INSTANCE != null) BirdManager.INSTANCE.clearAllBirds();

        // 8) Force silhouette cache rebuild for preview texture if you have a per-texture rebuild helper.
        // If you don't, step 6 should do it on next render.
        // Example:
        // ResourceLocation tex = pickPreviewTexture();
        // BirdSilhouetteCache.rebuild(tex, species.getSilhouetteSettings());
    }

    // --------------------------
    // Inner classes: Slot list + entry widgets
    // --------------------------

    private void drawPreviewBox(float partialTicks) {
        // panel background
        drawRect(previewX, previewY, previewX + previewW, previewY + previewH, 0x66000000);
        drawRect(previewX, previewY, previewX + previewW, previewY + 1, 0x99FFFFFF);

        String nm = (species.name != null && !species.name.trim().isEmpty()) ? species.name : species.folderName;
        this.drawCenteredString(this.fontRenderer, nm, previewX + previewW / 2, previewY + 6, 0xFFFFFF);


        ResourceLocation tex = pickPreviewTexture();
        if (tex == null) {
            this.drawCenteredString(this.fontRenderer, "(no textures)", previewX + previewW / 2, previewY + previewH / 2, 0xFFAAAA);
            return;
        }

        // spin angle
        long ms = Minecraft.getSystemTime();
        float yaw = (ms % 6000L) * (360.0f / 6000.0f); // 1 full turn / 6s
        int size = getPreviewSizePx();
        int cx = previewX + previewW / 2;
        int cy = previewY + (previewH / 2) + 10; // centered; +10 to sit a bit lower under the title


        int pad = 4;
        int x0 = cx - (size / 2) - pad;
        int y0 = cy - (size / 2) - pad;
        int x1 = cx + (size / 2) + pad;
        int y1 = cy + (size / 2) + pad;

        drawPreviewFrame(x0, y0, x1, y1, getDaySkyARGB(), 0xFF000000);


// Sync current text fields into rootJson so preview uses live edited values
        applyEntriesToJson();

// Candidate from GUI
        SpeciesProfile.Silhouette candidate = readSilhouetteFromRootJson();
        candidate.fix();

// Try render with candidate
        boolean ok = com.jubitus.birds.gui.GuiBirdPreviewRenderer.drawSilhouetteTurntable(
                tex,
                candidate,
                cx, cy,
                size,
                yaw
        );

        if (ok) {
            // ✅ candidate works -> commit it
            previewSil = candidate;
            lastGoodPreviewSil = candidate.copy();
        } else {
            // ❌ candidate failed -> render again with last good settings (preview never disappears)
            previewSil = lastGoodPreviewSil;

            com.jubitus.birds.gui.GuiBirdPreviewRenderer.drawSilhouetteTurntable(
                    tex,
                    previewSil,
                    cx, cy,
                    size,
                    yaw
            );
        }

        lastPreviewSilHash = previewSil.stableHash();


    }

    private ResourceLocation pickPreviewTexture() {
        if (species.textures == null || species.textures.isEmpty()) return null;
        if (species.textures.size() == 1) return species.textures.get(0);

        long ms = Minecraft.getSystemTime();
        int idx = (int) ((ms / 3000L) % species.textures.size()); // every 3 seconds
        return species.textures.get(idx);
    }

    private void drawRotatingTexture(ResourceLocation tex, int centerX, int centerY, int size, float angleDeg) {
        this.mc.getTextureManager().bindTexture(tex);

        GlStateManager.pushMatrix();
        GlStateManager.enableBlend();
        GlStateManager.color(1f, 1f, 1f, 1f);

        GlStateManager.translate((float) centerX, (float) centerY, 0f);
        GlStateManager.rotate(angleDeg, 0f, 0f, 1f);
        GlStateManager.translate(-(size / 2f), -(size / 2f), 0f);

        // Draw a quad with UV 0..1 so it works regardless of PNG size
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        buf.pos(0, size, 0).tex(0, 1).endVertex();
        buf.pos(size, size, 0).tex(1, 1).endVertex();
        buf.pos(size, 0, 0).tex(1, 0).endVertex();
        buf.pos(0, 0, 0).tex(0, 0).endVertex();
        tess.draw();

        GlStateManager.disableBlend();
        GlStateManager.popMatrix();
    }

    private void drawMarioKartSpin(ResourceLocation tex, int centerX, int centerY, int size, float yawDeg) {
        this.mc.getTextureManager().bindTexture(tex);

        GlStateManager.pushMatrix();
        GlStateManager.enableBlend();
        GlStateManager.color(1f, 1f, 1f, 1f);

        GlStateManager.translate((float) centerX, (float) centerY, 0f);

        // ✅ Rotation 2D “sur elle-même”
        GlStateManager.rotate(yawDeg, 0f, 0f, 1f);

        // (Optionnel) si tu veux la même orientation “à plat” que tu avais :
        GlStateManager.rotate(90f, 0f, 0f, 1f); // enlève cette ligne si tu ne veux pas le +90°

        GlStateManager.translate(-(size / 2f), -(size / 2f), 0f);

        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        buf.pos(0, size, 0).tex(0, 1).endVertex();
        buf.pos(size, size, 0).tex(1, 1).endVertex();
        buf.pos(size, 0, 0).tex(1, 0).endVertex();
        buf.pos(0, 0, 0).tex(0, 0).endVertex();
        tess.draw();

        GlStateManager.disableBlend();
        GlStateManager.popMatrix();
    }

    /** Every field with its default, so the editor lists fields the file leaves out. */
    private JsonObject buildDefaultSchemaJson() {
        SpeciesProfile defaults = new SpeciesProfile();
        defaults.name = species.folderName;
        JsonObject root = new Gson().toJsonTree(defaults).getAsJsonObject();
        root.add("day", timeBlockSchema());
        root.add("night", timeBlockSchema());
        return root;
    }

    private static JsonObject timeBlockSchema() {
        JsonObject activity = new JsonObject();
        activity.addProperty("spawn", 1.0);
        activity.addProperty("sound", 1.0);
        JsonObject block = new JsonObject();
        block.add("activity", activity);
        return block;
    }

    private int getPreviewSizePx() {
        ScaledResolution sr = new ScaledResolution(this.mc);
        int sf = sr.getScaleFactor(); // 1..4 typically

        // Base size in *scaled GUI pixels*
        int base = PREVIEW_TEX_SIZE; // e.g. 120

        // Make it bigger when GUI scale is bigger.
        // Tweak the multiplier to taste:
        float mult = 0.85f + 0.25f * sf;   // sf=1 => 1.10x, sf=4 => 1.85x

        int size = (int) (base * mult);

        // Never exceed the preview panel (leave some margin for title etc.)
        int maxAllowed = Math.min(previewW - 16, previewH - 40);
        size = MathHelper.clamp(size, 60, Math.max(60, maxAllowed));

        return size;
    }

    private int getDaySkyARGB() {
        return 0xFF7BA4FF; // ciel "jour" constant
    }

    private void drawPreviewFrame(int x0, int y0, int x1, int y1, int fillARGB, int borderARGB) {
        // background
        net.minecraft.client.gui.Gui.drawRect(x0, y0, x1, y1, fillARGB);

        // 1px border
        net.minecraft.client.gui.Gui.drawRect(x0, y0, x1, y0 + 1, borderARGB);     // top
        net.minecraft.client.gui.Gui.drawRect(x0, y1 - 1, x1, y1, borderARGB);     // bottom
        net.minecraft.client.gui.Gui.drawRect(x0, y0, x0 + 1, y1, borderARGB);     // left
        net.minecraft.client.gui.Gui.drawRect(x1 - 1, y0, x1, y1, borderARGB);     // right
    }

    private SpeciesProfile.Silhouette readSilhouetteFromRootJson() {
        SpeciesProfile.Silhouette s = new SpeciesProfile.Silhouette();

        if (rootJson != null && rootJson.has("silhouette") && rootJson.get("silhouette").isJsonObject()) {
            JsonObject o = rootJson.getAsJsonObject("silhouette");

            if (o.has("alphaThreshold")) s.alphaThreshold = o.get("alphaThreshold").getAsInt();
            if (o.has("smoothRadius")) s.smoothRadius = o.get("smoothRadius").getAsInt();
            if (o.has("densityPow")) s.densityPow = o.get("densityPow").getAsFloat();
            if (o.has("bellPow")) s.bellPow = o.get("bellPow").getAsFloat();
            if (o.has("thickGain")) s.thickGain = o.get("thickGain").getAsFloat();
            if (o.has("coreWidthFact")) s.coreWidthFact = o.get("coreWidthFact").getAsFloat();
            if (o.has("coreThickFact")) s.coreThickFact = o.get("coreThickFact").getAsFloat();
            if (o.has("ringCount")) s.ringCount = o.get("ringCount").getAsInt();
        }

        s.fix();
        return s;
    }

    private void refreshSpeciesFromRegistry() {
        for (BirdSpecies s : BirdSpeciesRegistry.all()) {
            if (s != null && speciesFolder.equals(s.folderName)) {
                this.species = s;
                return;
            }
        }
    }

    private boolean silhouetteInputsAreValidForLivePreview() {
        for (JsonEntry e : entries) {
            if (e == null) continue;
            if (e.kind != JsonEntry.Kind.NUMBER) continue;
            if (e.tf == null) continue;
            if (e.path == null) continue;

            // Only care about silhouette.* numbers
            if (!e.path.startsWith("silhouette.")) continue;

            String t = e.tf.getText();
            // If user typed junk like "1..2" => don't update preview
            if (!isPartialNumberText(t)) return false;

            // If user is mid-typing like "-" or "" or "0." => don't update preview yet
            String s = t.trim();
            if (s.isEmpty() || s.equals("-") || s.equals(".") || s.equals("-.")) return false;
        }
        return true;
    }

    private static boolean isPartialNumberText(String s) {
        if (s == null) return true;
        s = s.trim();
        if (s.isEmpty()) return true;   // user is typing
        if (s.equals("-")) return true; // user is typing negative
        if (s.equals(".")) return true; // user is typing decimal
        if (s.equals("-.")) return true;

        // Accept normal numbers: 12, 12.3, .5, 0.5, -3.2, 1e-3, etc
        try {
            Double.parseDouble(s);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static class EntrySlotList extends GuiSlot {

        private final List<JsonEntry> entries;
        private final int listLeft;
        private final int listW;

        public EntrySlotList(Minecraft mc, int screenW, int screenH,
                             int topIn, int bottomIn, int slotHeightIn,
                             int listLeft, int listW,
                             List<JsonEntry> entries) {
            super(mc, screenW, screenH, topIn, bottomIn, slotHeightIn);
            this.entries = entries;
            this.listLeft = listLeft;
            this.listW = listW;

            // Tell GuiSlot where the list actually is on screen:
            this.left = listLeft;
            this.right = listLeft + listW;
        }

        @Override
        protected int getSize() {
            return entries.size();
        }

        @Override
        protected void elementClicked(int index, boolean doubleClick, int mouseX, int mouseY) {
        }

        @Override
        protected boolean isSelected(int index) {
            return false;
        }

        @Override
        protected void drawBackground() {
        }

        @Override
        protected void drawSlot(int idx, int right, int y, int heightIn, int mouseXIn, int mouseYIn, float partialTicks) {
            JsonEntry e = entries.get(idx);
            if (e == null) return;

            int x = this.left + 6;

            // layout in the real list width so widgets cannot spill into preview
            e.layout(x, y, this.listW - 12, heightIn);
            e.draw(mouseXIn, mouseYIn, partialTicks);
        }

        @Override
        public int getListWidth() {
            return listW;
        }

        @Override
        protected int getScrollBarX() {
            return this.right - 6;
        }
    }

    static class JsonEntry {

        private static final int LABEL_W = 190;
        final Kind kind;
        final String path;
        boolean wasNull;
        // widgets
        GuiTextField tf;
        GuiButton toggleBtn;

        // cached values
        boolean boolVal;

        private int x, y, w, h;

        private JsonEntry(Kind kind, String path) {
            this.kind = kind;
            this.path = path;
        }

        static JsonEntry header(String path) {
            return new JsonEntry(Kind.HEADER, path);
        }

        static JsonEntry forBoolean(String path, boolean v) {
            JsonEntry e = new JsonEntry(Kind.BOOL, path);
            e.boolVal = v;
            return e;
        }

        static JsonEntry forNumber(String path, String numText) {
            JsonEntry e = new JsonEntry(Kind.NUMBER, path);
            e.tf = new GuiTextField(0, Minecraft.getMinecraft().fontRenderer, 0, 0, 120, 18);
            e.tf.setText(numText != null ? numText : "0");
            return e;
        }

        static JsonEntry forString(String path, String s) {
            JsonEntry e = new JsonEntry(Kind.STRING, path);
            e.tf = new GuiTextField(0, Minecraft.getMinecraft().fontRenderer, 0, 0, 220, 18);
            e.tf.setText(s != null ? s : "");
            return e;
        }

        static JsonEntry forArray(String path, JsonArray arr) {
            JsonEntry e = new JsonEntry(Kind.ARRAY, path);
            e.tf = new GuiTextField(0, Minecraft.getMinecraft().fontRenderer, 0, 0, 260, 18);

            // comma-separated editing
            List<String> parts = new ArrayList<>();
            if (arr != null) {
                for (JsonElement el : arr) {
                    if (el != null && el.isJsonPrimitive()) parts.add(el.getAsString());
                }
            }
            e.tf.setText(String.join(", ", parts));
            return e;
        }

        boolean isMouseOver(int mx, int my) {
            // hover anywhere on the row (label + input area)
            return mx >= x && mx <= (x + w) && my >= y && my <= (y + h);
        }

        void layout(int x, int y, int w, int h) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;

            // label uses ~45% of the row width (clamped)
            int labelW = MathHelper.clamp((int) (w * 0.45f), 90, 220);

            if (tf != null) {
                tf.x = x + labelW;
                tf.y = y + 2;
                tf.width = Math.max(60, w - labelW - 10);
            }

            if (kind == Kind.BOOL) {
                if (toggleBtn == null) toggleBtn = new GuiButton(0, 0, 0, 70, 18, "");
                toggleBtn.x = x + labelW;
                toggleBtn.y = y + 1;
                toggleBtn.displayString = boolVal ? "true" : "false";
            }
        }

        void draw(int mouseX, int mouseY, float partialTicks) {
            FontRenderer fr = Minecraft.getMinecraft().fontRenderer;

            if (kind == Kind.HEADER) {
                fr.drawString("[" + path + "]", x, y + 5, 0x66CCFF);
                return;
            }

            // label (shorten)
            String label = path;
            int maxLabelPx = (tf != null ? (tf.x - x - 6) : 200);
            label = fr.trimStringToWidth(label, Math.max(40, maxLabelPx));

            fr.drawString(label, x, y + 6, 0xFFFFFF);


            if (tf != null) tf.drawTextBox();
            if (tf != null) {
                tf.drawTextBox();

                if (kind == Kind.NUMBER) {
                    String t = tf.getText();
                    boolean ok = isPartialNumberText(t); // uses the helper above

                    // If it's NOT ok, draw a red 1px border around the text field
                    if (!ok) {
                        int x0 = tf.x - 1;
                        int y0 = tf.y - 1;
                        int x1 = tf.x + tf.width + 1;
                        int y1 = tf.y + tf.height + 1;
                        net.minecraft.client.gui.Gui.drawRect(x0, y0, x1, y0 + 1, 0xFFFF3333); // top
                        net.minecraft.client.gui.Gui.drawRect(x0, y1 - 1, x1, y1, 0xFFFF3333); // bottom
                        net.minecraft.client.gui.Gui.drawRect(x0, y0, x0 + 1, y1, 0xFFFF3333); // left
                        net.minecraft.client.gui.Gui.drawRect(x1 - 1, y0, x1, y1, 0xFFFF3333); // right
                    }
                }
            }

            if (toggleBtn != null) toggleBtn.drawButton(Minecraft.getMinecraft(), mouseX, mouseY, partialTicks);

        }

        void drawTextField() {
            // handled in draw() already, but keeping this hook (some setups need it)
        }

        void mouseClicked(int mx, int my, int btn) throws IOException {
            if (tf != null) tf.mouseClicked(mx, my, btn);

            if (toggleBtn != null && toggleBtn.mousePressed(Minecraft.getMinecraft(), mx, my)) {
                boolVal = !boolVal;
                toggleBtn.playPressSound(Minecraft.getMinecraft().getSoundHandler());
            }
        }

        boolean keyTyped(char c, int key) throws IOException {
            if (tf != null && tf.isFocused()) {
                tf.textboxKeyTyped(c, key);
                return true;
            }
            return false;
        }

        JsonElement toJsonElement() {
            switch (kind) {
                case BOOL:
                    return new JsonPrimitive(boolVal);

                case NUMBER: {
                    String t = (tf != null) ? tf.getText().trim() : "0";
                    if (t.isEmpty()) t = "0";
                    try {
                        if (t.contains(".") || t.contains("e") || t.contains("E")) {
                            return new JsonPrimitive(Double.parseDouble(t));
                        } else {
                            long v = Long.parseLong(t);
                            if (v >= Integer.MIN_VALUE && v <= Integer.MAX_VALUE) return new JsonPrimitive((int) v);
                            return new JsonPrimitive(v);
                        }
                    } catch (Exception ex) {
                        return new JsonPrimitive(0);
                    }
                }

                case ARRAY: {
                    JsonArray arr = new JsonArray();
                    String t = (tf != null) ? tf.getText() : "";
                    if (t != null && !t.trim().isEmpty()) {
                        String[] parts = t.split(",");
                        for (String p : parts) {
                            String s = p.trim();
                            if (!s.isEmpty()) arr.add(new JsonPrimitive(s));
                        }
                    }
                    return arr;
                }

                case STRING: {
                    String t = (tf != null) ? tf.getText() : "";
                    if (wasNull && (t == null || t.trim().isEmpty())) {
                        return JsonNull.INSTANCE;
                    }
                    return new JsonPrimitive(t != null ? t : "");
                }

                default:
                    // should never happen, but keeps compiler happy
                    return JsonNull.INSTANCE;
            }
        }

        enum Kind {HEADER, BOOL, NUMBER, STRING, ARRAY}
    }

}