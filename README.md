# ⚔️ Sovereign AI Simulator: Strategy & Engineering

[![Minecraft Version](https://img.shields.io/badge/Minecraft-1.21.x-brightgreen.svg)](https://www.minecraft.net/)
[![Mod Loader](https://img.shields.io/badge/Loader-Fabric-blue.svg)](https://fabricmc.net/)
[![Java Version](https://img.shields.io/badge/Java-21%2B-orange.svg)](https://adoptium.net/)
[![License](https://img.shields.io/badge/License-Visible%20Source%20%26%20ARR-red.svg)](LICENSE)
[![Unit Tests](https://img.shields.io/badge/Tests-1000%2B%20Automated-success.svg)](src/test/java)

A tactical real-time strategy (RTS) and multiblock engineering mod for **Minecraft 1.21**, built on the **Fabric Loader**, **Fabric API**, and **Gradle Loom** toolchain.

**Sovereign AI Simulator** transforms your Minecraft world into a living strategic theater and automated architectural sandbox. Command squads of autonomous minion thralls, deploy military ranked formations, execute coordinated 90° mass assaults, script visual laser patrol routes, and capture or erect complex multiblock structures in real time.

---

## ⚖️ License & Permissions: At a Glance

This project is distributed under a **Visible Source & All Rights Reserved (ARR)** license model. We believe in open, transparent code that developers and players can inspect and learn from, paired with firm legal safeguards protecting our brand, custom art assets, and player community.

> 📖 Read the full legal agreement in the [**LICENSE**](LICENSE) file.

### Quick Reference Matrix

| Activity                                   |      Status       | Conditions / Details                                                                                                                        |
| :----------------------------------------- | :---------------: | :------------------------------------------------------------------------------------------------------------------------------------------ |
| **Inclusion in Modpacks**                  |  ✅ **ALLOWED**   | Free inclusion in public or private packs (CurseForge, Modrinth, FTB, Prism, etc.) with author attribution (`Daniel Ward / Quarantiine`) and intact JAR/LICENSE. |
| **Content Creation & Streaming**           |  ✅ **ALLOWED**   | Record gameplay, stream on Twitch/YouTube, and monetize your videos without restriction.                                                    |
| **Source Code Inspection**                 |  ✅ **ALLOWED**   | Read, study, debug, and review the code for educational and security purposes.                                                              |
| **Local Personal Compilation**             |  ✅ **ALLOWED**   | Clone and build the project locally on your machine for private, non-commercial gameplay.                                                   |
| **Developing Addons / Compatibility Mods** |  ✅ **ALLOWED**   | Build 3rd-party addon mods compiling against Sovereign's public API without bundling core JARs or assets.                                   |
| **Submitting Bugfixes & Pull Requests**    |  ✅ **ALLOWED**   | Contributions to the official repository are welcomed under the [Contributor License Agreement](LICENSE#4-contributions--pull-requests).    |
| **Re-Hosting & Scraper Mirror Sites**      | ❌ **PROHIBITED** | No re-uploading binaries to external sites (e.g., 9Minecraft), custom launchers, or URL shorteners (AdFly).                                 |
| **Commercial Exploitation & Paywalls**     | ❌ **PROHIBITED** | No selling the mod, charging for access, or locking mod features behind server VIP ranks, donations, or crypto/NFTs.                        |
| **Art Asset & Texture Reuse**              | ❌ **PROHIBITED** | 3D models, textures, animations, audio, and UI graphics are proprietary All Rights Reserved. No extracting or repurposing in other mods.    |
| **Rebranded Clones & Public Forks**        | ❌ **PROHIBITED** | No publishing identical clones, rebranded derivatives, or repackaged versions that mimic the mod.                                           |

---

## 🧭 Navigation Portal

- [🎮 Player & Commander Guide](#-player--commander-guide)
  - [The 4 Minion Archetypes](#the-4-minion-archetypes)
  - [Core Strategic Systems](#core-strategic-systems)
  - [Survival Progression & Crafting Recipes](#survival-progression--crafting-recipes)
  - [Tactical Controls Cheat Sheet](#tactical-controls-cheat-sheet)
  - [Installation Guide](#installation-guide-for-players)
- [🛠 Developer & Contributor Hub](#-developer--contributor-hub)
  - [Architecture Blueprint & Codebase Map](#architecture-blueprint--codebase-map)
  - [Local Development Setup](#local-development-setup)
  - [Compiling & Running](#compiling--running)
  - [Publishing & Releases](#publishing--releases)
  - [Writing Addons & API Usage](#writing-addons--api-usage)
  - [Automated Testing & Invariants](#automated-testing--invariants)
- [📚 Companion Documentation](#-companion-documentation)

---

## 🎮 Player & Commander Guide

### The 4 Minion Archetypes

Minions are tameable, persistent companions with their own backpacks, armor/weapon slots, overhead health & squad badges, and specialized AI roles:

```
       [⚔ WARRIOR]                  [🛡 SENTINEL]                  [🔨 BUILDER]                  [⚙ AUTO]
  Frontline Melee & Ranged      Perimeter Guard & Medic       Architect, Miner & Logistics   Autonomous Adaptive AI
```

1. **⚔ Warrior** — Your frontline damage dealer and hunter. Wields swords, axes, maces, bows, preloaded crossbows (Quick Charge, Multishot, Piercing, and explosive Fireworks), blast-aware TNT Sticks & Frost Grenades, and Tridents (true single-instance Loyalty throw/catch, wet Riptide spin-dashes, and melee up close), dealing `+4` extra attack damage and automatically taking hunting contracts when Builders need mob drops.
2. **🛡 Sentinel** — Your defensive bodyguard and field medic. Holds guard posts up to 128 blocks away, equips shields, detects hostile threats even through solid walls (alerting nearby allies to intercept), and channels healing beams to wounded commanders, minions, villagers, and friendly Iron Golems below 70% HP within 10 blocks. Fights alongside Warriors whenever nearby allies are at full health.
3. **🔨 Builder** — Your dedicated architect, excavator, and non-combat logistics worker. Flies while constructing blueprints, fills volumes, or mines top-to-bottom quarries—never stopping to fight or agro-harvest inside protected villages. Automatically crafts missing blocks and tools, strips logs, tills farmland, scoops water/lava with buckets, shares items with teammates, pulls from nearby chests, and safely phases through structures without suffocating.
4. **⚙ Auto _(Default)_** — Smart all-in-one minions that adapt automatically to what is happening around you:
   - **Fights strictly in `WARRIOR` during combat** whenever an active/visible threat approaches within 16 blocks or you/your minions are attacked (dropping out of healing or construction cleanly and restoring gravity right away until all threats are cleared).
   - **Gives up on unreachable enemies** after 5 seconds (for example, a skeleton on a tall pillar) so they return to healing, building, or escorting instead of freezing—and immediately jump back into the fight if that target comes within 4 blocks.
   - **Heals allies & self in `SENTINEL`** once threats clear: stays in Sentinel continuously (even through Aegis's 6s cooldowns and before starting any newly placed blueprint) until itself and every eligible player, minion, villager, and friendly Iron Golem within 10 blocks reaches `>= 70%` HP—without consuming backpack food.
   - **Builds & mines in `BUILDER`** once safe and everyone nearby is `>= 70%` HP when a construction or quarry project is active within 128 blocks, and rests in **`SENTINEL`** standby (LOS-only scanning) when safe, healed, and idle.

---

### Core Strategic Systems

- **Build, Capture & Customize Anywhere (`BUILD`, `DESIGN`, `MINE`)**:
  - **Free Survival Aerial Survey Flight**: Holding your Command Scepter in `BUILD`, `MINE`, or `DESIGN` lets you fly freely (even over deep oceans and underwater) with fall-damage protection so you can frame builds and inspect quarries from any angle.
  - **Two-Step Staged Blueprint Placement & Underground Support Dependencies**: Right-click once to lock a gold preview hologram, nudge it smoothly with the **Arrow Keys** (`↑↓←→` horizontally, **`Cmd/Ctrl + ↑/↓`** vertically) and **`R`** to rotate 90°, then right-click again to start building—or press **`Esc`** to cancel. Vanilla non-full blocks (`Stairs`, `Slabs` including stacked `DOUBLE` slabs, trapdoors, carpets, walls, fences, chests) display their shape in bright yellow inside outer blue grid boxes for clear contrast (while modded blocks stay default blue boxes), snapping cleanly onto matching open half-slabs/stackables and keeping half-slab/double-slab ghost boxes visible until fully satisfied; placing hollow blueprints underground automatically clears enclosed interior rooms first while leaving the outside earth intact, builds walls, floors, and ceilings before surface-attached/hanging details (**levers**, **buttons**, **pressure plates**, torches, redstone, rails, carpets, signs, banners, ladders, hanging lanterns, bells, vines, dripstone, doors) even through solid subterranean stone/dirt (`UndergroundSupportDependencyTest`), clears obstacles silently via `NOTIFY_LISTENERS` so neighbor updates never pop off already-built attachments, preserves exact captured facings, and automatically re-queues any popped detail before completion.
  - **3D Area Voxel Editor & Shape-Aware Previews (`BUILD -> Area Fill`)**: Selection wireframes in `BUILD -> AREA` display the chosen vanilla block's live shape (top/bottom/stacked double slabs, L-stairs, pillar cores, snow layers, and compact partial outlines) in bright yellow inside each outer blue cell without any floating sky gizmo—automatically snapping onto existing matching half-slabs, snow layers, candles, sea pickles, turtle eggs, flowerbeds, vines, and multiface growths (`Glow Lichen`/`Sculk Vein`), merging multi-layer fills smoothly (`SlabType.DOUBLE` / `SnowBlock.LAYERS = 8` / Dirt & Netherrack underfill beneath multi-layer Grass, Mycelium, Podzol, Nylium, Farmland, and Dirt Path), striding 2-block Doors/Beds/Tall Plants and checkerboarding Cacti, supporting **vanilla & modded plants, seeds, saplings, corals, vines, and non-`BlockItem` placeables (`Tripwire` / `String`, `Powder Snow Bucket`)** via **`All | Blocks | 🌱 Plants & Items`** picker tabs and live required-surface validation (`canPlaceAt`, column soil/ceiling/water propagation for `Sugar Cane` / `Bamboo` / `Kelp` / `Vines`, and `canPlaceAt`-validated modded farmland/soils) across **all box heights (`sizeY >= 1`)** (and both **before** and **after** confirming an Area Fill, rendering active grid boxes strictly on the exact soil/surface cells actually being filled without showing an empty outer cage or dim boxes on unsupported ground), waterlogging dry waterloggable blocks (extinguishing waterlogged Campfires) while preserving water for underwater plants (`Kelp`, `Seagrass`), and auto-updating rails, scaffolding, snowy soil, dripstone columns, Big Dripleaf, and kelps/vines—or open `[ 🎨 Open 3D Area Editor ]` to inspect captured world blocks via **`VoxelPreviewRenderHelper`** in **seamless `[-0.5, +0.5]` half-slabs & straight/inner/outer L-stairs**, **authentic `BakedQuad` + `FabricBakedModel` non-full 3D geometry** (torches, tilted `22.5°` wall torches, auto-connected fences/walls/panes, doors, trapdoors, lanterns, cross foliage, `RenderLayers` translucent/cutout & `VoxelShape`-aware non-opaque modded blocks, `BlockEntityRenderer` & particle-sprite silhouettes, and true non-water modded fluid textures), **single-draw-call block-atlas textures**, **baked 4-corner Ambient Occlusion**, **tapered seam padding**, and **idle-frame camera/projection caching**, drag-select or unselect regions, replace multiple areas with different blocks (respecting surface rules on plants/items), undo/redo edits (`Cmd/Ctrl + Z`/`Y`), or fill empty air pockets automatically.
  - **Selective Mining Curation (`MINE`)**: Pick exactly what minions mine or skip in `[ 🎯 Curate Blocks ]` using **`[ ⇄ Flip ]`**, **`[ ✔ All ]`**, **`[ ✖ Clear ]`**, and live search—automatically skipping unchecked (`✕ Don't Mine`) blocks on the preview grid and across quarry box resizes/moves, and snapping directly onto half-slabs, snow layers, candles, pickles, eggs, flowerbeds, vines, and multiface growths when selecting corners. The `MINE -> AREA` hologram only highlights blocks minions will actually mine (indestructible blocks like bedrock and flowing fluids are never highlighted).
  - **Blueprint Capture & Palette Remapping (`DESIGN`)**: Frame any existing structure (snapping directly onto open half-slabs, partial stackables, vines, and multiface growths so slabs are captured cleanly), adjust its size with Arrow keys or height shortcuts, swap or erase block types before saving, and inspect layers in the fullscreen **3D Blueprint Explorer** (with seamless flush half-slabs & corner stairs, `BakedQuad` + `FabricBakedModel` non-full 3D models, `RenderLayers` translucency, `VoxelShape`-aware opacity, Overworld neutral biome block-atlas textures, baked 4-corner Ambient Occlusion, scaled `BlockEntityRenderer`/particle-sprite silhouettes, and zero-lag idle-frame projection caching) alongside a live Survival **Bill of Materials (BOM)** checklist.
- **Blueprint Marketplace (SBM) & `.blueprint.json` Sharing**:
  - **Browse, 3D Preview & 1-Click Import**: Explore local `.blueprint.json` files offline or browse cloud community builds across 69 cloud categories (51 bundled offline) and **All / Vanilla / Modded** filters. Builds using other mods automatically check your installed mods locally and link missing dependencies safely on Modrinth/CurseForge.
  - **Profiles, Folders, Hardened Transport & Server Catalog Safety**: Create unlimited creator folders, archive or permanently delete published builds, track standing and in-game `🔔` notifications, and upload builds without creating extra accounts or passwords (uses Mojang session verification only when you open online features—zero background network calls on startup). Client HTTPS enforces `Redirect.NEVER`, strict origin/deletion-URL validation, a `2 MB` bounded response cap, and verified-session `viewerFollowing` / `install` attribution; on multiplayer servers, deleting blueprints from the shared world catalog requires the world host (`isHost`) or `OP` / `sovereign.admin` (with non-admin custom upload throttling of `2s` and `500` catalog entries), while standalone `.blueprint.json` deletion in `📂 Local` remains per-player.
- **Squads, Patrols, Stealth & Base Protection**:
  - **Command Hub & Live Dynamic Keybind Labels Across HUDs**: Press **`V`** (or **`Shift + Right-Click`**) to open the Command Hub, inspect the **▶ Quick Guide** website (`/guide/quick-start`), switch between 8 scepter modes and 5 color-coded squads (`ALL`, `ALPHA`, `BRAVO`, `CHARLIE`, `DELTA` shown alongside your active scepter mode above your hotbar, with Action Bar pop-up feedback and Arcane Build Flight moved into a clean top-left toast card stacked dynamically below any active Staged Blueprint or Missing Block card), hide active Build, Area, and Mine grids (`Cmd/Ctrl + G`), aim directly at any **pulsing red missing block** inside an active placed blueprint (even up to 96 blocks away) to inspect its exact item icon, missing count, and blueprint name in a tiny top-left look-at card, or **Right-Click** an unfinished blueprint or area build while **`[ ✖ Unselect ]`** is active (or anytime in **`BUILD -> AREA`** when aiming directly at it—clicking anywhere else still submits your selected `Pos1`/`Pos2` area as normal, and chests/doors pass through when unselected) to open the **Unfinished Blueprint** modal (`Continue` / `Cancel Build` / `Back`). Builders also automatically advance past resource-stalled blueprints to other workable non-overlapping jobs, or wait **30 seconds** before descending to roam and waking automatically when supplies arrive. All HUDs, hologram prompts, tooltips, screens, and `Cmd/Ctrl + <Attack>` interactions automatically adapt to live rebound Attack, Use, Sneak, Jump, and mod controls (`ClientKeybindLabels` / `ScepterKeybindLabels`).
  - **Formations, Escorts & Squad Stealth**: Following minions march in 4-unit battle ranks behind your vanguard and automatically crouch in unison when you sneak, hiding nametags and overhead badges for stealth raids. `Shift + Left-Click` a minion to assign bodyguard escorts around a Squad Leader.
  - **Visual Pathway Patrols**: Left-click waypoints to lay out `Ping-Pong` (default) or `Loop` patrol routes, relocate existing nodes in-place, splice new segments together, or sweep-assign squads (including idle **Builders**) across routes. Minions automatically path through, open, and close hand-openable doors and fence gates behind them (keeping Iron Doors locked) when returning to routes, chasing mobs, or following you. Use **`+ Add New Route`** (sealing never overwrites an existing route with waypoints), **`🔍 Search`** (`PatrolRouteSearchModalScreen`), and **`None`** (or click the active route again) to unselect. While customizing a route (drafting, moving, or inside Pathway modals), the **90° Cone Sweep** is completely disabled on both client and server (`SetPathwayCustomizingPayload`).
  - **Sovereign Barriers, 3-Mode Storage Access, Chest Filtering, Drain & Organize (`BUILD -> Barrier`)**: Draw polygonal defense perimeters around villages and bases so builders never chop decorative trees or quarry protected land inside; switch between **3 explicit Barrier UI mode options** (**`🔓 Off`** to place/edit Barrier waypoints normally everywhere else while Left-Clicking chests directly turns them **`Open` (Green)**, **`📥 Take-Only`** to toggle chests between **Take-Only (Amber)** `↔` **Open (Green)**, or **`🔒 Lock`** to toggle chests between **Locked (Red)** `↔` **Open (Green)**) on Left-Click while Right-Click keeps opening chests normally; **`Cmd/Ctrl + Left-Click`** any storage container in `BUILD -> BARRIER` (regardless of which of the 3 options is active, while Barrier draft reset stays disabled in `Take-Only` / `Lock` modes; stateless non-storage blocks without a `BlockEntity` such as **Composters** are excluded so normal composting works) to set an **item deposit allowlist** (searchable item grid, 5 accurate built-in presets `Ores / Stone / Wood / Tools / Food`, **saved custom presets** titled by you in `[ 💾 Save ]` and searchable by title or item name via **`[ 🔍 Presets ]`**, and server-authoritative **`Match Chest`**); and open **`[ ⚙ Manage ]`** (`BarrierOverviewModalScreen`, which requests a live Organize status sync on open and `[ ↻ Scan ]`) to see **Drain** status (marked inside the **Chest Filter** modal on eligible `Open`, filtered, or `Take-Only` chests with an animated downward funnel icon on top of the lid) and click **`[ ✦ Organize ]`** (unlocking immediately once mining or blueprint construction completes) so idle Builder & Auto minions levitate and phase cleanly through walls (just like Build/Mine mode) to first empty their backpacks of food, torches/lanterns, and other non-gear items (keeping weapons, armor, tools, shields, ammo, and buckets) and then organize unlocked chests within `32m` horizontally and vertically (including containers inside your own Sovereign Barrier while keeping other players' barriers protected, draining all items from Filtered + Drain chests while never routing into them, skipping unreachable/full chests without creating new chests, and stopping immediately if you start building/mining or press **`Cmd/Ctrl + R`** Emergency Citadel Call). Applying a non-empty item filter (or `Match Contents`) automatically opens `Locked` / `Take-Only` chests to `Open` (Green) and preserves any active `Drain` mark, while clearing back to allow-any keeps locks/drain and toggling `Locked` clears Drain (toggling `Take-Only` keeps saved filters & Drain), minions sort deposits with **2-pass priority** (matching filtered `Open` chests first, then unfiltered `Open` chests), changes sync live to **`[ ⚙ Manage ]`** and cyan hologram halos, and furnaces/hoppers/composters remain untouched. In multiplayer, `LOCKED`/`TAKE_ONLY` stay globally enforced (strictest wins), while **`Drain` and item-filter routing are scoped per owner** (other players' minions never drain, eject from, sort into, or dump random items into your filtered chests, foreign players cannot lock/filter/read/drain chests inside your sealed Sovereign Barrier, and join/respawn missing-resource syncs go strictly to the session owner).
- **Tactical Combat, Optional PvP & Modpack Support**:
  - **Smart Target Filters & Optional Player PvP**: Open `[ 🎯 Targets ]` to choose which mobs your army engages on sight—grouped into clickable world sections (**Overworld**, **The Nether**, **The End**, and **Modded / Other**) with instant mob/world search and saved presets like _Creeper Safe_ or _Undead Only_—or opt into rival player PvP targeting in the **Players** tab (off by default, honors server PvP, scoreboard teams, and land claims).
  - **Dual-Tier Retreats, Melee/Projectile Pass-Through & Smart Siege Ordnance**: Arm Warriors with craftable **TNT Sticks** and **Frost Grenades** (now blast-aware—holding throws when allies, villagers, Sovereign Barriers, blueprints, or storage chests are in the impact zone), preloaded **Crossbows** (Quick Charge, Multishot, Piercing, explosive Fireworks), or **Tridents** (single-instance Loyalty throw/catch with zero duplication, wet Riptide spin-dashes), sweep-command enemies in a 90° cone, fight right beside your squad with Left-Click melee swings, held mining, and player/minion shots passing harmlessly through friendly minions (keeping Right-Click gear equipping intact), or call a local **Squad Retreat (`R`)** / fortress-wide **Emergency Citadel Call (`Cmd/Ctrl + R`)**.
  - **Never-Stall Survival & Cross-Mod Ready**: Builders automatically craft missing ingredients across multi-step vanilla and modded recipes (`RecipeManager` across Crafting, Stonecutting, Smelting, Blasting, Smoking, and Smithing—excluding Campfires), perform strictly **demand-driven** in-world tool transformations (`Axe` stripping raw wood/log/stem/hyphae/bamboo only when a recipe or blueprint genuinely requires stripped blocks—never for `#minecraft:logs` recipes like planks, charcoal, sticks, or tools—plus scraping/de-waxing Copper, `Shears` carving Pumpkins, `Honeycomb` waxing Copper, and `Hoe` de-coarsing Dirt, verifying the required tool *before* pulling exact needed counts up to `16` from unlocked chests, harvesting raw trees instead of hunting nonexistent wild stripped trees, and yielding accurate `2` planks per last bamboo block), use Minecraft's full fuel list with per-minion smelt charges (`FurnaceFuelTicks`, e.g., 1 Coal = 8 smelts, Lava Bucket = 100 smelts returning an empty Bucket), commute toward distant or underground sites without locking blocks until arriving within proximity (`14m`) and spreading dynamically across open workspace on arrival, pull/share up to `64` items at a time from chests and allies while protecting active crafting inputs, interact safely with modded storage blocks (`Fabric Transfer API`, excluding stateless blocks without a `BlockEntity` like Composters), place Water/Lava/modded fluids with buckets in Area Mode, bridge grass/nylium precursors, keep subterranean builds, egress, tunnel formations, and surface↔cave catch-up teleports underground without warping onto roofs or through walls, rescue themselves across dimensions, and refuse unsafe lava/mid-air teleports.
  - **Multiplayer Server Governance (`/sovereign`)**: Server operators can tune PvP, entity/session caps, flight/grief rules, live minion build/mine/harvest/movement/combat speeds (`25%–400%`), exact-build palette substitution (`allowPaletteFallbackSubstitution`, default `false`), Fabric Permissions (`sovereign.*`), and land-claim protection via `config/sovereign-sim/server_config.json` and `/sovereign` admin commands without changing singleplayer defaults.
  - **Large-Area `16×16` Sector Performance, Cached Scavenging, Multiplayer Budgets & Exact Teleport Recall**: Quarries and blueprints over `1,024` tasks automatically run across internal `16×16` chunk-aligned sectors (layered top-down/bottom-up with a soft cap of `5` minions/sector, cached surface-culled mining & build hologram sectors, TTL container/harvest/`40`-tick negative-scavenge caches, multiplayer global per-world-tick gathering/agro-forestry budgets with `1` planted tree/world/tick + `30`-tick session fairness + `8,000` inspections/tick + fast `NOTIFY_LISTENERS` self-planted tree cleanup, exact-ingredient redstone crafting pre-checked before chest pulls with chest-aware blueprint reservations, and `(Waiting on missing item)` hints in the Unfinished Blueprint modal when lower-layer blocks gate upper layers), while clicking **Teleport** snaps selected minions directly to your exact `(X, Y, Z)` coordinates with non-suffocating horizontal fan-out and gentle levitation when airborne.

---

### Survival Progression & Crafting Recipes

- **Sovereign Command Scepter**: `2 Gold Ingots + 1 Amethyst Shard + 2 Blaze Rods (or Sticks)`.
- **Minion Spawn Egg**: Shapeless `Egg + Amethyst Shard + Emerald + Gold Ingot` (spawns a tamed `Auto` minion).
- **Tactical Ordnance**: **TNT Stick** (`TNT + Stick`) and **Frost Grenade Stick** (`Ice / Packed Ice / Blue Ice / Snowball + Stick`).
- **Recipe Book Unlocks & Recruitment**: Recipes unlock automatically when collecting key materials; in Survival you can also switch the Scepter to **`RECRUIT`** and right-click living mobs (excluding bosses) to recruit them.

---

### Tactical Controls Cheat Sheet

#### 🧭 Core Navigation & Interface

| Key / Action                       | Context                                | What It Does                                                                                       |
| :--------------------------------- | :------------------------------------- | :------------------------------------------------------------------------------------------------- |
| **`V`** or **Shift + Right-Click** | Scepter Held / In Inventory            | Opens the **Command Hub** (or opens a minion's inventory when Shift + Right-Clicking that minion). |
| **`H`**                            | Scepter in `BUILD`                     | Cycles elevated **Tactical RTS Camera** zoom presets.                                              |
| **Space / Shift / WASD**           | Scepter in `BUILD` / `MINE` / `DESIGN` | Free 3D aerial survey flight (including over & under water).                                       |
| **Sneak (Hold Shift)**             | Leading Minions                        | **Tactical Squad Sneak**: Selected minions and escorts crouch and hide all overhead labels.        |
| **`Cmd/Ctrl + G`**                 | Anytime / Command Hub                  | Hides or shows 3D build grids strictly for active `BLUEPRINT` builds in progress.                  |

#### ⚔️ Squads, Combat & Emergency Recall

| Key / Action           | Context                       | What It Does                                                                                               |
| :--------------------- | :---------------------------- | :--------------------------------------------------------------------------------------------------------- |
| **Left-Click**         | Owned Minion                  | With Scepter (non-`DEFAULT`): select/deselect minion; Empty Hand / Weapon / `DEFAULT`: passes through onto enemies or blocks behind. |
| **Shoot / Throw**      | Friendly Minions in Line      | Player & squad arrows, tridents, thrown items, Frost Grenades, and TNT projectiles pass cleanly through own minions.               |
| **Shift + Left-Click** | Owned Minion                  | Assign selected minions to follow the clicked minion as **Squad Leader** (works in every non-`DEFAULT` mode, shown in the top-right Controls HUD; untethers if 0 selected). |
| **Right-Click**        | Mob / Ground                  | Focus-fire target + nearby cluster, toggle clicked minion, or deploy formation to ground ping.           |
| **`Cmd/Ctrl + Right-Click`** | `FOLLOW` / `STAY` (Anywhere) | Broadcast **Follow** or **Hold Position** to active squad regardless of target (caves, roofs, chests, sky). |
| **Hold Right-Click**   | `FOLLOW` / `STAY` / `RECRUIT` / idle `PATHWAY` | Projects a 3D 90° forward sector outline highlighting eligible minions and targetable mobs (excluding villagers & iron golems) to rally, mass-assault, or assign patrol routes (completely disabled on client & server while customizing a Pathway route). |
| **`R`**                | Non-`BUILD` / `BARRIER`       | **Squad Retreat**: Recalls selected squad members within 64m (rotates blueprint in `BLUEPRINT`; cycles block facing in `AREA`). |
| **`Cmd/Ctrl + R`**     | Outside `BLUEPRINT` & `AREA`  | **Citadel Call**: 128m fortress alarm unbinding patrols/holds and rallying every unit (rotates in `BLUEPRINT`; ignored in `AREA`). |

#### 🏗️ Building, Mining, Design, Barriers & Pathways

| Key / Action                                 | Context                                | What It Does                                                                                                |
| :------------------------------------------- | :------------------------------------- | :---------------------------------------------------------------------------------------------------------- |
| **Right-Click #1 → Arrows → Right-Click #2** | `BUILD (BLUEPRINT)`                    | Locks gold preview → nudges horizontally (`↑↓←→`) & vertically (`Cmd/Ctrl + ↑↓`) → confirms exact spot.     |
| **Right-Click Unfinished Blueprint**         | `BUILD (BLUEPRINT)` + `[ ✖ Unselect ]`, or `BUILD (AREA)` on active build | Opens the **Unfinished Blueprint** modal (`Continue` / `Cancel Build` / `Back`); clicking elsewhere in `AREA` submits `Pos1`/`Pos2` as normal. |
| **`R`**                                      | `BUILD (BLUEPRINT)`                    | Rotates staged or held blueprint 90° clockwise in place.                                                    |
| **`Esc`**                                    | Staged Blueprint / Moving Node         | Cancels staging or Barrier/Pathway node move cleanly without opening the pause menu.                        |
| **Left-Click #1 / #2**                       | `AREA` / `MINE` / `DESIGN`             | Sets `Pos1` and `Pos2` corners; **Right-Click** opens the confirmation / curation / 3D Editor modal.        |
| **Arrow Keys / `Cmd/Ctrl + ↑↓`**             | Box Set (`AREA` / `MINE` / `DESIGN`)   | Translates the whole selection box horizontally (`↑↓←→` facing-relative) or vertically (`Cmd/Ctrl + ↑↓`).   |
| **`[ / ]` & `Cmd/Ctrl + Scroll`**            | `AREA` / `MINE` / `DESIGN`             | Adjusts box height & underground depth by $\pm 1$ (`[`/`]` or `Cmd/Ctrl + Scroll`) or $\pm 5$ (`Cmd/Ctrl + [`/`]` or `Shift + Cmd/Ctrl + Scroll`). |
| **Left-Click / Right-Click**                 | `BARRIER` / `PATHWAY`                  | Left-click adds waypoints, moves nodes, or splices bridges; Right-click removes a node or opens seal modal. |
| **Left-Click Container**                     | `🔓 Off` / `📥 Take-Only` / `🔒 Lock` (in `BARRIER`) | Sets Chest/Barrel/Shulker/modded storage to `Open` (Green) in `Off` mode (non-chests place Barrier waypoints normally) or toggles `Take-Only ↔ Open` / `Locked ↔ Open`; `Right-Click` opens chests normally. |
| **`Cmd/Ctrl + Left-Click` Container**        | `BARRIER` (`Off`, `Take-Only`, or `Lock`) | Opens the **Chest Item Filter** modal to restrict which items minions may store there (`Match Contents`, 5 built-in presets, custom saved presets, live sync to `[ ⚙ Manage ]`). |
| **`[ 🪣 Drain ]` / `[ ✦ Organize ]`**        | Chest Filter (`⚙`) / `BARRIER` → `Manage` | Toggles **Drain** inside the **Chest Filter** modal (`Cmd/Ctrl + LC` chest or row `⚙`) on eligible `Open`, filtered, or `Take-Only` chests, and runs **`[ ✦ Organize ]`** in `[ ⚙ Manage ]` when idle. |
| **`Cmd/Ctrl + Left-Click`**                  | Non-Container / Anywhere               | Clears `Pos1`/`Pos2` corners, resets unsealed Barrier drafts (disabled when `Take-Only` or `Lock` is active) / Pathway drafts, or deselects all minions. |

#### 📐 3D Blueprint Explorer & Marketplace

| Key / Action                             | Context        | What It Does                                                                                         |
| :--------------------------------------- | :------------- | :--------------------------------------------------------------------------------------------------- |
| **`[ 🔍 3D View ]` / `[ 🛒 Market ]`**   | Command Hub    | Opens the fullscreen **3D Blueprint Explorer** or the **Blueprint Marketplace**.                     |
| **`Tab` / `F` / `Cmd/Ctrl + L-Drag` / `▲▼`** | In 3D Viewers   | Toggles maximized viewport (Explorer), moves/pans 3D view (`L-Drag` rotates), and slices floors layer by layer. |
| **`[ 💾 Save Local ]` / `[ 🚀 Share ]`**   | In 3D Explorer  | Exports standalone `.blueprint.json` files locally or publishes builds to the community Marketplace. |
| **`[ ℹ Info ]` / `[ 📋 BOM ]`**            | In Marketplace  | Opens scrollable in-viewport popups for full unpruned title/description/tags (`ℹ Info`) or live Survival stack counts (`📋 BOM`). |

> 📖 For the full controls & `/sovereign` command manual, see [**COMMANDS.md**](COMMANDS.md).

---

### Installation Guide for Players

1. Install **Minecraft: Java Edition (1.21)** via the official launcher.
2. Install **Fabric Loader** ($\ge 0.16.0$) from [fabricmc.net](https://fabricmc.net/use/installer/).
3. Download the matching **Fabric API (1.21)** from [Modrinth](https://modrinth.com/mod/fabric-api) or [CurseForge](https://curseforge.com/minecraft/mc-mods/fabric-api).
4. Drop both the **Fabric API JAR** and the **Sovereign mod JAR** into your `.minecraft/mods` folder:
   - **Windows**: `%APPDATA%\.minecraft\mods\`
   - **macOS**: `~/Library/Application Support/minecraft/mods/`
   - **Linux**: `~/.minecraft/mods/`
5. Select the **fabric-loader-1.21** profile in the Minecraft launcher and launch the game!

> **Tip for Multi-Version Setups**: If you run multiple Minecraft versions, give your 1.21 profile a separate Game Directory (for example `.minecraft/instances/1.21/`) so mods for other versions never conflict.

---

## 🛠 Developer & Contributor Hub

### Architecture Blueprint & Codebase Map

The mod follows an event-driven, server-authoritative architecture built on Fabric 1.21:

```
src/main/java/com/example/
├── ExampleMod.java                   # Mod initialization, lifecycle events, item registration
├── barrier/                          # Sovereign barrier zones, 3-mode/filtered/drain storage (`ProtectedStorageManager`) & chest organizer (`StorageOrganizeManager`)
├── block/                            # Custom blocks and interactive multiblock stations
├── blueprint/                        # Spatial blueprint capture, enclosed interior detection, CustomBlueprintManager & StructureBlueprint
├── command/                          # `/sovereign` admin command tree & audit logging (`SovereignAdminCommands`)
├── config/                           # Server governance config, Fabric Permissions reflection & land-claim guards
├── construction/
│   ├── ConstructionManager.java      # Server-authoritative non-blocking build/dismantle/interior-clear FIFO & wait-then-roam manager
│   ├── ConstructionSession.java      # Active blueprint/mining session state machine, stall tracking & curation filter
│   └── BlueprintManager.java         # NBT serialization and world-save persistence (.dat)
├── entity/
│   ├── custom/
│   │   ├── MinionEntity.java         # Core entity: state, equipment, physics, navigation & AI goals
│   │   ├── MinionCombatWeaponsHelper.java # Crossbow preloading/enchants/fireworks, Loyalty/Riptide tridents, blast-aware TNT/Frost & curse safety
│   │   ├── MinionDimensionFollowHelper.java # Cross-dimension following, escort transfer & deferred recovery
│   │   ├── MinionRole.java           # Archetype roles (WARRIOR, SENTINEL, BUILDER, AUTO)
│   │   └── FrostGrenadeEntity.java   # Cryogenic projectile entity & terrain freeze logic
│   └── ai/
│       ├── goal/                     # Dedicated AI goals (Aegis healing, construction, chest organize, formations, patrols)
│       └── logistics/                # Modular harvesting facade (`MinionHarvestingHelper`), storage/hygiene/backpack protection (`MinionInventoryStorageHelper`), world gathering, crafting & mob procurement helpers
├── item/custom/
│   ├── CommandScepterItem.java       # Modularized tactical relic facade + state, area selection, charge, world interaction, targeting & directive helpers
│   └── ScepterKeybindLabels.java     # Common-safe live keybind snapshot & fallback contract for tooltips & actionbars
├── mixin/                            # Common mixins (`ProjectileEntityMixin`, `ProjectileEntityAccessor`, `PlayerEntityMixin`, `ScreenHandlerMixin`, `SmithingTransformRecipeAccessor`, `TridentEntityMixin`)
├── marketplace/                      # SBM lossless JSON codec, local .blueprint.json I/O, curated categories & models
├── network/                          # Fabric Networking API (Custom payloads, chunked sync & client-server state)
├── sound/                            # Custom SFX (amethyst chimes, war horns, bells, arcane resonance)
└── targeting/                        # Global/preset mob & opt-in PvP player target filters + raid alerts

src/client/java/com/example/
├── mixin/client/                     # Client mixins (`MinecraftClientMixin` for pre-attack & melee minion pass-through; `KeyboardMixin` for hotkeys/arrows/`Esc`/rebound keyboard Attack; `MouseMixin` for Cmd/Ctrl+Attack & scroll; `CameraMixin`)
└── client/
    ├── ExampleModClient.java         # Client entrypoint, UseBlockCallback/UseItemCallback routing, keybinds & tick validation
    ├── ClientKeybindLabels.java      # Live Minecraft & mod keybind formatter (`LC`/`RC`/`MB4`/keyboard/unbound) for HUDs, holograms & screens
    ├── gui/                          # Screens (`436x288` Command Hub, 3D Area Editor, `448x256` Barrier Overview w/ Drain & Organize, `348x232` Unfinished Blueprint modal, Curation/Pathway/Chest Filter/Archive/Folder Search modals, Marketplace & Profiles)
    ├── marketplace/                  # On-demand API client, Mojang joinServer auth & bounded hybrid session cache
    └── renderer/                     # 3D renderers, HUDs (`ActionBarHudRenderer`, `BuildModeControlsHudRenderer`, `SquadCommandHudRenderer`, `StagedBlueprintHudRenderer`, `MissingResourceHudRenderer`), protected storage & capture trackers
```

---

### Local Development Setup

#### Prerequisites

- **Java Development Kit (JDK) 21+** (required for Minecraft 1.21). Check with `java -version`.
- **Git** installed on your system.
- Modern IDE: **IntelliJ IDEA** (strongly recommended with Minecraft Development plugin) or **VS Code**.

#### Clone & Initialize

```bash
git clone https://github.com/<your-username>/minecraft-modding.git
cd minecraft-modding
```

---

### Compiling & Running

All builds and runtime tasks are managed via the included Gradle wrapper (`./gradlew`):

```bash
# Launch the Loom sandboxed Minecraft client with hot-reload and Yarn mappings
./gradlew runClient

# Launch a standalone dedicated server for network/multiplayer debugging
./gradlew runServer

# Run the complete automated test suite
./gradlew test

# Compile and package the production mod JAR (outputs to build/libs/ and auto-copies to the local 1.21 launcher mods/ folder if present)
./gradlew build

# Or copy/override target mods directory explicitly (pass -PskipLauncherInstall=true to skip auto-copy)
./gradlew installToLauncher -PmcModsDir="/path/to/mods"
```

---

### Publishing & Releases

To bump the version, commit, build, and publish a GitHub release with the compiled mod `.jar` in a single command:

```bash
VERSION="2.0.0"
TITLE="v${VERSION} - Title"
NOTES="Description here..."

sed -i '' "s/^mod_version=.*/mod_version=${VERSION}/" gradle.properties && \
git add gradle.properties && \
git commit -m "chore: bump version to ${VERSION}" && \
git push && \
./gradlew build && \
gh release create "v${VERSION}" "build/libs/fabric-mmcli-agent-modding-${VERSION}.jar" \
  --title "${TITLE}" \
  --notes "${NOTES}"
```

---

### Writing Addons & API Usage

Sovereign explicitly permits independent third-party mods to compile against its public interfaces:

- **Querying Minion Archetypes**: Access `minion.getRole()`, `minion.getEffectiveRole()`, and `minion.matchesRole(MinionRole.X)`.
- **Interrogating Healing Status**: Query `minion.hasNearbyAlliesNeedingHealing(radius)` to evaluate squad medical status.
- **Teammate Integration**: `MinionEntity.isAlliedTeammate(Entity other)` seamlessly respects allied minions, owners, Villagers, and non-hostile Iron Golems without overriding final methods.
- **Listening to Construction Events**: Hook into `ConstructionManager.getInstance()` to track blueprint start, progress, and completion callbacks.

---

### Automated Testing & Invariants

We maintain an extensive automated unit and invariant test suite located in `src/test/java/com/example/`. Tests execute in headless Java without launching a full graphical client:

- **Entity, Combat & AI Goals**: `SentinelHealGoalTest`, `SentinelSentrySenseTest`, `BuilderNoCombatTest`, `MinionFormationAndEquipTest`, `MinionSquadAndRoleTest`, `MinionAutoPriorityAndHealingTest`, `MinionAssaultTargetChainingTest`, `MinionCrossDimensionFollowTest`, `MinionCombatWeaponsHelperTest`, `TridentLoyaltyReturnTest`
- **Logistics & Harvesting**: `MinionLogisticsAndHarvestingTest`, `MinionHarvestingModularizationTest`, `MinionAntiJitterAndLevitationSafetyTest`
- **Construction, Curation & Dismantling**: `MinionStrictFifoJobQueueTest`, `NonBlockingConstructionAndModalTest`, `StructureDismantlingTest`, `MiningChainingEgressTest`, `MiningCurationTest`, `MiningCurationModalScreenTest`, `BedrockAndCeilingSafeguardTest`, `SpatialBlueprintCaptureAndSortingTest`, `StagedBlueprintPlacementTest`, `ClientBlueprintGridConfigTest`, `UndergroundSupportDependencyTest`, `DynamicKeybindLabelsTest`
- **3D Voxel Viewers**: `VoxelPreviewRenderHelperTest` (`[-0.5, +0.5]` slabs/stairs, `BakedQuad` & `FabricBakedModel` non-full extraction, `isFullCubeOutline` shape-aware opacity, neutral Overworld biome tinting, AO, and idle projection caching)
- **Sovereign Barriers & Pathways**: `BarrierZoneTest`, `StorageOrganizeAndDrainTest`, `PatrolRouteAndHierarchyTest`
- **Targeting, Config & Admin Governance**: `MinionPlayerTargetingTest`, `MinionTargetFilterManagerTest`, `MinionTargetFilterModalScreenTest`, `SovereignServerConfigAndAdminTest`, `ScepterFlightAndSneakInteractTest`, `RoadmapUpgradesAndFixesTest`
- **Blueprint UI & Palette Remapping**: `BlueprintPaletteRemapModalTest`, `BlueprintCaptureModalScreenTest`, `BlueprintResourceEstimatorModalScreenTest`, `GuiBlurRemovalTest`
- **Ordnance & Physics**: `FrostGrenadeTest`
- **Recipes & Multi-Version Compatibility**: `ModRecipeJsonValidationTest`, `CommandScepterTooltipAndComponentsTest`, `FabricVersionPredicateTest`
- **Modpack & Cross-Mod Compatibility**: `ModpackCompatibilityTest` (registry-safe blueprints, Fabric Transfer API storage, `RecipeManager` auto-crafting, modded gear/tools)
- **Blueprint Marketplace & Sharing**: `SovereignMarketplaceTest`, `MarketplaceScreenLayoutTest` (curated categories, allowlisted social regexes, lossless JSON codec, automatic modded dependency detection & `RequiredModsModalScreen` URL safety, `sbm_` IDs, local file I/O, bounded LRU, lazy 1-hour TTL & real-time writes, creator folders/bundles lifecycle & delete confirmation phrases, `FeedTabDropdownWidget` & dropdown isolation, unified error formatting, screen blur & startup privacy compliance)

Always verify that the entire suite passes cleanly before submitting contributions:

```bash
./gradlew test --rerun-tasks
```

---

## 📚 Companion Documentation

For in-depth guides and technical specifications, consult our companion documentation:

- 🎮 [**COMMANDS.md**](COMMANDS.md) — Exhaustive scepter control manual, keybindings, and tactical commands.
- ⚙️ [**FEATURES.md**](FEATURES.md) — Deep-dive architectural specification, math formulations, packet schemas, and AI goal hierarchies.
- 🏛️ [**MARKETPLACE_ARCHITECTURE.md**](MARKETPLACE_ARCHITECTURE.md) — Mod-side Blueprint Marketplace integration & architecture (lossless `.blueprint.json` codec, Mojang session proof boundary, bounded client caching, chunked GZIP networking & server governance).
- 📜 [**CHANGELOG.md**](CHANGELOG.md) — Release notes and version history across all updates.
- ⚖️ [**LICENSE**](LICENSE) — The complete Visible Source & All Rights Reserved legal license.

---

<p align="center">
  <b>Sovereign AI Simulator: Arcane Strategy & Engineering</b><br>
  Copyright © 2026 Daniel Ward / Quarantiine (and Project Contributors). All Rights Reserved.
</p>
