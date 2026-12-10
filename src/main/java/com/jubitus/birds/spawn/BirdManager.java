package com.jubitus.birds.spawn;

import com.jubitus.birds.flight.ClientBird;

import com.jubitus.birds.config.BirdConfig;
import com.jubitus.birds.sound.BirdCallLimiter;
import com.jubitus.birds.sound.BirdSoundSystem;
import com.jubitus.birds.flight.BirdFlight;
import com.jubitus.birds.flight.Flock;
import com.jubitus.birds.flight.Terrain;
import com.jubitus.birds.flight.SpatialHash;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.*;

public class BirdManager {

    private static final int FILL_TICKS = 200;
    private static final double TELEPORT_DISTANCE = 64.0;
    private static final int FILL_ATTEMPTS = 6;
    private static final int MAX_IDLE_TICKS = 40;

    public static BirdManager INSTANCE;

    private final Map<Long, ClientBird> birdsById = new HashMap<>();
    private final BirdSpawnController spawnController = new BirdSpawnController();
    private final Map<Long, Flock> flocksById = new HashMap<>();
    private final SpatialHash spatial = new SpatialHash(24);

    private final BirdSpawner spawner = new BirdSpawner();

    private WorldClient currentWorld;
    private Terrain terrain;
    private int nextRuntimeEntityId = -100000;
    private Vec3d lastPlayerPos;
    /** Until this tick the whole loaded area is filled, not only its edge: just after joining, changing dimension or teleporting. */
    private long fillUntilTick;
    /** Own counter: the client's world time follows server time packets and can skip values. */
    private long ticks;
    private int frozenRemoved;

    public BirdManager() {
        INSTANCE = this;
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;

        Minecraft mc = Minecraft.getMinecraft();
        World world = mc.world;
        EntityPlayer player = mc.player;



        if (!(world instanceof WorldClient) || player == null) {
            if (!birdsById.isEmpty() || currentWorld != null) {
                clearAllBirds();
            }
            currentWorld = null;
            return;
        }

        WorldClient worldClient = (WorldClient) world;
        if (mc.isGamePaused()) return; // the world is not updated: birds would look frozen

        int dim = worldClient.provider.getDimension();
        if (BirdConfig.isDimensionBlacklisted(dim)) {
            if (!birdsById.isEmpty()) {
                clearAllBirds();
            }
            return;
        }

        long now = ++ticks;
        Vec3d playerPos = player.getPositionVector();
        if (currentWorld != worldClient) {
            clearAllBirds();
            currentWorld = worldClient;
            frozenRemoved = 0;
            fillUntilTick = now + FILL_TICKS;
        } else if (lastPlayerPos != null && playerPos.squareDistanceTo(lastPlayerPos) > TELEPORT_DISTANCE * TELEPORT_DISTANCE) {
            fillUntilTick = now + FILL_TICKS;
        }
        lastPlayerPos = playerPos;

        BirdSoundSystem.tickCleanup();
        terrainFor(worldClient).clear();

        purgeDeadAndOutside(worldClient, player);
        rebuildSpatial();
        tickFlocks(worldClient);
        cleanupFlocks();
        spawnMore(worldClient, player, now);

        BirdSoundSystem.tickCleanup();
    }

    public void clearAllBirds() {
        BirdSoundSystem.stopAll();
        BirdCallLimiter.clearAll();

        if (currentWorld != null) {
            for (ClientBird bird : birdsById.values()) {
                if (bird != null) {
                    currentWorld.removeEntityFromWorld(bird.getEntityId());
                    bird.setDead();
                }
            }
        }

        birdsById.clear();
        flocksById.clear();
        spatial.clear();
        spawnController.resetAllCooldowns();
    }

    /**
     * Removes dead birds, birds past the render distance or over a chunk the client does not have, and birds the world
     * stopped updating (the client parks them in a queue it may never retry).
     */
    private void purgeDeadAndOutside(WorldClient world, EntityPlayer player) {
        double maxDist = Minecraft.getMinecraft().gameSettings.renderDistanceChunks * 16.0 + 16.0;
        double maxDist2 = maxDist * maxDist;

        Iterator<ClientBird> it = birdsById.values().iterator();
        while (it.hasNext()) {
            ClientBird bird = it.next();
            Vec3d p = bird.flight.pos;
            double dx = p.x - player.posX, dz = p.z - player.posZ;
            boolean outside = dx * dx + dz * dz > maxDist2 || !world.isBlockLoaded(new BlockPos(p.x, 0, p.z), false);
            boolean frozen = ++bird.idleTicks > MAX_IDLE_TICKS;
            if (frozen && !outside) frozenRemoved++;
            if (bird.isDead || bird.world != world || outside || frozen) {
                BirdSoundSystem.stopForBird(bird.getId());
                world.removeEntityFromWorld(bird.getEntityId());
                bird.setDead();
                it.remove();
            }
        }
    }

