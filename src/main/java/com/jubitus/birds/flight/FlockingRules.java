package com.jubitus.birds.flight;

import com.jubitus.birds.species.SpeciesProfile;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/** Boids: keep close to the flock, fly its way, keep some room. */
final class FlockingRules {

    private FlockingRules() {
    }

    /** mates: members of the same flock near self (self may be in the list). */
    static Vec3d steer(BirdFlight self, List<BirdFlight> mates, SpeciesProfile.Flocking p) {
        Vec3d cohesion = Vec3d.ZERO;
        Vec3d alignment = Vec3d.ZERO;
        Vec3d separation = Vec3d.ZERO;
        double r2 = p.neighborRadius * p.neighborRadius;
        double sep2 = p.separationRadius * p.separationRadius;
        int count = 0;

        for (BirdFlight other : mates) {
            if (other == self) continue;
            double d2 = self.pos.squareDistanceTo(other.pos);
            if (d2 > r2) continue;

            count++;
            cohesion = cohesion.add(other.pos);
            alignment = alignment.add(other.vel);
            if (d2 < sep2 && d2 > 1e-6) {
                separation = separation.add(self.pos.subtract(other.pos).normalize().scale(1.0 / Math.sqrt(d2)));
            }
        }
        if (count == 0) return Vec3d.ZERO;

        cohesion = cohesion.scale(1.0 / count).subtract(self.pos);
        Vec3d force = unit(cohesion).scale(p.cohesion)
                .add(unit(alignment).scale(p.alignment))
                .add(unit(separation).scale(p.separation));

        if (force.lengthSquared() > p.maxForce * p.maxForce) force = force.normalize().scale(p.maxForce);
        return force;
    }

    private static Vec3d unit(Vec3d v) {
        return v.lengthSquared() > 1e-8 ? v.normalize() : v;
    }
}
