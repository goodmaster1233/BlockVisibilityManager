# Block Visibility Manager

A **client-side** NeoForge mod for Minecraft **1.21.1** that hides any block type - vanilla or modded - from rendering
on your client, without changing the world. Hidden blocks keep their collision, behaviour and interactions; only your
client stops drawing them. Neighbouring blocks render their exposed faces correctly, so hiding a block never leaves an
x-ray hole or a dark smudge behind.

- Minecraft 1.21.1, NeoForge 21.1.x, Java 21
- Client only - not needed (and not used) on servers; works in singleplayer and on any server
- Vanilla renderer and **Sodium** (0.6.x / 0.8.x for NeoForge) supported; **Iris** works through Sodium

---

## Installation

1. Install NeoForge for Minecraft 1.21.1 (21.1.x).
2. Copy `blockvisibilitymanager-neoforge-1.21.1-1.0.0.jar` into your `.minecraft/mods` folder.
3. Start the game. Nothing is hidden until you choose to hide something (the default profile is empty).

Optional: Sodium and/or Iris can be installed alongside; they are detected automatically and are never required.

## Keybinds

All keybinds are listed under **Options > Controls > Key Binds > Block Visibility Manager** and can be rebound there.

| Action | Default key |
| --- | --- |
| Open Block Visibility Manager | `B` |
| Toggle all visibility modifications (pause / resume) | `N` |
| Toggle visibility of the targeted block type | `H` |

The targeted-block toggle works on the whole block type of the block under your crosshair (e.g. every `minecraft:stone`).
Because hidden blocks keep their shape, you can still aim at a hidden block and press the key again to show it.
The manager can also be opened from the NeoForge **Mods** list ("Config" button).

## The manager screen

**Top row - profiles:** pick the active profile from the drop-down, or **New**, **Rename**, **Copy** (duplicate),
**Delete**, **Import**, **Export**.

**Left panel - Available Blocks:** every block in the block registry, including modded blocks and blocks without an
inventory item (those are shown with their 3D block model, fluids with their bucket). Each row shows the icon,
localized name, registry ID, source mod and current status (`Visible`, `Hidden`, `Paused`, `Listed`).

- Search by name or registry ID; add `@modname` to the search to filter by mod (e.g. `leaves @minecraft`).
- **Mod** drop-down: show only one mod/namespace. **Show**: All / Visible / Hidden. **Sort**: Name A-Z, Name Z-A, ID, Mod.
- Click rows to select several blocks (Shift+click selects a range, Ctrl+A selects all filtered rows).
  **Hide Selected** hides them. Double-click a row to hide/show that single block immediately.

**Right panel - Hidden Blocks** (the entries of the active profile):

- Each entry has its icon, name, ID, a **Hidden/Shown** toggle and a **x** remove button.
- **Restore Selected** / **Restore All** make entries visible again but keep them in the list (re-hide with the toggle).
- **Clear List** removes every entry (asks for confirmation).
- **Modifications: ON/OFF** temporarily disables or re-enables all visibility changes without touching your profiles.
- Entries for blocks that are not installed (e.g. from another modpack) are kept, marked *Not installed*, and ignored.

GUI icons always stay visible, even for blocks that are hidden in the world.

## Profiles, import and export

Profiles are independent lists of hidden blocks (for example *Landscaping*, *Building*, *Redstone*, *Default*).
Switching profiles updates the world immediately.

- **Export** writes the active profile to `config/blockvisibilitymanager/profiles/<name>.json`.
- **Import** lists the JSON files in that folder (with an *Open Folder* button). You can also drag & drop `.json`
  files onto the manager screen. Imported profiles are renamed automatically if the name is taken.

Profile file format:

```json
{
  "type": "blockvisibilitymanager:profile",
  "formatVersion": 1,
  "name": "Landscaping",
  "blocks": {
    "minecraft:moss_block": { "opacity": 0, "enabled": true },
    "minecraft:azalea_leaves": { "opacity": 0, "enabled": true }
  }
}
```

A plain JSON array of block IDs (`["minecraft:stone", "minecraft:dirt"]`) is also accepted on import.

## Configuration file

`config/blockvisibilitymanager/config.json` is created on first start and saved automatically (debounced, plus on
closing the screen and on game exit; writes are atomic). It stores the hidden block IDs per profile, the per-entry
toggle states, the global on/off switch, all profiles, the last selected profile and GUI preferences (sort, filters,
last search). Invalid entries are skipped with a log warning; a config that cannot be parsed is backed up as
`config.broken-<time>.json` and replaced with defaults.