    private void rebuildSpatial() {
        spatial.clear();
        for (ClientBird bird : birdsById.values()) {
            if (bird != null && !bird.isDead) {
                spatial.insert(bird);
            }
        }
    }

    private void tickFlocks(World world) {
        if (flocksById.isEmpty()) return;
        Map<Long, Vec3d[]> sums = new HashMap<>(); // flockId -> {position sum, velocity sum, count}
        for (ClientBird bird : birdsById.values()) {
            if (bird == null || bird.isDead || bird.getFlockId() == 0L) continue;
            Vec3d[] s = sums.computeIfAbsent(bird.getFlockId(), k -> new Vec3d[]{Vec3d.ZERO, Vec3d.ZERO, Vec3d.ZERO});
            s[0] = s[0].add(bird.flight.pos);
            s[1] = s[1].add(bird.flight.vel);
            s[2] = s[2].add(1, 0, 0);
        }
        Terrain t = terrainFor(world);
        for (Map.Entry<Long, Vec3d[]> e : sums.entrySet()) {
            Flock flock = flocksById.get(e.getKey());
            if (flock != null) flock.tick(t, e.getValue()[0].scale(1.0 / e.getValue()[2].x), e.getValue()[1]);
        }
    }

    private void cleanupFlocks() {
        if (flocksById.isEmpty()) return;

        Set<Long> used = new HashSet<>();
        for (ClientBird bird : birdsById.values()) {
            if (bird != null && !bird.isDead && bird.getFlockId() != 0L) {
                used.add(bird.getFlockId());
            }
        }

        flocksById.keySet().removeIf(id -> !used.contains(id));
    }

    /** Fill: up to FILL_ATTEMPTS attempts every half second; otherwise one attempt per second, near the edge. */
    private void spawnMore(WorldClient world, EntityPlayer player, long now) {
        boolean fill = now < fillUntilTick;
        if (now % (fill ? 10 : 20) != 0) return;

        spawnController.begin(birdsById.values(), now, BirdConfig.softTargetBirdsAroundPlayer, BirdConfig.maxBirdsAroundPlayer);
        int viewChunks = Minecraft.getMinecraft().gameSettings.renderDistanceChunks;
        Terrain t = terrainFor(world);
        List<ClientBird> born = new ArrayList<>();
        int attempts = fill ? FILL_ATTEMPTS : 1;
        for (int i = 0; i < attempts; i++) {
            if (!spawnController.allowAttempt(spawner.rng())) break;
            spawner.attempt(world, t, player.posX, player.posZ, viewChunks, fill, spawnController, born, flocksById);
        }
        for (ClientBird bird : born) addBirdToWorld(world, bird);
    }

    private void addBirdToWorld(WorldClient world, ClientBird bird) {
        int runtimeId = nextRuntimeEntityId--;
        if (nextRuntimeEntityId > -1) {
            nextRuntimeEntityId = -100000;
        }

        world.addEntityToWorld(runtimeId, bird);
        birdsById.put(bird.getId(), bird);
    }

    public Flock getFlock(long flockId) {
        return flocksById.get(flockId);
    }

    /** Members of bird's flock within radius, bird included. */
    public List<BirdFlight> flockMates(ClientBird bird, double radius) {
        List<BirdFlight> out = new ArrayList<>();
        for (ClientBird other : spatial.queryRadius(bird.flight.pos, radius)) {
            if (other.getFlockId() == bird.getFlockId()) out.add(other.flight);
        }
        return out;
    }

    /** Ground heights for this world, cached for the current tick. */
    public Terrain terrainFor(World world) {
        if (terrain == null || terrain.world() != world) terrain = new Terrain(world);
        return terrain;
    }

    /** Birds removed because the world stopped updating them while over a loaded chunk, since joining. */
    public int frozenRemovedForDebug() {
        return frozenRemoved;
    }

    public Collection<ClientBird> getAllBirdsForDebug() {
        return birdsById.values();
    }
}