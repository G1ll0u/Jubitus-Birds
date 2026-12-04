package com.jubitus.birds.flight;

import com.jubitus.birds.environment.BirdEnvironment;
import com.jubitus.birds.species.SpeciesProfile;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

/**
 * What a lone bird or a whole flock is doing: a flight mode, its target and the time left. A flock owns one plan that
 * all its members follow, so the group glides, circles, soars and dives together.
 */
public final class FlightPlan {

    public enum Mode {GLIDE, CIRCLE, SOAR, DIVE}

    /** Horizontal distance at which a glide or dive waypoint counts as reached. */
    private final double reach;
    private final boolean clockwise;

    private Mode mode = Mode.GLIDE;
    private int ticksLeft;
    private int ticksTotal = 1;
    private Vec3d waypoint;
    private Vec3d circleCenter;
    private double circleRadius;

    public FlightPlan(double reach, boolean clockwise) {
        this.reach = reach;
        this.clockwise = clockwise;
    }

    public Mode mode() {
        return mode;
    }

    /** 0 at the start of the mode, 1 at its end. */
    public double progress() {
        return 1.0 - ticksLeft / (double) Math.max(1, ticksTotal);
    }

    /**
     * One tick: a new mode when the current one ends, a new waypoint when it is reached.
     * at/forward: the bird's (or the flock's average) position and heading; ground: last known ground under it.
     */
    public void tick(Terrain terrain, SpeciesProfile p, Random rng, Vec3d at, Vec3d forward, double ground) {
        if (--ticksLeft <= 0) {
            choose(terrain, p, rng, at, forward, ground);
        } else if ((mode == Mode.GLIDE || mode == Mode.DIVE) && horizontalDist2(at, waypoint) < reach * reach) {
            pickWaypoint(terrain, p, rng, at, forward, ground);
        }
    }

    public void choose(Terrain terrain, SpeciesProfile p, Random rng, Vec3d at, Vec3d forward, double ground) {
        SpeciesProfile.Modes m = p.modes;
        double wG = m.glide.weight, wC = m.circle.weight, wS = m.soar.weight, wD = m.dive.weight;

        if (BirdEnvironment.isStorm(terrain.world())) {
            wS = 0.0;
            wD = 0.0;
            wG += 0.35;
        } else if (BirdEnvironment.isRain(terrain.world())) {
            wS *= 0.25;
            wD *= 0.35;
        }
        double sum = wG + wC + wS + wD;
        if (sum <= 1.0E-9) {
            wG = 1.0;
            sum = 1.0;
        }

        double r = rng.nextDouble() * sum;
        SpeciesProfile.Mode settings;
        if ((r -= wG) < 0.0) {
            mode = Mode.GLIDE;
            settings = m.glide;
        } else if ((r -= wC) < 0.0) {
            mode = Mode.CIRCLE;
            settings = m.circle;
        } else if (r - wS < 0.0) {
            mode = Mode.SOAR;
            settings = m.soar;
        } else {
            mode = Mode.DIVE;
            settings = m.dive;
        }
        ticksLeft = ticksTotal = Math.max(1, SpeciesProfile.pickTicks(settings.duration, rng));

        if (mode == Mode.CIRCLE || mode == Mode.SOAR) {
            circleRadius = SpeciesProfile.pick(mode == Mode.CIRCLE ? m.circle.radius : m.soar.radius, rng);
            double ang = rng.nextDouble() * Math.PI * 2.0;
            circleCenter = new Vec3d(at.x + Math.cos(ang) * circleRadius, at.y, at.z + Math.sin(ang) * circleRadius);
        } else {
            pickWaypoint(terrain, p, rng, at, forward, ground);
        }
    }

    private void pickWaypoint(Terrain terrain, SpeciesProfile p, Random rng, Vec3d at, Vec3d forward, double ground) {
        boolean dive = mode == Mode.DIVE;
        double dist = dive ? 120.0 + rng.nextDouble() * 180.0 : 80.0 + rng.nextDouble() * 140.0;
        double spread = Math.toRadians(dive ? 35.0 : 50.0);
        double ang = Math.atan2(forward.z, forward.x) + (rng.nextDouble() - 0.5) * spread;

        double wx = at.x + Math.cos(ang) * dist;
        double wz = at.z + Math.sin(ang) * dist;
        double gy = terrain.groundY(wx, wz, ground);

        SpeciesProfile.Flight f = p.flight;
        double above = dive
                ? Math.max(f.altitude[0], f.preferredAltitude * 0.6)
                : f.preferredAltitude - 15.0 + rng.nextDouble() * 30.0;
        waypoint = new Vec3d(wx, gy + MathHelper.clamp(above, f.altitude[0], f.altitude[1]), wz);
    }

    /**
     * Direction this plan asks for from pos, or null before the first choice.
     * radiusScale spreads flock members over slightly different circles.
     */
    public Vec3d steer(Vec3d pos, double radiusScale) {
        if (mode == Mode.GLIDE || mode == Mode.DIVE) {
            if (waypoint == null) return null;
            Vec3d to = waypoint.subtract(pos);
            return to.lengthSquared() < 1.0E-6 ? null : to.normalize();
        }
        if (circleCenter == null) return null;

        Vec3d radial = new Vec3d(circleCenter.x - pos.x, 0, circleCenter.z - pos.z);
        double dist = radial.length();
        radial = dist < 1.0E-3 ? new Vec3d(1, 0, 0) : radial.scale(1.0 / dist);

        Vec3d tangent = clockwise ? new Vec3d(-radial.z, 0, radial.x) : new Vec3d(radial.z, 0, -radial.x);
        double err = circleRadius * radiusScale - dist;
        return tangent.add(radial.scale(-err * 0.02)).normalize();
    }

    private static double horizontalDist2(Vec3d a, Vec3d b) {
        if (b == null) return 0.0;
        double dx = a.x - b.x, dz = a.z - b.z;
        return dx * dx + dz * dz;
    }
}
