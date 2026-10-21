# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build System

Built with **RetroFuturaGradle (RFG)** targeting Minecraft Forge 1.12.2, Java 8.

```bash
./gradlew runClient       # Launch dev client (primary way to test)
./gradlew build           # Build release JAR
./gradlew runObfClient    # Test with obfuscated names (closer to production)
./gradlew clean           # Clean build outputs
```

There are no automated tests — all testing is done by running the client and observing behavior in-game.

## Architecture Overview

**Client-only mod.** `CommonProxy` is intentionally empty. All logic runs exclusively on the client side. Birds are spawned as runtime entities with negative IDs (starting at -100000) and are never synced to the server.

### Initialization Chain

`JubitusBirds` (@Mod) → `ClientProxy.preInit()`:
- Registers `RenderBird` for `ClientBird` entity class
- Registers `BirdManager` on the Forge event bus
- Installs `ConfigSoundsResourcePack` (runtime sound resource pack via reflection)

`ClientProxy.init()`:
- Calls `BirdSpeciesLoader.loadAllSpecies()` — reads all JSON configs from `config/jubitusbirds/species/`
- Registers in-game commands

### Species System

Each bird species lives entirely in its own directory under `config/jubitusbirds/species/{name}/`:
```
properties.json     # Full species definition (JSON)
textures/           # PNG textures
sounds_single/      # OGG files for solo calls
sounds_flock/       # OGG files for flock calls
```

`BirdSpeciesLoader` reads these at startup (and on `/jubitusbirds reload`), registers textures as Minecraft `ResourceLocation`s, and stores loaded species in `BirdSpeciesRegistry`.

`BirdSpecies` is a ~950-line data container with nested static inner classes (sound views, variation ranges, biome rules, day/night override blocks). It's the single messiest file in the project.

### Spawning

`BirdManager` listens to `TickEvent.ClientTickEvent`. Each tick it:
1. Purges birds that are too far or dead
2. Rebuilds the `SpatialHash` for neighbor lookups
3. Ticks each `Flock`
4. Calls `spawnMore()` to potentially spawn new birds

Spawning is **deterministic and cell-based**: the world is divided into a grid (default 32-block cells). Each cell's content is derived from `worldSeed + cellX + cellZ`, so the same cell always produces the same birds. `FlockSpawner` handles the weighted species selection and flock formation per cell.

`BirdSpawnController` tracks per-species spawn budgets and cooldowns.

### Flight Behavior (ClientBird)

`ClientBird extends EntityLivingBase`. Core movement runs in `tickBird()` (~600 lines):

- **Modes**: `GLIDE` (waypoint following), `CIRCLE` (orbital), `SOAR` (thermal), `SWOOP` (dive). Weighted random transitions.
- **Flocking**: Boids algorithm via `FlockingRules` — cohesion, alignment, separation forces applied to birds sharing the same `flockId`.
- **Steering**: `BirdSteering` limits turn rate, applies noise, handles obstacle avoidance raycasts.
- **Altitude**: Birds maintain a preferred altitude band above the terrain surface.

Neighbor queries use `SpatialHash` (rebuilt every tick by `BirdManager`).

### Rendering

`RenderBird extends RenderLivingBase<ClientBird>` → delegates mesh to `ModelBird`.

Birds are **procedurally generated 3D meshes** lofted from 2D silhouette textures:
1. `BirdSilhouetteCache` extracts the alpha-channel silhouette from a texture PNG
2. `LoftedBirdMesh` builds 3D geometry by lofting the 2D profile along the bird's length
3. `BirdMeshStateCache` caches compiled `BufferBuilder` meshes (keyed by texture + LOD + flap state)

**LOD levels** (0=high to 3=ultra-low): distance thresholds at 32/64/128 blocks with 8-block hysteresis to prevent thrashing.

Wing flapping is sinusoidal per tick; roll angle is derived from current turn rate.

### Sound System

`BirdSoundSystem` manages all bird audio:
- `ConfigSoundsResourcePack` generates a `sounds.json` at runtime and injects itself into Minecraft's default resource pack list **via reflection** (handles both dev field name `defaultResourcePacks` and SRG name `field_110449_ao`).
- Each bird periodically calls `tryPlayCall()`, which picks SINGLE or FLOCK call type, applies environment multipliers (weather, time-of-day, occlusion), enforces `BirdCallLimiter` anti-spam, and plays via the vanilla `SoundHandler`.
- Occlusion raycasts determine muffling. Echo and underwater effects are simulated.
- Optional integration with **SoundPhysics** (`libs/soundphysics-1.1.17.jar`, compile-only dependency).

### Config

Two-layer config system:
- `JubitusBirdsConfig.java` — global settings via Forge `@Config` (spawn borders, master volume, occlusion params, etc.)
- Per-species `properties.json` — all per-species tuning (biome rules, movement weights, flocking parameters, sound tuning, visual params, day/night overrides, weather multipliers)

Config GUI is accessible in-game via Forge's mod config button. `ConfigEventHandler` handles live reloads.

## Key Files to Know

| File | Purpose |
|------|---------|
| `client/ClientBird.java` | Bird entity + all flight logic |
| `client/BirdManager.java` | Spawn/despawn lifecycle, spatial hash, tick loop |
| `species/BirdSpecies.java` | Species data model (complex, many nested classes) |
| `render/RenderBird.java` | Entity renderer |
| `render/ModelBird.java` | Procedural mesh builder + LOD + animation |
| `render/LoftedBirdMesh.java` | Core geometry generation from silhouette |
| `client/sound/BirdSoundSystem.java` | Sound event registration + reflection resource pack injection |
| `client/BirdEnvironment.java` | Weather/biome condition queries used by spawning and sound |

## Mod Metadata

- Mod ID: `jubitusbirds`
- Current version: see `gradle.properties`
- Forge version: 1.12.2 (locked)
- No mixins are currently active (infrastructure exists but `mixins.jubitusbirds.json` is empty)
