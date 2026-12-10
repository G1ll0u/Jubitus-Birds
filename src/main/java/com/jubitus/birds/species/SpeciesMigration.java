package com.jubitus.birds.species;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/**
 * Converts a format 1 properties.json (no formatVersion) to format 2.
 * Format 1 files exist under two spellings: the names the code read (patternWeightGlide, weather.rainSpawnMul,
 * soundSpam, movement.soarWeight...) and the names the bundled files used but the code never read (rainSpawnMul at
 * the root, soundAntiSpam, movement.modeWeights...). A name the code read wins, since it is what the player saw;
 * otherwise the bundled spelling is used. Ticks become seconds, blocks per tick become blocks per second.
 */
public final class SpeciesMigration {

    private static final double TPS = 20.0;

    private SpeciesMigration() {
    }

    public static boolean needsMigration(JsonObject root) {
        JsonElement v = root.get("formatVersion");
        return v == null || !v.isJsonPrimitive() || v.getAsInt() < SpeciesProfile.FORMAT_VERSION;
    }

    public static JsonObject toV2(JsonObject v1) {
        JsonObject out = new JsonObject();
        out.addProperty("formatVersion", SpeciesProfile.FORMAT_VERSION);
        copy(v1, "name", out, "name");
        copy(v1, "enabled", out, "enabled");

        JsonObject movement = obj(v1, "movement");
        JsonObject modeWeights = obj(movement, "modeWeights");

        // spawning
        JsonObject sp = new JsonObject();
        JsonObject sp1 = obj(v1, "spawning");
        copy(v1, "spawnWeight", sp, "weight");
        copy(sp1, "maxAroundPlayer", sp, "maxAround");
        seconds(sp1, "cooldownAfterSpawnTicks", sp, "cooldown");
        copy(v1, "birdsPerCellMax", sp, "singlesMax");
        copy(v1, "flockChancePerCell", sp, "flockChance");
        pair(v1, "flockMin", "flockMax", sp, "flockSize", 1.0);
        copy(v1, "bigFlockChanceDay", sp, "bigFlockChance");
        pair(v1, "bigFlockMin", "bigFlockMax", sp, "bigFlockSize", 1.0);
        pair(sp1, "minY", "maxY", sp, "heightRange", 1.0);
        copy(sp1, "requiresSkyVisible", sp, "needsSky");
        put(out, "spawning", sp);

        // biomes
        JsonObject bi = new JsonObject();
        JsonObject br = obj(v1, "biomeRules");
        copy(v1, "biomeWhitelist", bi, "names");
        copy(v1, "biomeBlacklist", bi, "excludeNames");
        copy(br, "biomeDictionaryWhitelist", bi, "types");
        copy(br, "biomeDictionaryBlacklist", bi, "excludeTypes");
        copy(br, "temperatureCategoryWhitelist", bi, "temperatureCategories");
        copy(br, "biomeManagerTypeWhitelist", bi, "biomeManagerTypes");
        if (has(br, "temperatureMin") || has(br, "temperatureMax")) {
            JsonArray t = new JsonArray();
            t.add(has(br, "temperatureMin") ? br.get("temperatureMin").getAsDouble() : -10.0);
            t.add(has(br, "temperatureMax") ? br.get("temperatureMax").getAsDouble() : 10.0);
            bi.add("temperatureRange", t);
        }
        copy(br, "requiresRain", bi, "rain");
        copy(br, "requiresSnow", bi, "snow");
        copy(br, "requiresOceanic", bi, "ocean");
        put(out, "biomes", bi);

        // flight, modes, render: same names in the base file and in the day/night blocks
        flightModesRender(v1, out, movement, modeWeights);

        // flocking
        JsonObject fl = new JsonObject();
        JsonObject fl1 = obj(v1, "flocking");
        copy(fl1, "neighborRadius", fl, "neighborRadius");
        copy(fl1, "separationRadius", fl, "separationRadius");
        copy(fl1, "cohesionWeight", fl, "cohesion");
        copy(fl1, "alignmentWeight", fl, "alignment");
        copy(fl1, "separationWeight", fl, "separation");
        copy(fl1, "maxForce", fl, "maxForce");
        put(out, "flocking", fl);

        // sound
        JsonObject so = new JsonObject();
        copy(v1, "soundsEnabled", so, "enabled");
        put(so, "single", call(obj(v1, "soundSingle")));
        put(so, "flock", call(obj(v1, "soundFlock")));
        JsonObject spam1 = has(v1, "soundSpam") ? obj(v1, "soundSpam") : obj(v1, "soundAntiSpam");
        JsonObject spam = new JsonObject();
        copy(spam1, "maxCallsPerRadius", spam, "maxCalls");
        copy(spam1, "callRadiusBlocks", spam, "radius");
        seconds(spam1, "callCooldownTicks", spam, "cooldown");
        put(so, "antiSpam", spam);
        put(out, "sound", so);

        // weather: code read the "weather" block, bundled files had the values at the root
        JsonObject we = new JsonObject();
        JsonObject we1 = has(v1, "weather") ? obj(v1, "weather") : v1;
        copy(we1, "rainSpawnMul", we, "rainSpawn");
        copy(we1, "stormSpawnMul", we, "stormSpawn");
        copy(we1, "rainSoundMul", we, "rainSound");
        copy(we1, "stormSoundMul", we, "stormSound");
        put(out, "weather", we);

        // variation
        JsonObject va = new JsonObject();
        JsonObject va1 = obj(v1, "variation");
        copy(va1, "scaleJitter", va, "scale");
        copy(va1, "speedJitter", va, "speed");
        copy(va1, "flapAmpJitter", va, "flapAmplitude");
        copy(va1, "flapSpeedJitter", va, "flapRate");
        copy(va1, "callPitchJitter", va, "callPitch");
        put(out, "variation", va);

        if (v1.has("silhouette")) out.add("silhouette", v1.get("silhouette"));

        out.add("day", timeBlock(v1, obj(v1, "day"), true));
        out.add("night", timeBlock(v1, obj(v1, "night"), false));
        return out;
    }

