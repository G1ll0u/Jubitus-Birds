package com.jubitus.birds.spawn;

import com.jubitus.birds.flight.ClientBird;
import com.jubitus.birds.species.BirdSpecies;
import com.jubitus.birds.util.BirdMath;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/** Spawn budgets: the global soft target and hard cap, each species' cap and cooldown. */
public class BirdSpawnController {

    private final Map<String, Integer> countBySpecies = new HashMap<>();
    private final Map<String, Long> cooldownUntilTick = new HashMap<>();
    private int globalRemaining;
    private double attemptChance;
    private long now;

    /** Counts the birds alive now; call before a round of attempts. */
    public void begin(Collection<ClientBird> birds, long nowTick, int softTarget, int hardCap) {
        now = nowTick;
        countBySpecies.clear();
        for (ClientBird b : birds) countBySpecies.merge(b.species.folderName, 1, Integer::sum);

        int total = birds.size();
        hardCap = Math.max(0, hardCap);
        softTarget = Math.min(Math.max(0, softTarget), hardCap);
        globalRemaining = Math.max(0, hardCap - total);

        // Full rate below the soft target, then slowing down linearly to zero at the hard cap.
        if (total < softTarget) attemptChance = 1.0;
        else if (hardCap == softTarget) attemptChance = 0.0;
        else attemptChance = BirdMath.clamp01((hardCap - total) / (double) (hardCap - softTarget));
    }

    public boolean allowAttempt(Random rng) {
        return globalRemaining > 0 && rng.nextDouble() < attemptChance;
    }

    /** Below its own cap and, unless ignored (filling the area), not on cooldown. */
    public boolean canStart(BirdSpecies species, boolean ignoreCooldown) {
        Long until = cooldownUntilTick.get(species.folderName);
        boolean cooled = ignoreCooldown || until == null || now >= until;
        return globalRemaining > 0 && cooled && remaining(species) > 0;
    }

    private int remaining(BirdSpecies species) {
        int cap = species.base().spawning.maxAround;
        if (cap <= 0) return Integer.MAX_VALUE;
        return Math.max(0, cap - countBySpecies.getOrDefault(species.folderName, 0));
    }

    /** Takes one bird from the budgets; false when a cap is reached. */
    public boolean consumeOne(BirdSpecies species) {
        if (globalRemaining <= 0 || remaining(species) <= 0) return false;
        countBySpecies.merge(species.folderName, 1, Integer::sum);
        globalRemaining--;
        return true;
    }

    /** Starts the species' cooldown; call once per spawn that placed at least one bird. */
    public void markSpawned(BirdSpecies species) {
        int cd = species.base().spawning.cooldownTicks();
        if (cd > 0) cooldownUntilTick.put(species.folderName, now + cd);
    }

    public void resetAllCooldowns() {
        cooldownUntilTick.clear();
    }
}
