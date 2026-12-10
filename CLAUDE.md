# Jubitus Birds

Client-only Minecraft 1.12.2 Forge mod: decorative birds flying high above the player, procedural 3D bodies lofted from
a PNG silhouette, flocking, per-species calls. Shared rules for all mods: `~/IdeaProjects/CLAUDE.md`.

History of the 1.2.0 cleanup and ideas for later: `docs/archive/grand-nettoyage-plan.md` ("Later" section).

Player-visible changes go into `docs/changelogs/<version>.md` (format of Travellers' `docs/release-notes/b0.7.5.md`).

## Facts that are easy to get wrong

- Client only: `CommonProxy` is empty, birds are global entities (`World.addWeatherEffect`, like lightning: ticked and
  drawn whether their chunk is loaded or not, never in the client spawn queue), nothing is saved or sent. Not in
  `devenv/deploy.conf` (never deployed to the test server).
- Over a chunk the client has not loaded, `World.getHeight` returns 0 (`Terrain` answers NaN), a normal entity is
  neither ticked nor drawn, and `isBlockLoaded` is false at any y ≥ 256. `world.isDaytime()` is
  frozen on the client (`skylightSubtracted` is only computed when the `WorldClient` is created).
- Species live in `config/jubitusbirds/species/<folder>/` (`properties.json`, `textures/*.png`, `sounds_single/*.ogg`,
  `sounds_flock/*.ogg`). `properties.json` is format 2 (`SpeciesProfile`: seconds, blocks/s, `[min, max]` ranges;
  `day`/`night` blocks override any field except `biomes`/`silhouette`). Older files are converted on load
  (`SpeciesMigration`, backup `properties.json.v1.bak`). Gson ignores unknown keys silently: a misspelled field is
  just a default.
- Bundled species sit in the jar under `assets/jubitusbirds/species/`. A player's copy is replaced on update only if
  untouched: its hash matches `.bundled.sha256` (written at install) or `released_species.txt` (all 1.x copies).
- Sounds: `ConfigSoundsResourcePack` is injected by reflection into `Minecraft.defaultResourcePacks` and generates
  `sounds.json` from the loaded species.
- Command: `/jubitusbirds config | reload | playsound <species> [single|flock] | debug` (debug = flying vs frozen birds, day flag).
- `@Mod(clientSideOnly = true, acceptableRemoteVersions = "*")`: never loaded on a dedicated server (a client
  could already join servers without it).
- Global config: `BirdsConfig` (jubiconfig, client-only, shaded and relocated to `com.jubitus.jubitusbirds.shadow.jubiconfig`;
  files `config/jubitusbirds/jubitusbirds_*.properties`). Read its fields directly, they are edited live. The Mod Options
  button opens the species list, whose Settings button opens jubiconfig; `/jubitusbirds config` too.
- Player text: `assets/jubitusbirds/lang/en_us.lang` (the species editor GUI still has hard-coded English).

## One place for each answer

- Day or night: `BirdTime.isDay(world)`. Weather and time-of-day multipliers: `BirdEnvironment` (applied once).
- Ground height: `Terrain` (per-tick cache, NaN over unloaded chunks); never `World.getHeight` directly.
- Bird movement: `BirdFlight` (no Minecraft entity code; a future server entity reuses it). `ClientBird` only wires it.
- Where and when birds appear or leave: `BirdSpawner` + `BirdSpawnController`, removal in `BirdManager`.
- Species settings: `SpeciesProfile` (the file model, defaults in its fields); `BirdSpecies.profile(isDay)` per tick.
- Bird body: `BirdMesh`, for the game and the editor preview.

## Code map

| Where | What |
|---|---|
| `flight/` | `ClientBird` (thin entity), `BirdFlight` (movement, no entity code), `FlightPlan` (mode + target, shared by a flock), `Flock`, `Terrain` (ground height, NaN when unloaded), `BirdVoice` (calls), boids |
| `spawn/` | `BirdManager` (client tick: purge, flocks, spawn), `BirdSpawner` (edge of the loaded area, fill after arrival), `BirdSpawnController` (soft target, caps, cooldowns) |
| `environment/` | `BirdTime` (day flag), `BirdEnvironment` (weather/time multipliers, applied once) |
| `species/` | `SpeciesProfile` (file model), `BirdSpecies` (loaded species: day/night profiles, textures, biome sets), migration, loader, registry (species pick per biome), biome resolvers, default extraction |
| `render/` | `RenderBird`, `ModelBird` (LOD, fade), `BirdSilhouetteCache` (PNG → `SilhouetteProfile`; each `Shape` caches its LODs and meshes), `BirdMesh` (the one body builder, game and GUI preview) |
| `sound/` | `BirdSoundRegistry` (pools, files, sounds.json), `BirdCallPlayer` (start/stop, throttles), resource pack, call limiter, `BirdCallSound` (occlusion when SoundPhysics is absent) |
| `gui/` | species list (Mod Options button) + JSON editor, turntable preview |
