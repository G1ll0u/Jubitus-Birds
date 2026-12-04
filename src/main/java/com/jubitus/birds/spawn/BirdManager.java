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

    public static BirdManager INSTANCE;

    private final Map<Long, ClientBird> birdsById = new HashMap<>();
    private final BirdSpawnController spawnController = new BirdSpawnController();
    private final Map<Long, Flock> flocksById = new HashMap<>();
    private final SpatialHash spatial = new SpatialHash(24);

    private WorldClient currentWorld;
    private Terrain terrain;
    private int nextRuntimeEntityId = -100000;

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

        int dim = worldClient.provider.getDimension();
        if (BirdConfig.isDimensionBlacklisted(dim)) {
            if (!birdsById.isEmpty()) {
                clearAllBirds();
            }
            return;
        }

        if (currentWorld != worldClient) {
            clearAllBirds();
            currentWorld = worldClient;
        }

        BirdSoundSystem.tickCleanup();
        terrainFor(worldClient).clear();

        purgeDeadAndFar(worldClient, player);
        rebuildSpatial();
        tickFlocks(worldClient);
        cleanupFlocks();
        spawnMore(worldClient, player);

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

    private void purgeDeadAndFar(WorldClient world, EntityPlayer player) {
        if (birdsById.isEmpty()) return;

        int viewChunks = Minecraft.getMinecraft().gameSettings.renderDistanceChunks;
        double viewBorder = viewChunks * 16.0;
        double despawnDist = viewBorder + BirdConfig.despawnBorderBuffer;
        double despawnDist2 = despawnDist * despawnDist;

        Vec3d cam = new Vec3d(player.posX, player.posY + player.getEyeHeight(), player.posZ);

        Iterator<Map.Entry<Long, ClientBird>> it = birdsById.entrySet().iterator();
        while (it.hasNext()) {
            ClientBird bird = it.next().getValue();
            if (bird == null) {
                it.remove();
                continue;
            }

            if (bird.isDead || bird.world != world) {
                BirdSoundSystem.stopForBird(bird.getId());
                world.removeEntityFromWorld(bird.getEntityId());
                it.remove();
                continue;
            }

            double d2 = bird.flight.pos.squareDistanceTo(cam);
            if (bird.ageTicks > 60 && d2 > despawnDist2) {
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

    private void spawnMore(WorldClient world, EntityPlayer player) {
        int hardCap = BirdConfig.maxBirdsAroundPlayer;
        if (hardCap <= 0) return;
        if (birdsById.size() >= hardCap) return;

        long now = world.getTotalWorldTime();

        spawnController.beginTick(
                world,
                player,
                birdsById,
                now,
                BirdConfig.softTargetBirdsAroundPlayer,
                BirdConfig.maxBirdsAroundPlayer
        );

        long worldSeed = world.getSeed();
        int dim = world.provider.getDimension();
        long window = now / BirdConfig.spawnTimeWindowTicks;

        int cell = BirdConfig.spawnCellSize;
        int px = (int) Math.floor(player.posX);
        int pz = (int) Math.floor(player.posZ);
        int cellX = Math.floorDiv(px, cell);
        int cellZ = Math.floorDiv(pz, cell);

        int radiusCells = BirdConfig.spawnRadiusCells;

        FlockSpawner.SpawnResult sr = FlockSpawner.spawnForCells(
                world,
                player,
                worldSeed,
                dim,
                window,
                cellX,
                cellZ,
                radiusCells,
                spawnController
        );

        flocksById.putAll(sr.flocks);

        for (ClientBird bird : sr.birds) {
            if (bird == null) continue;
            if (birdsById.containsKey(bird.getId())) continue;
            if (birdsById.size() >= hardCap) break;
            addBirdToWorld(world, bird);
        }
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

    public Collection<ClientBird> getAllBirdsForDebug() {
        return birdsById.values();
    }
}