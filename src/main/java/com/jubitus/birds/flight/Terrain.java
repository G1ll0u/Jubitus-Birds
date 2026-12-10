package com.jubitus.birds.flight;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Map;

/**
 * Ground height that knows when a chunk is not loaded: World.getHeight answers 0 there, which pulled birds down to
 * the bottom of the world. Columns are cached until the next clear(), once per client tick.
 */
public final class Terrain {

    private static final int UNKNOWN = Integer.MIN_VALUE;

    private final World world;
    private final Map<Long, Integer> heights = new HashMap<>();

    public Terrain(World world) {
        this.world = world;
    }

    public World world() {
        return world;
    }

    public void clear() {
        heights.clear();
    }

    /** Height of the top block, or NaN when the chunk is not loaded. */
    public double groundY(double x, double z) {
        int ix = (int) Math.floor(x);
        int iz = (int) Math.floor(z);
        long key = ((long) ix << 32) ^ (iz & 0xFFFFFFFFL);
        Integer h = heights.get(key);
        if (h == null) {
            h = world.isBlockLoaded(new BlockPos(ix, 0, iz), false) ? world.getHeight(ix, iz) : UNKNOWN;
            heights.put(key, h);
        }
        return h == UNKNOWN ? Double.NaN : h;
    }

    public double groundY(double x, double z, double fallback) {
        double g = groundY(x, z);
        return Double.isNaN(g) ? fallback : g;
    }
}
