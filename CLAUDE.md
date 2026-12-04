# Jubitus Birds

Client-only Minecraft 1.12.2 Forge mod: decorative birds flying high above the player, procedural 3D bodies lofted from
a PNG silhouette, flocking, per-species calls. Shared rules for all mods: `~/IdeaProjects/CLAUDE.md`.

**Ongoing**: `docs/grand-nettoyage-plan.md` (big cleanup, phase by phase). Read its status before structural work; the
code map below will be rewritten at its end.

## Facts that are easy to get wrong

- Client only: `CommonProxy` is empty, birds are added with `WorldClient.addEntityToWorld` under negative ids, nothing
  is saved or sent. Not in `devenv/deploy.conf` (never deployed to the test server).
- A bird placed over a chunk the client has not loaded is refused by `World.spawnEntity` and parked in
  `WorldClient.entitySpawnQueue`: not ticked, not rendered. `World.getHeight` returns 0 there. `world.isDaytime()` is
  frozen on the client (`skylightSubtracted` is only computed when the `WorldClient` is created).
- Species live in `config/jubitusbirds/species/<folder>/` (`properties.json`, `textures/*.png`, `sounds_single/*.ogg`,
  `sounds_flock/*.ogg`). Bundled ones sit in the jar under `assets/jubitusbirds/species/` and are copied only when the
  folder is missing. Gson ignores unknown JSON keys silently: a misspelled field is just a default.
- Sounds: `ConfigSoundsResourcePack` is injected by reflection into `Minecraft.defaultResourcePacks` and generates
  `sounds.json` from the loaded species.
- Command: `/jubitusbirds reload | playsound <species> [single|flock] | debug` (debug = flying vs stuck birds, day flag).
- Global config: Forge `@Config` in `JubitusBirdsConfig`, copied into `BirdConfig` (both to be replaced by jubiconfig).
- Player text: `assets/jubitusbirds/lang/en_us.lang` (the species editor GUI still has hard-coded English).

## Code map (pre-cleanup)

| Where | What |
|---|---|
| `client/BirdManager` | client tick: purge, spatial hash, flocks, spawn |
| `client/ClientBird` | the entity and all flight logic (modes GLIDE/CIRCLE/SOAR/SWOOP, altitude, calls) |
| `client/util/` | `FlockSpawner` + `spawn/BirdSpawnController` (spawning, budgets), `FlockingRules`, `Flock`, `BirdSteering`, `BirdEnvironment` (weather/time multipliers), `SpatialHash` |
| `species/` | `BirdSpecies` (JSON model + day/night views), loader, registry (species pick per biome), biome resolvers, default extraction |
| `render/` | `RenderBird`, `ModelBird` (LOD), `BirdSilhouetteCache` (PNG → profile), `BirdMeshStateCache` (game mesh), `LoftedBirdMesh` (GUI preview mesh) |
| `client/sound/` | `BirdSoundSystem`, resource pack, call limiter, `BirdCallSound` (occlusion when SoundPhysics is absent) |
| `client/gui/` | species list + JSON editor (mod options button), Forge config screen |
