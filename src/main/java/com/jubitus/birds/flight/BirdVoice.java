package com.jubitus.birds.flight;

import com.jubitus.birds.config.BirdsConfig;
import com.jubitus.birds.environment.BirdEnvironment;
import com.jubitus.birds.environment.BirdTime;
import com.jubitus.birds.sound.BirdCallLimiter;
import com.jubitus.birds.sound.BirdCallSound;
import com.jubitus.birds.sound.BirdCallType;
import com.jubitus.birds.sound.BirdSoundRegistry;
import com.jubitus.birds.sound.BirdCallPlayer;
import com.jubitus.birds.species.BirdSpecies;
import com.jubitus.birds.species.SpeciesProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Random;

/** When one bird calls: interval, randomness, weather and time of day, anti-spam, hearing distance. */
final class BirdVoice {

    private final BirdSpecies species;
    private final long birdId;
    private final Random rng;
    private final double pitchMul;

    private long nextCallTick = -1L;
    private long lastCallTick = -999999L;

    BirdVoice(BirdSpecies species, long birdId, double pitchMul) {
        this.species = species;
        this.birdId = birdId;
        this.rng = new Random(birdId ^ 0x5DEECE66DL);
        this.pitchMul = pitchMul;
    }

    void start(World world, SpeciesProfile v) {
        schedule(world.getTotalWorldTime(), v.sound.single, soundMul(world), true);
    }

    void tick(World world, SpeciesProfile v, Vec3d pos, long flockId) {
        if (!v.sound.enabled) return;

        BirdCallType type = (flockId != 0L) ? BirdCallType.FLOCK : BirdCallType.SINGLE;
        if (!BirdSoundRegistry.hasSounds(species.soundKey, type)) return;

        long now = world.getTotalWorldTime();
        SpeciesProfile.Call call = (type == BirdCallType.FLOCK) ? v.sound.flock : v.sound.single;
        SpeciesProfile.AntiSpam spam = v.sound.antiSpam;
        double soundMul = soundMul(world);

        if (soundMul <= 0.0001) {
            schedule(now, call, 0.05, false);
            return;
        }
        if (spam.cooldownTicks() > 0 && now - lastCallTick < spam.cooldownTicks()) {
            schedule(now, call, soundMul, false);
            return;
        }
        if (nextCallTick < 0L) {
            schedule(now, call, soundMul, true);
            return;
        }
        if (now < nextCallTick) return;

        if (distanceToPlayer(pos) >= call.maxDistance) {
            schedule(now, call, soundMul, false);
            return;
        }
        if (!BirdCallLimiter.allowCall(species.soundKey, now, pos, spam)) {
            schedule(now + Math.max(20, spam.cooldownTicks()), call, soundMul, false);
            return;
        }

        float vol = (float) MathHelper.clamp(call.volume * BirdsConfig.SOUND.volume * soundMul, 0.0, BirdsConfig.SOUND.maxCallVolume);
        double pitch = call.pitch * pitchMul * (1.0 + (rng.nextDouble() * 2.0 - 1.0) * call.pitchVariation);

        BirdCallPlayer.playCallIfAllowed(birdId, flockId, type, BirdCallSound.build(pos, world,
                BirdSoundRegistry.getOrCreateEvent(BirdSoundRegistry.getCallEvent(species.soundKey, type)),
                vol, (float) MathHelper.clamp(pitch, 0.5, 2.0)));

        lastCallTick = now;
        schedule(now, call, soundMul, false);
    }

    private double soundMul(World world) {
        return BirdEnvironment.soundMultiplier(world, species, BirdTime.isDay(world));
    }

    private void schedule(long now, SpeciesProfile.Call call, double soundMul, boolean first) {
        int base = Math.max(20, (int) Math.round(call.intervalTicks() / MathHelper.clamp(soundMul, 0.05, 8.0)));
        double r = call.randomness;
        long delay = Math.max(20L, Math.round(base * ((1.0 - r) + rng.nextDouble() * 2.0 * r)));
        // first call: spread birds spawned together over up to 30 s
        long phase = first ? (long) (rng.nextDouble() * Math.min(600L, base)) : 0L;
        nextCallTick = now + delay + (birdId & 255L) + phase;
    }

    private static double distanceToPlayer(Vec3d pos) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null) return Double.MAX_VALUE;
        return pos.distanceTo(new Vec3d(mc.player.posX, mc.player.posY + mc.player.getEyeHeight(), mc.player.posZ));
    }
}
