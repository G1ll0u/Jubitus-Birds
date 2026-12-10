package com.jubitus.birds.spawn;

import com.jubitus.birds.environment.BirdTime;
import com.jubitus.birds.flight.ClientBird;
import com.jubitus.birds.flight.Flock;
import com.jubitus.birds.flight.Terrain;
import com.jubitus.birds.species.BirdSpecies;
import com.jubitus.birds.species.BirdSpeciesRegistry;
import com.jubitus.birds.species.SpeciesProfile;
import com.jubitus.birds.util.BirdMath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Places new birds just past the render distance, where the fog hides them, so they fly in from afar; or anywhere
 * within it right after arriving (fill). Over a chunk the client does not have, the ground height comes from the
 * last loaded chunk on the way.
 */
final class BirdSpawner {

    private static final double MIN_DISTANCE = 32.0;
    private static final double EDGE_DEPTH = 16.0;

    private final Random rng = new Random();

    Random rng() {
        return rng;
    }

    /** One spawn attempt around (px, pz); adds the birds and their flock, if any, to the outputs. */
    void attempt(World world, Terrain terrain, double px, double pz, int viewChunks, boolean fill,
                 BirdSpawnController budget, List<ClientBird> birdsOut, Map<Long, Flock> flocksOut) {
        double angle = rng.nextDouble() * Math.PI * 2.0;
        double cos = Math.cos(angle), sin = Math.sin(angle);
        double viewDist = viewChunks * 16.0;
        double dist = fill
                ? Math.sqrt(BirdMath.lerp(MIN_DISTANCE * MIN_DISTANCE, viewDist * viewDist, rng.nextDouble()))
                : viewDist + rng.nextDouble() * EDGE_DEPTH;
        double ground = groundAlong(terrain, px, pz, cos, sin, dist);
        if (Double.isNaN(ground)) return;
        double x = px + cos * dist;
        double z = pz + sin * dist;

        boolean isDay = BirdTime.isDay(world);
        BirdSpecies species = BirdSpeciesRegistry.pick(world, world.getBiome(new BlockPos(x, 0, z)), rng, isDay,
                s -> budget.canStart(s, fill));
        if (species == null) return;
        SpeciesProfile view = species.profile(isDay);

        Vec3d inward = new Vec3d(px - x, 0, pz - z).normalize();
        Vec3d side = new Vec3d(-inward.z, 0, inward.x);

        boolean any = rng.nextDouble() < view.spawning.flockChance
                ? spawnFlock(world, species, view, x, z, ground, fill, inward, side, budget, birdsOut, flocksOut)
                : spawnSingles(world, terrain, species, view, x, z, ground, fill, inward, side, budget, birdsOut);
        if (any) budget.markSpawned(species);
    }

    /** Ground height at that distance along the ray, or at the last loaded point before it; NaN if none. */
    private static double groundAlong(Terrain terrain, double px, double pz, double cos, double sin, double dist) {
        for (double r = dist; r >= MIN_DISTANCE; r -= 16.0) {
            double g = terrain.groundY(px + cos * r, pz + sin * r);
            if (!Double.isNaN(g)) return g;
        }
        return Double.NaN;
    }

    private boolean spawnFlock(World world, BirdSpecies species, SpeciesProfile view,
                               double x, double z, double ground, boolean fill, Vec3d inward, Vec3d side,
                               BirdSpawnController budget, List<ClientBird> birdsOut, Map<Long, Flock> flocksOut) {
        Vec3d centre = new Vec3d(x, ground + pickAltitude(view), z);
        Vec3d dir = heading(fill, inward, side);
        double speed = pickSpeed(view);

        int size = flockSize(view);
        long flockId = nonZeroId();
        Flock flock = null;
        for (int i = 0; i < size; i++) {
            double spread = (size <= 10 ? 3.0 + rng.nextDouble() * 8.0 : 6.0 + rng.nextDouble() * 18.0);
            double a = rng.nextDouble() * Math.PI * 2.0;
            Vec3d pos = centre.add(Math.cos(a) * spread, (rng.nextDouble() - 0.5) * 3.0, Math.sin(a) * spread);
            if (!canPlace(world, view, pos)) continue;
            if (!budget.consumeOne(species)) break;

            if (flock == null) {
                flock = new Flock(flockId, species, dir);
                flocksOut.put(flockId, flock);
            }
            Vec3d d = dir.add((rng.nextDouble() - 0.5) * 0.15, 0, (rng.nextDouble() - 0.5) * 0.15).normalize();
            ClientBird b = new ClientBird(world, species, nonZeroId(), pos, d, speed * (0.9 + rng.nextDouble() * 0.2));
            b.setFlockId(flockId);
            birdsOut.add(b);
        }
        return flock != null;
    }

    /** Lone birds, each a little apart around the spawn point. */
    private boolean spawnSingles(World world, Terrain terrain, BirdSpecies species, SpeciesProfile view,
                                 double x, double z, double ground, boolean fill, Vec3d inward, Vec3d side,
                                 BirdSpawnController budget, List<ClientBird> birdsOut) {
        int count = 1 + rng.nextInt(Math.max(1, view.spawning.singlesMax));
        boolean any = false;
        for (int i = 0; i < count; i++) {
            double spread = i == 0 ? 0.0 : 16.0 + rng.nextDouble() * 32.0;
            double a = rng.nextDouble() * Math.PI * 2.0;
            double bx = x + Math.cos(a) * spread;
            double bz = z + Math.sin(a) * spread;
            Vec3d pos = new Vec3d(bx, terrain.groundY(bx, bz, ground) + pickAltitude(view), bz);
            if (!canPlace(world, view, pos)) continue;
            if (!budget.consumeOne(species)) break;

            birdsOut.add(new ClientBird(world, species, nonZeroId(), pos, heading(fill, inward, side), pickSpeed(view)));
            any = true;
        }
        return any;
    }

    /** Within the species' height range and, where the chunk is known, under open sky. */
    private static boolean canPlace(World world, SpeciesProfile view, Vec3d pos) {
        BlockPos bp = new BlockPos(pos);
        if (bp.getY() < view.spawning.heightRange[0] || bp.getY() > view.spawning.heightRange[1]) return false;
        if (!view.spawning.needsSky || !world.isBlockLoaded(new BlockPos(pos.x, 0, pos.z), false)) return true;
        return world.canSeeSky(bp);
    }

    /** Edge birds head roughly towards the player; fill birds anywhere. */
    private Vec3d heading(boolean fill, Vec3d inward, Vec3d side) {
        if (fill) {
            double a = rng.nextDouble() * Math.PI * 2.0;
            return new Vec3d(Math.cos(a), 0, Math.sin(a));
        }
        return inward.add(side.scale((rng.nextDouble() - 0.5) * 1.2)).normalize();
    }

    private int flockSize(SpeciesProfile view) {
        double[] size = rng.nextDouble() < view.spawning.bigFlockChance ? view.spawning.bigFlockSize : view.spawning.flockSize;
        int min = (int) Math.round(size[0]);
        int max = Math.max(min, (int) Math.round(size[1]));
        return Math.max(1, min + rng.nextInt(max - min + 1));
    }

    private double pickAltitude(SpeciesProfile view) {
        return BirdMath.lerp(view.flight.altitude[0], view.flight.altitude[1], rng.nextDouble());
    }

    private double pickSpeed(SpeciesProfile view) {
        return BirdMath.lerp(view.flight.minSpeedPerTick(), view.flight.maxSpeedPerTick(), rng.nextDouble());
    }

    private long nonZeroId() {
        long id;
        do id = rng.nextLong(); while (id == 0L);
        return id;
    }
}
