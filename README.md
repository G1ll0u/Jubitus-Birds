## Jubitus Birds

**Downloads** : https://www.curseforge.com/minecraft/mc-mods/jubitus-birds

Client-only Minecraft 1.12.2 Forge mod: birds flying in the sky around you, purely decorative. Not needed on the
server, and you can join servers that don't have it.

- 11 species (swallow, swift, sparrow, pigeon, crow, gull, tern, kestrel, harrier, golden eagle, griffon vulture), each
  in its own biomes, at its own height and time of day.
- 3D bodies built from each species' texture, flapping wings, flocks that glide, circle, climb on thermals and dive
  together.
- Calls per species, alone or in flocks, muffled behind walls and underwater (Sound Physics is used when installed).
- Birds fade in and out at the edge of your view, with or without fog-removing mods (Distant Horizons...).
- Works with OptiFine; should work with shaders.

https://github.com/user-attachments/assets/c9b12ca7-5c71-4bfd-8111-ad692b8ce9eb

### Settings

- **Mod Options → Jubitus Birds** opens the species list; its **Settings** button opens the global settings (how many
  birds, dimensions without birds, volume...). `/jubitusbirds config` opens them too.
- Each species is a folder in `config/jubitusbirds/species/<name>/`: `properties.json` (spawning, biomes, flight, calls,
  weather, day/night differences), `textures/*.png`, `sounds_single/*.ogg`, `sounds_flock/*.ogg`. Edit it in game from
  the species list or with any text editor, then `/jubitusbirds reload`. Copy a folder to make a new species.
- Bundled species you never edited are updated with the mod; edited ones are kept.

### Commands

`/jubitusbirds config | reload | playsound <species> [single|flock] | debug`