    /** Format 1 day/night override block + canSpawnAtDay/Night → format 2 partial block. */
    private static JsonObject timeBlock(JsonObject v1, JsonObject o, boolean day) {
        JsonObject out = new JsonObject();
        o = withoutEditorDefaults(o, day);

        // canSpawnAt*=false stopped spawning; at night it also cut calls to 5 %
        boolean canSpawn = !has(v1, day ? "canSpawnAtDay" : "canSpawnAtNight")
                ? day : v1.get(day ? "canSpawnAtDay" : "canSpawnAtNight").getAsBoolean();
        double spawnMul = has(o, "spawnMul") ? o.get("spawnMul").getAsDouble() : 1.0;
        double soundMul = has(o, "soundMul") ? o.get("soundMul").getAsDouble() : 1.0;
        if (!canSpawn) spawnMul = 0.0;
        if (!day && !canSpawn) soundMul *= 0.05;
        JsonObject act = new JsonObject();
        if (spawnMul != 1.0) act.add("spawn", round(spawnMul));
        if (soundMul != 1.0) act.add("sound", round(soundMul));
        put(out, "activity", act);

        JsonObject sp = new JsonObject();
        copy(o, "spawnWeight", sp, "weight");
        copy(o, "birdsPerCellMax", sp, "singlesMax");
        copy(o, "flockChancePerCell", sp, "flockChance");
        pair(o, "flockMin", "flockMax", sp, "flockSize", 1.0);
        if (!day) {
            // format 1 had a separate night big-flock chance, default 0.10
            sp.addProperty("bigFlockChance", has(v1, "bigFlockChanceNight") ? v1.get("bigFlockChanceNight").getAsDouble() : 0.10);
        }
        put(out, "spawning", sp);

        flightModesRender(o, out, null, null);

        JsonObject so = new JsonObject();
        copy(o, "soundsEnabled", so, "enabled");
        JsonObject single = has(o, "soundSingle") ? obj(o, "soundSingle") : o; // legacy flat sound fields
        put(so, "single", call(single));
        put(so, "flock", call(obj(o, "soundFlock")));
        put(out, "sound", so);
        return out;
    }

