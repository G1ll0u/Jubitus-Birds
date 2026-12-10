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
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.*;

public class BirdManager {

    private static final int FILL_TICKS = 200;
    private static final double TELEPORT_DISTANCE = 64.0;
    private static final int FILL_ATTEMPTS = 6;
    /** Past the render distance (where the fog ends) plus this, a bird is removed. */
    private static final double DESPAWN_MARGIN = 32.0;

    public static BirdManager INSTANCE;

    private final Map<Long, ClientBird> birdsById = new HashMap<>();
    private final BirdSpawnController spawnController = new BirdSpawnController();
    private final Map<Long, Flock> flocksById = new HashMap<>();
    private final SpatialHash spatial = new SpatialHash(24);

    private final BirdSpawner spawner = new BirdSpawner();

    private WorldClient currentWorld;
    private Terrain terrain;
    private Vec3d lastPlayerPos;
    /** Until this tick the whole loaded area is filled, not only its edge: just after joining, changing dimension or teleporting. */
    private long fillUntilTick;
    /** Own counter: the client's world time follows server time packets and can skip values. */
    private long ticks;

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
            fillUntilTick = now + FILL_TICKS;
        } else if (lastPlayerPos != null && playerPos.squareDistanceTo(lastPlayerPos) > TELEPORT_DISTANCE * TELEPORT_DISTANCE) {
            fillUntilTick = now + FILL_TICKS;
        }
        lastPlayerPos = playerPos;

        BirdSoundSystem.tickCleanup();
        terrainFor(worldClient).clear();

        purgeDeadAndFar(worldClient, player);
        rebuildSpatial();
        tickFlocks(worldClient);
        cleanupFlocks();
        spawnMore(worldClient, player, now);

        BirdSoundSystem.tickCleanup();
    }

    public void clearAllBirds() {
        BirdSoundSystem.stopAll();
        BirdCallLimiter.clearAll();

        for (ClientBird bird : birdsById.values()) bird.setDead();
        if (currentWorld != null) currentWorld.weatherEffects.removeAll(birdsById.values());

        birdsById.clear();
        flocksById.clear();
        spatial.clear();
        spawnController.resetAllCooldowns();
    }

    /** Removes dead birds and birds past the render distance, where the fog already hides them. */
    private void purgeDeadAndFar(WorldClient world, EntityPlayer player) {
        double maxDist = Minecraft.getMinecraft().gameSettings.renderDistanceChunks * 16.0 + DESPAWN_MARGIN;
        double maxDist2 = maxDist * maxDist;

        Iterator<ClientBird> it = birdsById.values().iterator();
        while (it.hasNext()) {
            ClientBird bird = it.next();
            bird.idleTicks++;
            double dx = bird.flight.pos.x - player.posX, dz = bird.flight.pos.z - player.posZ;
            if (bird.isDead || bird.world != world || dx * dx + dz * dz > maxDist2) {
                BirdSoundSystem.stopForBird(bird.getId());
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

    /**
     * Birds join the world as global entities, like lightning: ticked and drawn wherever they are, loaded chunk or not,
     * and never parked in the client's spawn queue. The world drops them once dead.
     */
    private void addBirdToWorld(WorldClient world, ClientBird bird) {
        if (world.addWeatherEffect(bird)) birdsById.put(bird.getId(), bird);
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

    public Collection<ClientBird> getAllBirdsForDebug() {
        return birdsById.values();
    }
}