`opacity` is stored as a percentage (0 = invisible, 100 = visible). This version renders 0 % and 100 % only; see
*Future: transparency* below.

## How it works

- **Chunk meshes:** both the vanilla section compiler and Sodium build chunk meshes from a per-rebuild snapshot of the
  world (`RenderChunkRegion` / Sodium's `LevelSlice`). The mod filters that snapshot so a hidden block reads as air
  (or as its fluid, if it was waterlogged). Because face culling, ambient occlusion, the cave-culling visibility graph
  and block-entity collection all read the same snapshot, neighbouring faces are drawn, hidden blocks cast no AO and
  culling between visible blocks is unchanged. The real client and server world data is never modified.
- **Lighting:** opaque blocks store no light inside them, so the faces exposed by hiding them would be sampled as
  pitch black. For hidden positions the snapshot reports the light the position would have if it were air (sky light
  falls straight through hidden columns, otherwise brightest neighbour - 1, looking one extra step through hidden
  neighbours). Light data itself is not changed.
- **Everything else:** block entity renderers (chests, signs, banners, modded BERs), the selection outline, the
  block-breaking overlay, break/hit/block-state particles, client-side ambient effects (`animateTick`), falling block
  entities, entity shadows on hidden blocks and the "inside a block" screen overlay are suppressed for hidden blocks.
- **Live updates:** a change re-meshes only the chunk sections that actually contain an affected block (checked via
  the section palette), plus a neighbouring section only where the block touches the shared boundary. Requests are
  coalesced once per tick. No restart, rejoin or resource reload is needed.
- **Performance:** the render mode is a byte field stored on each `Block` object, so the check inside chunk meshing is
  one field read. With nothing hidden, or with modifications paused, each hook exits after a single volatile read.
  The GUI indexes the registry once (per language), keeps pre-sorted lists and only draws visible rows.

## Compatibility

Everything below was verified with the automated in-game test (`devtest/SelfTest.java`: builds a test scene, hides
and restores blocks through the real manager/GUI, takes screenshots and runs functional checks) on NeoForge 21.1.267.

| Setup | Result |
| --- | --- |
| Vanilla renderer | All checks pass; screenshots reviewed |
| Sodium 0.6.13 | All checks pass; LevelSlice hooks active |
| Sodium 0.8.13 | All checks pass (run together with Iris 1.8.14-beta.1) |
| Iris 1.8.12 + Sodium 0.6.13, Complementary Reimagined r5.10 shaders on | All checks pass; hidden blocks are absent from both the terrain and the shadow pass |
| Iris 1.8.14-beta.1 + Sodium 0.8.13, Complementary Reimagined r5.10 shaders on | All checks pass |
| Farmer's Delight 1.3.4 (modded full blocks, crops, blocks with block entities) | All checks pass; modded blocks listed under their mod name |
| Release jar installed in `mods/` (not the dev classpath) | All checks pass (access transformer, mixins and metadata work outside the dev environment) |
| Multiplayer: vanilla 1.21.1 dedicated server with no mods | All checks pass; no kicks or protocol errors |

Blocks covered by the test: moss block, azalea leaves, flowering azalea leaves, glass, stone, grass block, chest,
oak fence (connected), oak stairs (several facings/halves/shapes), a waterlogged fence (water stays visible), ores
inside a hidden stone volume, oak sign, and the Farmer's Delight blocks above. Checks include: neighbouring faces are
drawn and lit normally (measured screen luminance), world data unchanged, player still stands on hidden blocks,
hidden chest still opens, ray tracing / targeted-block keybind, no outline, no crack overlay on hidden blocks (cracks
still cover exposed faces of visible neighbours), break/hit particles suppressed, pause/resume, profile switching,
duplicate/rename/delete/import/export, config persistence across a restart, corrupt-config recovery, GUI search,
multi-select and "Hide Selected", and the keybind category in the Controls menu.

Sodium is supported through the `LevelSlice` methods that every chunk-meshing read goes through; they are identical in
0.6.13 and 0.8.13. If a future Sodium version changes them, the hooks are skipped instead of crashing, an error is
logged and the manager screen shows a warning. Resource packs need nothing special: hiding works on block types, not
on models or textures, and a resource reload simply rebuilds chunks with the hooks in place. Mods that replace the
chunk renderer with something other than vanilla or Sodium (e.g. Embeddium) are not supported.

### Multiplayer

The mod is declared client-only (`@Mod(dist = CLIENT)`), registers no network channels and only touches client
classes, so servers never see it and do not need it. Verified by joining an unmodified vanilla 1.21.1 dedicated server
and running the full in-game test there (hiding, pausing, profile switching, standing on hidden blocks, opening a
hidden chest, GUI): all checks passed, and the server logged no errors. To repeat it: start any server without the
mod, then `./gradlew runClient -Pbvm_selftest=multiplayer -Pbvm_quickplay=127.0.0.1:25565`.

### Performance (measured)

Dev client, vanilla renderer, normal terrain, render distance 12 (`perf` scenario):

| Measurement | Result |
| --- | --- |
| Render-filter cost per block-state read during meshing | 0.41 ns inactive, ~1.1 ns active, ~2.1 ns when the block is hidden |
| Full rebuild, nothing hidden | 346 ms (296 sections) |
| Full rebuild, 5 foliage types hidden | 346 ms (292 sections) |
| Full rebuild, 10 terrain types hidden (x-ray) | 556 ms for 990 sections (3.3x more sections are visible); 5.4 s on the very first run including warm-up |
| Hiding 2 leaf types | 264 of 791 sections re-meshed; the scan of all loaded chunks took 8 ms in total, spread over ticks in ~3 ms slices |

## Known limitations

- Light emitted by a hidden block (e.g. hidden glowstone) still lights its surroundings - light is world data.
- The lighting estimate for hidden positions looks a bounded distance through hidden blocks (up to 16 blocks straight
  up for sky light, two steps sideways). Thin and medium hidden volumes are lit as if they were air, but faces revealed
  deep inside very large hidden volumes (e.g. an x-ray view far below the surface) only get the light that really
  reaches them, so they look as dark as they would in spectator mode.
- Hiding works per block type (all states of a block), not per position.
- Other entities that draw blocks (minecarts with blocks, endermen, block displays, moving pistons) are not affected.
- Mods that replace the chunk renderer with something other than vanilla or Sodium (e.g. Embeddium) are not supported.

## Future: transparency

Visibility is modelled as an opacity percentage end to end (`Opacity`, `BlockVisibility`, the config format and the
per-block render mode). This release maps opacity to `NORMAL` (100 %) or `HIDDEN` (0 %); the `TRANSLUCENT` render mode
is reserved. Adding partial transparency means implementing that mode in the meshing hooks and adding a slider - the
configuration format, profiles and manager do not need to change.

## Building from source

Requirements: JDK 21 (Gradle downloads everything else).

```
./gradlew build
```

The jar is written to `build/libs/`; `./gradlew build` also runs the headless unit tests (profiles, config, import /
export, opacity model). `./gradlew runClient` starts a development client.

Development-only switches (none of them affect the release jar):

| Switch | Effect |
| --- | --- |
| `-Pbvm_sodium=true` / `-Pbvm_iris=true` | Adds Sodium 0.6.13 / Iris 1.8.12 to the dev run (Sodium 0.8.x nests its classes in an inner jar, so put it in the run's `mods/` folder instead) |
| `-Pbvm_rundir=<dir>` | Use a separate game directory for the dev run |
| `-Pbvm_selftest=<scenario>[:tag]` | Run the automated in-game test: `full`, `persist` (run after `full`), `perf`, `multiplayer` (with `-Pbvm_quickplay=host:port`) |

The self-test lives in `src/main/java/com/blockvisibilitymanager/devtest/` and is excluded from the jar.

## Project layout

| Package | Responsibility |
| --- | --- |
| `visibility` | Opacity model, per-block render modes, hot-path checks (`RenderVisibility`), hidden-block lighting |
| `registry` | Searchable index of the block registry for the GUI |
| `config` | Config model, JSON (de)serialisation, auto-save |
| `profile` | Profile model, profile manager (all mutations), import/export |
| `render` | Targeted chunk-section rebuild scheduling |
| `client` | Keybinds and game event handlers |
| `gui` | Manager screen, dialogs and widgets |
| `mixin` | Vanilla rendering hooks; `mixin.compat.sodium` for Sodium |
| `compat` | Optional-mod detection |

## License

MIT - see [LICENSE](LICENSE).