    /**
     * The format 1 editor wrote these defaults into the day/night blocks on every save, silently overriding the
     * species' own values. An exact match is taken as that accident and dropped.
     */
    private static JsonObject withoutEditorDefaults(JsonObject o, boolean day) {
        if (o == null) return null;
        String[][] defaults = day
                ? new String[][]{{"spawnWeight", "1.0"}, {"preferredAboveGround", "48.0"}}
                : new String[][]{{"spawnWeight", "1.0"}, {"minSpeed", "0.35"}, {"maxSpeed", "0.6"}, {"preferredAboveGround", "48.0"}};
        JsonObject copy = new JsonObject();
        for (java.util.Map.Entry<String, JsonElement> e : o.entrySet()) copy.add(e.getKey(), e.getValue());
        for (String[] d : defaults) {
            JsonElement v = copy.get(d[0]);
            if (v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber()
                    && v.getAsDouble() == Double.parseDouble(d[1])) {
                copy.remove(d[0]);
            }
        }
        return copy;
    }

    private static void flightModesRender(JsonObject src, JsonObject out, JsonObject movement, JsonObject modeWeights) {
        JsonObject fli = new JsonObject();
        pair(src, "minSpeed", "maxSpeed", fli, "speed", TPS);
        scaled(src, "maxTurnDegPerTick", fli, "turnRate", TPS);
        copy(src, "noiseStrength", fli, "wobble");
        pair(src, "minAltitudeAboveGround", "maxAltitudeAboveGround", fli, "altitude", 1.0);
        copy(src, "preferredAboveGround", fli, "preferredAltitude");
        copy(src, "verticalAdjustStrength", fli, "altitudeResponse");
        put(out, "flight", fli);

        JsonObject modes = new JsonObject();
        JsonObject glide = new JsonObject();
        JsonObject circle = new JsonObject();
        weight(movement, "glideWeight", src, "patternWeightGlide", modeWeights, "GLIDE", glide);
        weight(movement, "circleWeight", src, "patternWeightCircle", modeWeights, "CIRCLE", circle);
        pair(src, "glideMinTicks", "glideMaxTicks", glide, "duration", 1.0 / TPS);
        pair(src, "circleMinTicks", "circleMaxTicks", circle, "duration", 1.0 / TPS);
        pair(src, "circleRadiusMin", "circleRadiusMax", circle, "radius", 1.0);
        put(modes, "glide", glide);
        put(modes, "circle", circle);
        if (movement != null) {
            put(modes, "soar", soar(movement, modeWeights));
            put(modes, "dive", dive(movement, modeWeights));
        }
        put(out, "modes", modes);

        JsonObject re = new JsonObject();
        copy(src, "scale", re, "scale");
        copy(src, "flapAmplitude", re, "flapAmplitude");
        // format 1: radians per tick of the wing sine; format 2: beats per second
        scaled(src, "flapSpeed", re, "flapRate", TPS / (2.0 * Math.PI));
        put(out, "render", re);
    }

    private static JsonObject soar(JsonObject movement, JsonObject modeWeights) {
        JsonObject out = new JsonObject();
        JsonObject read = obj(movement, "soar");
        if (has(movement, "soarWeight")) copy(movement, "soarWeight", out, "weight");
        else copy(modeWeights, "SOAR", out, "weight");
        if (has(read, "minTicks") || !has(read, "maxTicks")) {
            pair(read, "minTicks", "maxTicks", out, "duration", 1.0 / TPS);
            pair(read, "radiusMin", "radiusMax", out, "radius", 1.0);
        } else {
            // bundled spelling: maxTicks only, circleRadiusMin/Max
            maxOnly(read, "maxTicks", 100, out);
            pair(read, "circleRadiusMin", "circleRadiusMax", out, "radius", 1.0);
        }
        scaled(read, "climbRate", out, "climbRate", TPS);
        copy(read, "speedMul", out, "speedMul");
        return out;
    }

