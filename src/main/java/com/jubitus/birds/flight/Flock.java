package com.jubitus.birds.flight;

import com.jubitus.birds.environment.BirdTime;
import com.jubitus.birds.species.BirdSpecies;
import com.jubitus.birds.species.SpeciesProfile;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

/** A group of birds of one species sharing one flight plan. */
public class Flock {

    public final long flockId;
    private final BirdSpecies species;
    private final Random rng;
    private final FlightPlan plan;
    private final Vec3d heading;
    private double ground = Double.NaN;

    public Flock(long flockId, BirdSpecies species, Vec3d initialForward) {
        this.flockId = flockId;
        this.species = species;
        this.rng = new Random(flockId);
        this.plan = new FlightPlan(16.0, (flockId & 1L) == 0L);
        Vec3d h = new Vec3d(initialForward.x, 0, initialForward.z);
        this.heading = h.lengthSquared() < 1e-6 ? new Vec3d(0, 0, 1) : h.normalize();
    }

    /** Direction the flock was spawned with. */
    public Vec3d getHeading() {
        return heading;
    }

    public FlightPlan plan() {
        return plan;
    }

    /** Once per client tick, with the members' centre and summed velocity. */
    public void tick(Terrain terrain, Vec3d centre, Vec3d velocity) {
        SpeciesProfile p = species.profile(BirdTime.isDay(terrain.world()));
        double g = terrain.groundY(centre.x, centre.z);
        if (!Double.isNaN(g)) ground = g;
        else if (Double.isNaN(ground)) ground = centre.y - p.flight.preferredAltitude;

        Vec3d forward = new Vec3d(velocity.x, 0, velocity.z);
        forward = forward.lengthSquared() < 1e-8 ? heading : forward.normalize();
        plan.tick(terrain, p, rng, centre, forward, ground);
    }
}
