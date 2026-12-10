package com.jubitus.birds.flight;

import com.jubitus.birds.environment.BirdEnvironment;
import com.jubitus.birds.species.SpeciesProfile;
import com.jubitus.birds.util.BirdMath;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;

import java.util.List;
import java.util.Random;

/**
 * How one bird moves: heading, altitude, speed and banking, following its own plan or its flock's.
 * Knows nothing of entities, so a future server-side bird can reuse it.
 */
public final class BirdFlight {

    private static final double MAX_CLIMB_PER_TICK = 0.20;
    private static final double COLLISION_BUFFER = 1.0;
    private static final double MAX_UP = 0.06;
    private static final double MAX_UP_LOW = 0.09;
    private static final double MAX_DOWN = 0.06;

    public final BirdOrientation orientation = new BirdOrientation();

    public Vec3d pos;
    public Vec3d vel;

    private final long seed;
    private final Random rng;
    private final double speedMul;
    private final FlightPlan ownPlan;
    /** This bird's spread around a flock's shared circle and altitude. */
    private final double radiusScale;
    private final double altitudeOffset;

    private long altitudeSeed;
    private Vec3d forward;
    private Vec3d lastForwardXZ = new Vec3d(0, 0, 1);
    private double smoothVy;
    /** Ground under the bird when last known: used over chunks that are not loaded. */
    private double ground = Double.NaN;

    public BirdFlight(long seed, Vec3d startPos, Vec3d dir, double speed, double speedMul) {
        this.seed = seed;
        this.altitudeSeed = seed;
        this.rng = new Random(seed * 31L + 7L);
        this.speedMul = speedMul;
        this.ownPlan = new FlightPlan(4.0, (seed & 1L) == 0L);
        this.radiusScale = 0.85 + 0.30 * ((seed >>> 8) & 255L) / 255.0;
        this.altitudeOffset = -5.0 + 10.0 * ((seed >>> 16) & 255L) / 255.0;
        this.pos = startPos;
        this.forward = dir.normalize();
        this.vel = forward.scale(speed);
    }

    /** Chooses the first mode and lifts the bird to its minimum height. */
    public void start(Terrain terrain, SpeciesProfile v) {
        ground = terrain.groundY(pos.x, pos.z, pos.y - v.flight.preferredAltitude);
        ownPlan.choose(terrain, v, rng, pos, forward, ground);
        double minY = ground + v.flight.altitude[0];
        if (pos.y < minY) pos = new Vec3d(pos.x, minY, pos.z);
    }

    /** Flock members share the flock's altitude band (each with its own offset). */
    public void joinFlock(long flockId) {
        this.altitudeSeed = flockId;
    }