    private static JsonObject dive(JsonObject movement, JsonObject modeWeights) {
        JsonObject out = new JsonObject();
        if (has(movement, "swoopWeight")) copy(movement, "swoopWeight", out, "weight");
        else copy(modeWeights, "DIVE", out, "weight");
        if (has(movement, "swoop")) {
            JsonObject sw = obj(movement, "swoop");
            pair(sw, "minTicks", "maxTicks", out, "duration", 1.0 / TPS);
            scaled(sw, "diveRate", out, "diveRate", TPS);
            scaled(sw, "pullUpRate", out, "pullUpRate", TPS);
            copy(sw, "diveSpeedMul", out, "speedMul");
            copy(sw, "minAboveGround", out, "minAltitude");
        } else {
            JsonObject d = obj(movement, "dive");
            maxOnly(d, "maxTicks", 50, out);
            copy(d, "diveSpeedMul", out, "speedMul");
            copy(d, "pullUpHeight", out, "minAltitude");
        }
        return out;
    }

    private static JsonObject call(JsonObject c) {
        JsonObject out = new JsonObject();
        copy(c, "soundPitch", out, "pitch");
        copy(c, "soundVolume", out, "volume");
        seconds(c, "soundBaseIntervalTicks", out, "interval");
        copy(c, "soundRandomness", out, "randomness");
        copy(c, "soundMaxDistance", out, "maxDistance");
        copy(c, "soundPitchVariation", out, "pitchVariation");
        return out;
    }

    // ---- small JSON helpers ----

    private static boolean has(JsonObject o, String k) {
        return o != null && o.has(k) && !o.get(k).isJsonNull();
    }

    private static JsonObject obj(JsonObject o, String k) {
        return (has(o, k) && o.get(k).isJsonObject()) ? o.getAsJsonObject(k) : null;
    }

    private static void copy(JsonObject src, String from, JsonObject dst, String to) {
        if (has(src, from)) dst.add(to, src.get(from));
    }

    private static void scaled(JsonObject src, String from, JsonObject dst, String to, double factor) {
        if (has(src, from) && src.get(from).isJsonPrimitive()) dst.add(to, round(src.get(from).getAsDouble() * factor));
    }

    private static void seconds(JsonObject src, String from, JsonObject dst, String to) {
        scaled(src, from, dst, to, 1.0 / TPS);
    }

    /** Two scalar fields → one [min, max] array; with only one of the two, the range is left to its default. */
    private static void pair(JsonObject src, String lo, String hi, JsonObject dst, String to, double factor) {
        if (!has(src, lo) || !has(src, hi)) return;
        JsonArray a = new JsonArray();
        a.add(round(src.get(lo).getAsDouble() * factor));
        a.add(round(src.get(hi).getAsDouble() * factor));
        dst.add(to, a);
    }

    private static void maxOnly(JsonObject src, String key, int minTicksDefault, JsonObject dst) {
        if (!has(src, key)) return;
        double max = src.get(key).getAsDouble();
        JsonArray a = new JsonArray();
        a.add(round(Math.min(minTicksDefault, max) / TPS));
        a.add(round(max / TPS));
        dst.add("duration", a);
    }

    private static void weight(JsonObject movement, String moveKey, JsonObject src, String legacyKey,
                               JsonObject modeWeights, String bundledKey, JsonObject dst) {
        if (has(movement, moveKey)) copy(movement, moveKey, dst, "weight");
        else if (has(src, legacyKey)) copy(src, legacyKey, dst, "weight");
        else copy(modeWeights, bundledKey, dst, "weight");
    }

    private static void put(JsonObject parent, String key, JsonObject child) {
        if (child != null && child.size() > 0) parent.add(key, child);
    }

    private static JsonPrimitive round(double v) {
        double r = Math.round(v * 10000.0) / 10000.0;
        if (r == Math.rint(r) && Math.abs(r) < 1e9) return new JsonPrimitive((long) r);
        return new JsonPrimitive(r);
    }
}
