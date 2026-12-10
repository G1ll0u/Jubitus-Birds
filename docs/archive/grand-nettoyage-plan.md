# Grand nettoyage — Jubitus Birds

**Status (2026-12-04)**: validated by the user; all phases done (archived).

## Goal

Make the mod solid and cheap to work on: one system = one folder, one behaviour = one place, no dead settings,
species files that the code actually reads. Fix what is broken on the way. Prepare (lightly) the move to real
server-side bird entities, and the later rewrite of the in-game species editor.

## Inventory (measured 2026-12-04)

8 453 lines of Java in 42 files. Big ones: `GuiSpeciesEditorScreen` 1 215, `BirdSpecies` 948, `ClientBird` 818,
`BirdSoundSystem` 415, `FlockSpawner` 382. The root `CLAUDE.md` is wrong in several places (`tickBird` is ~160 lines,
not 600; spawning is not cell-placed; default cell is 128 not 32; the reload command is `/jubitusbirdsreload`).

### Bugs (verified in code and in the vanilla source)

| # | Bug | Effect in game |
|---|---|---|
| B1 | `world.isDaytime()` on the client reads `skylightSubtracted`, which `WorldClient` computes once at creation and never updates (only `WorldServer.tick` does) | day/night frozen at login: night species, night overrides and the night sound curve never switch until the world is rejoined |
| B2 | `World.getHeight` returns 0 over chunks the client has not loaded (`EmptyChunk`) | birds spawned or flying over unloaded terrain aim for `0 + altitude`: too low, inside mountains when they arrive |
| B3 | Birds placed over unloaded chunks fail `spawnEntity` and sit in `WorldClient.entitySpawnQueue`: not ticked, `ageTicks` stays 0, so the despawn check (`ageTicks > 60`) never fires. Every bundled species spawns at 90–640 blocks, mostly beyond the loaded area | invisible frozen birds fill the global and per-species caps; few visible birds, pop-in. **To confirm with the phase 0 probe** |
| B4 | Bundled `properties.json` use names the code does not read: `rainSpawnMul`… at root (code: `weather.*`), `soundAntiSpam` (code: `soundSpam`), `movement.modeWeights/soar.thermalStrength/dive` (code: `glideWeight`, `soarWeight`, `swoop`…) | weather and anti-spam tuning ignored (code defaults); SOAR (thermal) and SWOOP (dive) modes never happen |
| B5 | Biome is sampled at the cell centre, but the bird is placed on a ring around the player | a gull can appear over a desert |
| B6 | Spawn multiplier (day/night × weather × time curve) applied twice: in the species weight, then as gate and count | weather/night effect squared |
| B7 | A bird in a flock always steers by the flock heading; its mode (circle, glide waypoint) only changes speed and height. The flock heading is a random walk | flocks never circle, they drift away |
| B8 | Day/night overrides of `scale`, `flapAmplitude`, `flapSpeed` are never read (renderer uses base values) | override does nothing |
| B9 | Sound lookups use sanitized, lower-cased keys as file paths | a species folder or `.ogg` with capitals/spaces is silent on Linux |
| B10 | `/jubitusbirdsplaysound` builds a `ClientBird` with a possibly null species | error in a biome without species |
| B11 | `BirdCallLimiter.clearAll` is never called | call limiter state survives a reload |
| B12 | 9 of 20 bundled species have no texture (raven, desert lark, frigatebird, egret, kingfisher, red-tailed hawk, macaw, skylark, snow bunting); griffon and pigeon have no sounds | skipped at load with a warning; empty folders copied to every player |
| B13 | Defaults are only extracted when the species folder is missing | fixes to bundled species never reach existing players |

### Dead code and duplicates (each re-checked by usage search before deletion)

- Two mesh builders: `LoftedBirdMesh` (GUI preview, `GL_QUADS`) and `BirdMeshStateCache` (game, triangles) — same
  geometry written twice, so the preview can differ from the game.
