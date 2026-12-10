package com.jubitus.birds.sound;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundHandler;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Starts and stops bird calls: one call at a time per bird, a few per tick, flock calls a little apart. */
public final class BirdCallPlayer {

    private static final int MAX_STARTS_PER_TICK = 20;
    /** The call each bird is playing. */
    private static final Map<Long, ActiveEntry> ACTIVE_BY_BIRD = new ConcurrentHashMap<>();
    private static final int STARTUP_GRACE_TICKS = 5;     // ~0.25s for engine to actually start
    private static final int FLOCK_SPACING_TICKS = 8;     // ~0.4s between flock starts (per flockId)
    /** Flock id -> tick its last call started. */
    private static final Map<Long, Integer> LAST_FLOCK_START_TICK = new ConcurrentHashMap<>();
    private static int lastTick = -1;
    private static int startedThisTick = 0;

    private BirdCallPlayer() {
    }

    /**
     * Attempt to start a call sound for a bird (respects global throttle).
     * Adds a tiny per-flock start spacing so big flocks don’t “machine-gun” together.
     */
    public static void playCallIfAllowed(long birdId, long flockId, BirdCallType type, ISound sound) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.world == null || mc.getSoundHandler() == null) return;

        SoundHandler sh = mc.getSoundHandler();

        int tick = (int) mc.world.getTotalWorldTime();
        if (tick != lastTick) {
            lastTick = tick;
            startedThisTick = 0;
        }

        if (startedThisTick >= MAX_STARTS_PER_TICK) return;

        // --- Per-flock spacing (prevents a chorus burst that steals channels) ---
        if (type == BirdCallType.FLOCK && flockId != 0L) {
            Integer last = LAST_FLOCK_START_TICK.get(flockId);
            if (last != null && (tick - last) < FLOCK_SPACING_TICKS) {
                return;
            }
        }

        // --- Already tracked? ---
        ActiveEntry entry = ACTIVE_BY_BIRD.get(birdId);
        if (entry != null) {
            ISound cur = entry.sound;

            // If it's playing, don't start another.
            if (sh.isSoundPlaying(cur)) return;

            // If it's NOT playing yet but still within startup grace, also don't start another.
            if ((tick - entry.startTick) < STARTUP_GRACE_TICKS) return;

            // Otherwise it's stale -> stop it and replace
            stopForBird(birdId);
        }

        startedThisTick++;

        // track BEFORE playing (so we don't double-start the same tick)
        ACTIVE_BY_BIRD.put(birdId, new ActiveEntry(sound, tick));

        sh.playSound(sound);

        // mark per-flock start tick only if we actually attempted start
        if (type == BirdCallType.FLOCK && flockId != 0L) {
            LAST_FLOCK_START_TICK.put(flockId, tick);
        }

    }

    public static void stopForBird(long birdId) {
        Minecraft mc = Minecraft.getMinecraft();
        SoundHandler sh = (mc != null) ? mc.getSoundHandler() : null;

        ActiveEntry old = ACTIVE_BY_BIRD.remove(birdId);
        if (old != null && sh != null) {
            sh.stopSound(old.sound);
        }

    }

    public static void stopAll() {
        Minecraft mc = Minecraft.getMinecraft();
        SoundHandler sh = (mc != null) ? mc.getSoundHandler() : null;

        for (ActiveEntry e : ACTIVE_BY_BIRD.values()) {
            if (sh != null && e != null) sh.stopSound(e.sound);
        }

        ACTIVE_BY_BIRD.clear();
        LAST_FLOCK_START_TICK.clear();
    }

    public static void tickCleanup() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.getSoundHandler() == null) return;

        SoundHandler sh = mc.getSoundHandler();

        Iterator<Map.Entry<Long, ActiveEntry>> it = ACTIVE_BY_BIRD.entrySet().iterator();
        while (it.hasNext()) {
            ActiveEntry e = it.next().getValue();
            if (e == null || e.sound == null) {
                it.remove();
                continue;
            }

            boolean playing = sh.isSoundPlaying(e.sound);

            // Important: allow startup grace before declaring it "not playing"
            if (!playing) {
                int tick = (mc.world != null) ? (int) mc.world.getTotalWorldTime() : 0;
                if ((tick - e.startTick) < STARTUP_GRACE_TICKS) {
                    continue; // still starting/loading; don't drop tracking yet
                }

                it.remove();
            }
        }


        // Light cleanup for the flock spacing map (prevent long-running sessions from accumulating ids)
        int tick = (mc.world != null) ? (int) mc.world.getTotalWorldTime() : 0;
        if (tick % 200 == 0 && LAST_FLOCK_START_TICK.size() > 256) {
            // drop old entries (older than 2 minutes)
            final int MAX_AGE = 20 * 120;
            LAST_FLOCK_START_TICK.entrySet().removeIf(e -> (tick - e.getValue()) > MAX_AGE);
        }
    }

    private static class ActiveEntry {
        final ISound sound;
        final int startTick;

        ActiveEntry(ISound sound, int startTick) {
            this.sound = sound;
            this.startTick = startTick;
        }
    }
}