    /**
     * One tick. flockPlan null = lone bird following its own plan; mates = flock members nearby (may be empty).
     */
    public void tick(Terrain terrain, SpeciesProfile v, FlightPlan flockPlan, List<BirdFlight> mates) {
        boolean inFlock = flockPlan != null;
        double g = terrain.groundY(pos.x, pos.z);
        if (!Double.isNaN(g)) ground = g;
        else if (Double.isNaN(ground)) ground = pos.y - v.flight.preferredAltitude;

        FlightPlan plan = inFlock ? flockPlan : ownPlan;
        if (!inFlock) ownPlan.tick(terrain, v, rng, pos, forward, ground);

        boolean storm = BirdEnvironment.isStorm(terrain.world());
        boolean rain = !storm && BirdEnvironment.isRain(terrain.world());

        // heading
        Vec3d desiredDir = plan.steer(pos, inFlock ? radiusScale : 1.0);
        if (desiredDir == null) desiredDir = forward;
        if (!mates.isEmpty()) {
            Vec3d boids = FlockingRules.steer(this, mates, v.flocking);
            if (boids.lengthSquared() > 1.0E-8) desiredDir = desiredDir.add(boids).normalize();
        }

        double noise = v.flight.wobble * (inFlock ? 0.20 : 1.0) * (storm ? 0.60 : rain ? 0.80 : 1.0);
        desiredDir = desiredDir.add(
                (rng.nextDouble() - 0.5) * noise,
                (rng.nextDouble() - 0.5) * (noise * 0.3),
                (rng.nextDouble() - 0.5) * noise
        ).normalize();

        double maxTurnDeg = v.flight.turnDegPerTick() * (storm ? 0.85 : 1.0);
        forward = BirdSteering.limitTurnXZ(forward, desiredDir, Math.toRadians(maxTurnDeg));

        // altitude
        double requiredMinY = requiredMinY(terrain, pos, 34.0) + v.flight.altitude[0];
        double targetY = targetY(terrain.world().getTotalWorldTime(), v, inFlock, storm, rain);
        double safeTargetY = (pos.y < requiredMinY + 10.0) ? Math.max(targetY, requiredMinY + 4.0) : targetY;

        double maxUp = (pos.y < requiredMinY) ? MAX_UP_LOW : MAX_UP;
        double desiredVy = MathHelper.clamp((safeTargetY - pos.y) * v.flight.altitudeResponse, -MAX_DOWN, maxUp);

        if (plan.mode() == FlightPlan.Mode.SOAR) {
            desiredVy += v.modes.soar.climbPerTick();
        } else if (plan.mode() == FlightPlan.Mode.DIVE) {
            SpeciesProfile.DiveMode dive = v.modes.dive;
            desiredVy = plan.progress() < 0.65
                    ? Math.min(desiredVy, -dive.diveRatePerTick())
                    : Math.max(desiredVy, dive.pullUpRatePerTick());
            if (pos.y < ground + Math.max(v.flight.altitude[0], dive.minAltitude)) desiredVy = Math.max(desiredVy, 0.02);
        }

        Vec3d avoid = obstacleAvoidance(terrain);
        if (avoid != null) {
            forward = BirdSteering.limitTurnXZ(forward, avoid, Math.toRadians(v.flight.turnDegPerTick() * 1.25));
            if (pos.y < requiredMinY + 6.0) desiredVy = Math.max(desiredVy, 0.015);
        }

        smoothVy = BirdMath.lerp(smoothVy, desiredVy, 0.06);
        double vy = MathHelper.clamp(smoothVy, -MAX_DOWN, maxUp);

        // speed
        double weatherMul = storm ? 0.85 : rain ? 0.93 : 1.0;
        double minSp = v.flight.minSpeedPerTick() * speedMul * weatherMul;
        double maxSp = v.flight.maxSpeedPerTick() * speedMul * weatherMul;
        double targetSpeed;
        switch (plan.mode()) {
            case CIRCLE:
                targetSpeed = BirdMath.lerp(minSp, maxSp, 0.35);
                break;
            case SOAR:
                targetSpeed = BirdMath.lerp(minSp, maxSp, 0.45) * v.modes.soar.speedMul;
                break;
            case DIVE:
                targetSpeed = BirdMath.lerp(minSp, maxSp, 0.75) * v.modes.dive.speedMul;
                break;
            default:
                targetSpeed = BirdMath.lerp(minSp, maxSp, 0.65);
        }
        double speed = BirdMath.lerp(vel.length(), targetSpeed, 0.03);

        Vec3d horiz = new Vec3d(forward.x, 0, forward.z);
        if (horiz.lengthSquared() < 1.0E-6) horiz = new Vec3d(1, 0, 0);
        horiz = horiz.normalize().scale(speed);
        vel = new Vec3d(horiz.x, vy, horiz.z);

        // banking
        Vec3d fNow = new Vec3d(forward.x, 0, forward.z);
        if (fNow.lengthSquared() > 1.0E-6) fNow = fNow.normalize();
        double cross = lastForwardXZ.x * fNow.z - lastForwardXZ.z * fNow.x;
        orientation.setTargetRoll((float) MathHelper.clamp(-cross * 55.0, -35.0, 35.0), 3.0f);
        orientation.updateFromVelocity(vel, 6.0f, 4.0f, 3.0f);
        lastForwardXZ = fNow;

        // never go through the ground
        Vec3d next = pos.add(vel);
        double requiredNext = requiredMinY(terrain, next, 26.0) + v.flight.altitude[0] + COLLISION_BUFFER;
        if (next.y < requiredNext) {
            double lift = Math.min(requiredNext - next.y, MAX_CLIMB_PER_TICK);
            next = new Vec3d(next.x, next.y + lift, next.z);
            smoothVy = Math.max(smoothVy, lift);
        }
        pos = next;
    }

    /** Highest ground under and ahead of at, up to lookAhead blocks along the heading. */
    private double requiredMinY(Terrain terrain, Vec3d at, double lookAhead) {
        Vec3d f = new Vec3d(forward.x, 0, forward.z);
        f = f.lengthSquared() < 1.0E-6 ? new Vec3d(0, 0, 1) : f.normalize();
        double gMax = -1.0E9;
        for (double d = 0; d <= lookAhead; d += (d < 18 ? 6 : 8)) {
            gMax = Math.max(gMax, terrain.groundY(at.x + f.x * d, at.z + f.z * d, ground));
        }
        return gMax;
    }

    private double targetY(long worldTime, SpeciesProfile v, boolean inFlock, boolean storm, boolean rain) {
        SpeciesProfile.Flight f = v.flight;
        double band = BirdMath.lerp(f.preferredAltitude - 20, f.preferredAltitude + 20, pseudoNoise01(worldTime));
        if (inFlock) band += altitudeOffset;
        double above = MathHelper.clamp(band, f.altitude[0], f.altitude[1]);
        if (storm) above *= 0.70;
        else if (rain) above *= 0.85;
        return ground + MathHelper.clamp(above, f.altitude[0], f.altitude[1]);
    }

    private Vec3d obstacleAvoidance(Terrain terrain) {
        RayTraceResult hit = terrain.world().rayTraceBlocks(pos, pos.add(forward.scale(16.0)), false, true, false);
        if (hit == null || hit.typeOfHit != RayTraceResult.Type.BLOCK) return null;
        boolean left = (seed & 2L) == 0L;
        Vec3d side = left ? new Vec3d(-forward.z, 0, forward.x) : new Vec3d(forward.z, 0, -forward.x);
        return forward.add(side.scale(0.8)).normalize();
    }

    /** Slowly changing 0..1 value: the altitude band drifts every two seconds. */
    private double pseudoNoise01(long worldTime) {
        long x = altitudeSeed ^ ((worldTime / 40L) * 0x9E3779B97F4A7C15L);
        x ^= (x >>> 33);
        x *= 0xff51afd7ed558ccdL;
        x ^= (x >>> 33);
        return (x & 0xFFFFL) / (double) 0xFFFFL;
    }
}