- Dead: `ClientTextureReloader`, `BirdManager.getAllBirdsForDebug`, `BirdSoundSystem.getSoundsForSpecies` and the
  1-arg `setSpeciesSounds`, `BirdCallType.configRootFolder`, `LoftedBirdMesh.Profile`, `BirdSilhouetteCache.get`,
  `ClientBird.prevYaw/prevPitch/prevRoll`, the flock branch of `FlockSpawner.spawnBird`, `ConfigSoundsResourcePack.detectOggCodec`
  (copy of the loader's), config `despawnDistance`, `BirdConfig.loftBaseThickness/loftCapOffset`.
- Dead species fields: top-level `soundPitch/soundVolume/...` and the legacy day/night sound fields, `soundFadeStart/soundFadePower`
  (vanilla attenuation replaced them), legacy `patternWeightGlide/Circle` beside `movement.*Weight`.
- Two biome systems (`biomeWhitelist/Blacklist` by name, `biomeRules` by type) — both used, kept, but in one block.
- ≥6 copies of `clamp`/`lerp`/`floorDiv`.
- Old-version migrations run at every launch: `deleteOldRootConfig`, `backupAndDeleteOldDefaultSpecies`.
- Two config layers: Forge `@Config` + `BirdConfig` copy.

### Cost hot spots (for later performance work)

~12 `getHeight` calls per bird per tick; `viewForTime` allocates a view (and `sound()` another) on every call, many per
tick per bird; `BirdSilhouetteCache.getOrBuild` copies and hashes settings every frame per bird; spawning loops over
25 cells × all species with biome lookups every tick.

## Decisions taken with the user

- **Real entities later, prepared lightly**: flight logic leaves the entity class (a brain usable by a future server entity);
  no server code or network now.
- **Spawning rewritten simple**: birds are born inside the loaded area near its edge, biome read at the real spawn point;
  cells and time windows removed; global cap, per-species cap and cooldown kept.
- **Species files: new clean format + automatic migration** of the players' old files (backup kept). Bundled species rewritten
  in the new format; the code reads every field the files contain.
- **Global config moves to jubiconfig**; `BirdConfig` disappears; only fields a player would really tune stay.
- **The 9 species without texture stay in the jar, `enabled: false`** (loader stays quiet for disabled species).
- **In-game species editor**: kept working on the new format during this plan, rewritten afterwards in its own plan.
- **Old-version migrations deleted.**
- **Asset rights** (web-sourced textures, sounds of unknown origin): out of this plan, the user handles it; noted under "Later".
- Mod is released: player-visible changes are fine but each is listed under "Visible" and confirmed at its phase.

## Rules for every phase

- Each step ends with `./gradlew build` green and the mod playable; one commit per step, proposed to the user.
- Pure moves change no behaviour. Anything a player can notice is listed under "Visible" and confirmed before coding.
- Each phase ends with the in-game checks that really matter, in priority order.

## Phases (ordered by gain / risk)

### Phase 0 — Probe and docs — status: done

- 0.1 Debug probe: a client command printing live birds (ticked), queued birds (in the spawn queue), per-species counts,
  caps, and the day flag vs the real time of day. Confirms B1 and B3 before anything is rewritten. Decided (user): one
  command `/jubitusbirds reload|playsound|debug`, old names removed. `playsound` no longer builds a dummy bird (fixes B10).
- 0.2 Root `CLAUDE.md` rewritten from the code (wrong lines above removed); memory `project_overview` deleted (duplicates
  `CLAUDE.md`).
Visible: the new command.

### Phase 1 — Independent bug fixes — status: done

One commit per fix: B1 (one `BirdTime.isDay(world)` from the sun position only, weather stays in the weather multipliers), B9, B11.
Visible: day/night now switches live.
Done: `client/util/BirdTime` (vanilla threshold, clear weather); sound files found through a name → file table filled by
the loader; call limiter and flock call spacing also reset on world change (they kept world ticks from the old world).

### Phase 2 — Dead code — status: done

Everything in "Dead code" except the species fields (phase 4) and config (phase 8). Old migrations removed.
Visible: none.
Done. Kept: `BirdManager.getAllBirdsForDebug` (now used by `/jubitusbirds debug`); the flock branch of
`FlockSpawner.spawnBird` goes with the spawner in phase 6.

### Phase 3 — Feature packages — status: done

Pure moves. Proposed tree (root `com.jubitus.birds`): `flight/` (bird entity, steering, flocking, orientation),
`spawn/` (manager lifecycle, spawner, budget, environment), `species/` (model, loader, biomes, migration), `sound/`,
`render/`, `gui/`, `command/`, `util/` (one `BirdMath`: clamp, lerp, floorDiv). `client/util` disappears.
Visible: none.
Done as planned, plus `environment/` (`BirdTime`, `BirdEnvironment`); `BirdManager`, `FlockSpawner`, `BirdSpawnController`
in `spawn/`; `SpatialHash`, `Flock` in `flight/`. Clamping uses `MathHelper.clamp`, grid cells `Math.floorDiv`;
`util/BirdMath` only holds `lerp` and `clamp01`. `BirdSpecies`' NaN-safe clamps wait for phase 4.

### Phase 4 — Species format v2 — status: done

- One schema, one name per setting, grouped blocks (`spawning`, `biomes`, `flight`, `modes`, `flocking`, `sound.single/flock`,
  `weather`, `variation`, `render`, `silhouette`, `day`/`night` overrides). Exact names proposed to the user at the phase.
- `formatVersion` field; `SpeciesMigration` converts v1 files (both the names the code read and the names the bundled
  files used) on load, writes the result, keeps `properties.json.v1.bak`.
- Day/night resolved once into an immutable profile per species (no per-tick allocation); B8 fixed by construction.
- Bundled species rewritten; the 9 without texture shipped `enabled: false`. B13: decide at the phase whether untouched
  bundled species are refreshed on update (proposal: refresh when the player's file still equals the old bundled one).
- Editor defaults and tooltips follow the new names (no redesign).
Visible: weather tuning, anti-spam, thermal soaring and dives start working → in-game check of flight feel.
Done. User choices: names as in `SpeciesProfile`; seconds and blocks/s; untouched copies replaced (B13). Also found:
the old editor saved its defaults into `day`/`night` (day weight 1.0 and altitude 48, night speed and altitude), which
overrode 11 bundled species; the migration drops those exact values (user's choice). `canSpawnAtDay/Night` became
`activity.spawn = 0`; per-species spawn distances were dropped (legacy ring until phase 6); flock size now follows
day/night too. Bogus biome type `"L"` removed from house_sparrow.

### Phase 5 — Flight split — status: done

`ClientBird` becomes a thin shell (vanilla overrides, render accessors). Out of it: `BirdFlight` (modes, steering, altitude,
flocking, no Minecraft entity dependency — the future server entity reuses it), `Terrain` (ground height that knows when
a chunk is not loaded, column cache), `BirdVoice` (call scheduling). B7 fixed (behaviour proposed at the phase).
Visible: flocks circle and turn back; steadier altitude.
Done. B7 (user's choice): a flock owns one `FlightPlan` (mode, waypoint or circle, time left) picked like a lone bird's;
members steer to it, each on a slightly different circle and height, boids keep the spacing. `Terrain` answers NaN over
unloaded chunks and birds keep their last known ground there (flight part of B2). Waypoint reach is now horizontal.

### Phase 6 — Spawning rewrite — status: done

Replaces `FlockSpawner` cells/windows and the ring: spawn point inside the loaded area near its edge (server view distance,
not only the client setting), biome at that point, one environment multiplier (B5, B6), despawn just outside the loaded
area without the age loophole (B2, B3). Runs a few times per second, not every tick.
Visible: more birds actually flying, no pop-in, species match the biome under them → main in-game check of the plan.
Done. Birds are global entities (`addWeatherEffect`): ticked and drawn over unloaded chunks too, no spawn queue (B3;
first try, placing them over loaded chunks only, still left birds frozen and made them vanish at the loaded edge).
`BirdSpawner` replaces `FlockSpawner`: one attempt per second just past the render distance (in the fog), ground taken
from the last loaded chunk on the way (B2), or up to 6 attempts every half second anywhere within it, cooldowns
ignored, for 10 s after joining, changing world or a jump of more than 64 blocks (user's choice). Removed past the
render distance + 32 (`ageTicks` gone). The global entity loop does no frustum culling (phase 7). Birds fade themselves (`ModelBird.fadeAlpha`: in over 1 s,
out over the last quarter of the render distance) instead of relying on the fog, which fog-removing mods disable. Biome at the
spawn point (B5). Environment multiplier applied once, in the species pick, where its missing share means "no bird"
(frequency only, user's choice; B6). 48 / 128 kept; the six cell/window/border options removed (user's choices).

### Phase 7 — Rendering — status: done

One mesh builder for game and GUI preview; no per-frame settings copy; GL state audit of `RenderBird`/`CompiledMesh`
(lighting, cull, texture toggles) — lead for the rare graphic glitches the user sees; `GuiGlStateReset` removed if the
audit makes it useless.
Visible: preview identical to the game; glitches hopefully gone (to watch).
Done. The user's glitches were the yaw wrap (fixed before the phase). `BirdMesh` is the one builder (triangles, flat
normals for shader packs, textured hull + optional coloured core); `Shape` caches LODs and meshes, so no per-frame
settings copy or hash. Head and tail caps were wound inward (culled in game): fixed. The GUI preview's
`glPushAttrib/glPopAttrib` desynced `GlStateManager`'s cache (texture binding, colour...): removed with
`GuiGlStateReset`; the preview draws once with front-face culling (the GUI projection mirrors). Dead
`loftBaseThickness/loftCapOffset` removed. No frustum culling for birds: not needed so far (user: smooth).

### Phase 8 — Config to jubiconfig — status: done

Global settings registered with jubiconfig (shaded, relocated); `BirdConfig` and the Forge GUI factory wiring adapted;
field list pruned with the user. Old `jubitusbirds/jubitusbirds.cfg` values read once if cheap (decide at the phase).
Visible: new config screen; the mod options button still opens the species list (to confirm).
Done. `BirdsConfig` (jubiconfig 2.8.0, client-only) replaces `JubitusBirdsConfig` + `BirdConfig` + `ConfigEventHandler` +
`JubitusMainConfigGui`. User's choices: 4 plain settings (target, max, excluded dimensions, volume) + underwater muffle,
the 9 technical sound settings `@ConfigAdvanced`; old `.cfg` not imported; Mod Options keeps the species list (its
Settings button opens jubiconfig) plus `/jubitusbirds config`. Also `clientSideOnly` + `acceptableRemoteVersions = "*"`.
Birds added to forge-config-lib's `sync-mods.txt`.

### Phase 9 — Sound tidy-up — status: done

`BirdSoundSystem` split (pool registry + `sounds.json` generation / playback throttle); duplicated `.ogg` between
`sounds_single` and `sounds_flock` (same names and sizes) checked and deduplicated if identical; `harrier/textures/*.pxo`
removed from the jar.
Visible: none (smaller jar).
Done. `BirdSoundSystem` split into `BirdSoundRegistry` (pools, files, hearing distance, sounds.json via Gson, pack
injection) and `BirdCallPlayer` (start/stop, throttles). Duplicates: the premise was wrong, single and flock files
mostly differ; only common_tern's 4 flock files and one each for harrier and kestrel equal their single twin, kept
(removing them would need a flock→single fallback for a few hundred kB). The harrier `.pxo` (image editor project)
moved to `art/harrier/`, out of the jar.

### Phase 10 — Wrap-up — status: done

`CLAUDE.md` Code map and single authorities (`BirdTime`, `Terrain`, `BirdFlight`, spawner, species profile), memory
update, version bump, release notes, plan to `docs/archive/`.
Done: version 1.2.0, README rewritten, `docs/changelogs/1.2.0.md` complete, plan archived. No memory to update.

## Later (out of this plan)

- In-game species editor rewrite (sections, sliders, faithful preview).
- Asset rights: list every texture/sound with its source, replace what is not free to use.
- Real server-side bird entities (builds on `BirdFlight`).
- Textures and sounds for the 9 disabled species.
