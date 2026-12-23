# Sovereign AI Simulator: Strategy & Engineering — Feature Showcase & Technical Specifications

This document provides a comprehensive technical breakdown of all gameplay features, items, entities, blocks, AI behaviors, construction mechanics, client rendering pipelines, GUIs, pathfinding engines, and networking protocols implemented in **Sovereign AI Simulator: Arcane Strategy & Engineering** (`modid-mmcli-agent-modding`).

---

## Table of Contents

1. [Sovereign Command Scepter (`CommandScepterItem`)](#1-sovereign-command-scepter-commandscepteritem)
2. [Autonomous Minion Thralls (`MinionEntity`) & Spawn Egg](#2-autonomous-minion-thralls-minionentity--spawn-egg)
3. [Tactical Army Architecture: Roles, Squads & Formations](#3-tactical-army-architecture-roles-squads--formations)
4. [Client Visuals, Holograms & Overhead Crest Badges](#4-client-visuals-holograms--overhead-crest-badges)
5. [Interactive GUIs: Command Hub & Minion Management](#5-interactive-guis-command-hub--minion-management)
   - [5.1 Command Hub GUI (`CommandScepterScreen`)](#51-command-hub-gui-commandscepterscreen)
   - [5.2 Minion Management GUI (`MinionScreen`)](#52-minion-management-gui-minionscreen)
   - [5.3 Clean & Crisp In-Game GUI Overlays (Universal Background Blur Removal)](#53-clean--crisp-in-game-gui-overlays-universal-background-blur-removal)
6. [Multiblock Construction & Blueprint Engine](#6-multiblock-construction--blueprint-engine)
   - [6.1 Three Operational Sub-Modes: BLUEPRINT, AREA & BARRIER Building](#61-three-operational-sub-modes-blueprint-area--barrier-building)
   - [6.2 Configurable 3D Area Boundary & Sequential Corner Invariants](#62-configurable-3d-area-boundary--sequential-corner-invariants)
   - [6.3 Real-Time In-World Height & Depth Adjustment (Unified Bi-Directional Control)](#63-real-time-in-world-height--depth-adjustment-unified-bi-directional-control)
   - [6.4 In-World Ghost Grid Wireframes & Cyan/Aqua Highlighting](#64-in-world-ghost-grid-wireframes--cyanaqua-highlighting-blueprinthologramrenderer)
   - [6.5 Area Fill Confirmation Modal Screen (`BuildAreaConfirmModalScreen`)](#65-area-fill-confirmation-modal-screen-buildareaconfirmmodalscreen)
   - [6.6 Deterministic Bottom-Up Layer-by-Layer Topological Ordering](#66-deterministic-bottom-up-layer-by-layer-topological-ordering)
7. [Structure Deconstruction, Mining Area Clearance & Bedrock Immunity](#7-structure-deconstruction-mining-area-clearance--bedrock-immunity)
   - [7.1 Exclusive Operational Mode: Custom Area Quarry Selection (`AREA`)](#71-exclusive-operational-mode-custom-area-quarry-selection-area)
   - [7.2 Configurable 3D Area Boundary & Sequential Corner Invariants](#72-configurable-3d-area-boundary--sequential-corner-invariants)
   - [7.3 Real-Time In-World Height Adjustment](#73-real-time-in-world-height-adjustment)
   - [7.4 In-World Ghost Grid Wireframes & Semantic Highlighting](#74-in-world-ghost-grid-wireframes--semantic-highlighting-blueprinthologramrenderer)
   - [7.5 Mining Confirmation Modal Screen](#75-mining-confirmation-modal-screen-miningconfirmmodalscreen)
   - [7.6 Mining Curation Modal Screen (`MiningCurationModalScreen`)](#76-mining-curation-modal-screen-miningcurationmodalscreen)
   - [7.7 Reverse Topological Top-Down Execution & Zero Air-Mining Guarantee](#77-reverse-topological-top-down-execution--zero-air-mining-guarantee)
   - [7.8 Universal Block Type Fidelity Across Demolition](#78-universal-block-type-fidelity-across-demolition-mine-mode)
   - [7.9 4-Tier Bedrock & Indestructible Immunity Safeguards](#79-4-tier-bedrock--indestructible-immunity-safeguards)
8. [Arcane Builder Levitation & Player-Like Ground Navigation](#8-arcane-builder-levitation--player-like-ground-navigation)
9. [Advanced Mob Pathfinding Engine](#9-advanced-mob-pathfinding-engine)
10. [Tactical Ordnance & Warrior Thrown Weapon Arsenal](#10-tactical-ordnance--warrior-thrown-weapon-arsenal)
11. [Data Components & Network Protocol Architecture](#11-data-components--network-protocol-architecture)
12. [Survival vs. Creative Mode Economy & Mechanics](#12-survival-vs-creative-mode-economy--mechanics)
13. [Builder Minion Stability, Anti-Oscillation & Placement Idempotency](#13-builder-minion-stability-anti-oscillation--placement-idempotency)
14. [Multi-Modal Blueprint Rotation & Arcane Build Flight Altitude Controls](#14-multi-modal-blueprint-rotation--arcane-build-flight-altitude-controls)
15. [Builder Block Phasing, Post-Construction Structure Egress & Guaranteed Perimeter Flank Spread](#15-builder-block-phasing-post-construction-structure-egress--guaranteed-perimeter-flank-spread)
16. [Free Survival Build & Mining Flight & Aquatic Safeguards](#16-free-survival-build--mining-flight--aquatic-safeguards)
17. [Visual Pathway Patrol System & Minion Escort Hierarchy](#17-visual-pathway-patrol-system--minion-escort-hierarchy)
    - [Autonomous Waypoint Patrol Engine](#autonomous-waypoint-patrol-engine-minionpatrolgoal-patrolroutemanager-patrolroute)
    - [Minion Escort Hierarchy & Squad Leaders](#minion-escort-hierarchy--squad-leaders-minionfollowleadergoal)
18. [Autonomous Agent System (`MinionRole.AUTO` Dynamic Evaluation)](#18-autonomous-agent-system-minionroleauto-dynamic-evaluation)
19. [Dual-Tier Panic Retreat & Emergency Citadel Call](#19-dual-tier-panic-retreat--emergency-citadel-call)
20. [Custom Blueprint Catalog Lifecycle & Decommissioning Safeguards](#20-custom-blueprint-catalog-lifecycle--decommissioning-safeguards)
21. [In-World Spatial Blueprint Capture ('DESIGN' Mode)](#21-in-world-spatial-blueprint-capture-design-mode)
    - [21.1 Sequential Left-Click Corner Selection & Invariance](#211-sequential-left-click-corner-selection--invariance)
    - [21.2 Real-Time 3D Holographic Volume Preview & Ghost Grid Rendering](#212-real-time-3d-holographic-volume-preview--ghost-grid-rendering-blueprinthologramrenderer)
    - [21.3 In-World Real-Time Height Adjustment](#213-in-world-real-time-height-adjustment-no-blocks-required)
    - [21.4 In-World Blueprint Capture Modal](#214-in-world-blueprint-capture-modal-blueprintcapturemodalscreen)
    - [21.5 Coordinate Normalization & Air Block Exclusion Engine](#215-coordinate-normalization--air-block-exclusion-engine)
    - [21.6 Deterministic Bottom-Up & Reverse Top-Down Topological Sorting](#216-deterministic-bottom-up--reverse-top-down-topological-sorting)
    - [21.7 Spatial Safeguards & Limits](#217-spatial-safeguards--limits)
    - [21.8 Server Synchronization & World Save Persistence](#218-server-synchronization--world-save-persistence)
    - [21.9 Granular Blueprint Palette Remapping & Material Replacement](#219-granular-blueprint-palette-remapping--material-replacement-design-save-gui)
22. [Unified Surface Anchoring Contract & Hollow Grid Mechanics](#22-unified-surface-anchoring-contract--hollow-grid-mechanics)
23. [Survival Crafting Recipes & Progression](#23-survival-crafting-recipes--progression)
24. [Cross-Version Compatibility Architecture (Minecraft 1.21.x Family)](#24-cross-version-compatibility-architecture-minecraft-121x-family)
25. [Smart Builder Transformations, Workstation Tool Blocks & Multi-Tier Supply Chains](#25-smart-builder-transformations-workstation-tool-blocks--multi-tier-supply-chains)
26. [Material Bill of Materials (BOM) & Resource Estimator GUI](#26-material-bill-of-materials-bom--resource-estimator-gui)
27. [3D Architectural Blueprint Explorer & Clarity Viewport Engine](#27-3d-architectural-blueprint-explorer--clarity-viewport-engine)
    - [27.1 Dedicated 3D Blueprint Explorer Screen](#271-dedicated-3d-blueprint-explorer-screen-blueprintexplorerscreen)
    - [27.2 3D Blueprint Clarity Overhaul & Architectural Viewport Engine](#272-3d-blueprint-clarity-overhaul--architectural-viewport-engine)
    - [27.3 Newest-First Custom Blueprint Ordering](#273-newest-first-custom-blueprint-ordering-slide-1-slot-1-default)
    - [27.4 Minion Waypoint Navigation Anti-Teleport & Pathing Jitter Resolution](#274-minion-waypoint-navigation-anti-teleport--pathing-jitter-resolution)
    - [27.5 Architectural 3D Palette Remapping & Save Choice Engine](#275-architectural-3d-palette-remapping--save-choice-engine)
    - [27.6 Zero-Lag Large Structure 3D Mesh Rendering Engine](#276-zero-lag-large-structure-3d-mesh-rendering-engine-blueprintmeshcache)
    - [27.7 Long-Range Container Logistics & Sub-Millisecond Chunk Querying](#277-long-range-container-logistics--sub-millisecond-chunk-querying)
    - [27.8 Autonomous Minion Roaming on Patrol Route Deletion](#278-autonomous-minion-roaming-on-patrol-route-deletion)
    - [27.9 Custom Blueprint Direct Renaming & Uncluttered Action Bar Architecture](#279-custom-blueprint-direct-renaming--uncluttered-action-bar-architecture)
28. [Minion Tactical Sneaking & Overhead Stealth](#28-minion-tactical-sneaking--overhead-stealth)
    - [28.1 Synchronized Commander Sneaking & Squad Posture](#281-synchronized-commander-sneaking--squad-posture)
    - [28.2 Complete Name Tag & Overhead Badge Stealth Suppression](#282-complete-name-tag--overhead-badge-stealth-suppression)
    - [28.3 Stealth Creep Pacing](#283-stealth-creep-pacing)
29. [Sovereign Barrier Mode & Protective Defense Perimeters](#29-sovereign-barrier-mode--protective-defense-perimeters)
    - [29.1 Defensive Purpose & Autonomous Harvesting Immunity](#291-defensive-purpose--autonomous-harvesting-immunity)
    - [29.2 Polygonal Multi-Node Boundaries & Point-in-Polygon Raycasting](#292-polygonal-multi-node-boundaries--point-in-polygon-raycasting)
    - [29.3 Unified Barrier Mode Controls](#293-unified-barrier-mode-controls)
    - [29.4 100% Uncluttered Clean Interior (Zero Center Monuments/Pillars)](#294-100-uncluttered-clean-interior-zero-center-monumentspillars)
    - [29.5 Barrier Dashboard, Dynamic Naming & Defunct Barrier Purging](#295-barrier-dashboard-dynamic-naming--defunct-barrier-purging)
    - [29.6 World Save Persistence & Network Synchronization](#296-world-save-persistence--network-synchronization)
30. [Sequential Job Queueing, Overlapping Task Gating & Multiblock Sanitation](#30-sequential-job-queueing-overlapping-task-gating--multiblock-sanitation)
    - [30.1 Non-Blocking Sequential FIFO Job Execution & 30-Second Stall Roaming](#301-non-blocking-sequential-fifo-job-execution--30-second-stall-roaming)
    - [30.2 Overlapping Job Gating & Whole-Job Completion Guarantees](#302-overlapping-job-gating--whole-job-completion-guarantees)
    - [30.3 Zero-Hitch Mid-Air Transition Between Blueprint & Mining](#303-zero-hitch-mid-air-transition-between-blueprint--mining)
    - [30.4 Multiblock Bed Sanitation & Paired Completion](#304-multiblock-bed-sanitation--paired-completion)
31. [Advanced Combat Queuing, Survival Logistics, Escort Continuity & Aquatic Engineering](#31-advanced-combat-queuing-survival-logistics-escort-continuity--aquatic-engineering)
    - [31.1 Clustered Multi-Target Attack System & Non-Interrupting Target Chaining](#311-clustered-multi-target-attack-system--non-interrupting-target-chaining-commandscepteritem-minionentity)
    - [31.2 Auto Mode Survival Mining Inventory Retention & Unified Builder Logistics](#312-auto-mode-survival-mining-inventory-retention--unified-builder-logistics-minionharvestinghelper-minionbuildgoal-constructionmanager)
    - [31.3 Post-Build & Post-Mine Follow State & Escort Preservation](#313-post-build--post-mine-follow-state--escort-preservation-constructionmanager-minionformationfollowgoal)
    - [31.4 Recent Picked Blocks Sidebar Panel in Design Block Picker](#314-recent-picked-blocks-sidebar-panel-in-design-block-picker-blockpickermodalscreen)
    - [31.5 Unrestricted Marine Flight & Underwater Construction Protections](#315-unrestricted-marine-flight--underwater-construction-protections-commandscepteritem-buildflightmanager-minionentity-minionbuildgoal)
32. [Builder Minion Survival Never-Stall Engine, Virtual Transformations & Palette Fallbacks](#32-builder-minion-survival-never-stall-engine-virtual-transformations--palette-fallbacks)
    - [32.1 Non-Block to Block Multi-Tier Supply Chains & Crafting Pipelines](#321-non-block-to-block-multi-tier-supply-chains--crafting-pipelines)
    - [32.2 Virtual Items & In-World Tool Transformations](#322-virtual-items--in-world-tool-transformations)
    - [32.3 Smart Task Queueing & Deficiency Cooldown](#323-smart-task-queueing--deficiency-cooldown)
    - [32.4 Automatic Backpack Hygiene & Surplus Item Offload](#324-automatic-backpack-hygiene--surplus-item-offload)
    - [32.5 Survival Block Filtering & Safe Palette Fallbacks](#325-survival-block-filtering--safe-palette-fallbacks)
    - [32.6 Physical Placement Safeguards](#326-physical-placement-safeguards)
    - [32.7 Autonomous Water Procurement & Barrier Bypass Safeguards](#327-autonomous-water-procurement--barrier-bypass-safeguards)
33. [Neutral Standby Mode (DEFAULT) & Pass-Through Architecture](#33-neutral-standby-mode-default--pass-through-architecture)
    - [33.1 Complete Vanilla Pass-Through Execution](#331-complete-vanilla-pass-through-execution)
    - [33.2 Dual-Hand Off-Hand & Main-Hand Invariance](#332-dual-hand-off-hand--main-hand-invariance)
    - [33.3 Standby Hub GUI Integration & Symmetrical 8-Mode Grid](#333-standby-hub-gui-integration--symmetrical-8-mode-grid)
34. [Survival Living Substrates, Compound Block Assembly & Organic Growth Biology](#34-survival-living-substrates-compound-block-assembly--organic-growth-biology)
    - [34.1 Living & Spreading Substrates (`GRASS_BLOCK`, `MYCELIUM`, `NYLIUM`)](#341-living--spreading-substrates-grass_block-mycelium-nylium)
    - [34.2 Bone Meal Catalysis & Instant Transformation](#342-bone-meal-catalysis--instant-transformation)
    - [34.3 Compound Items, Potted Plants & Double-Block Assembly](#343-compound-items-potted-plants--double-block-assembly)
    - [34.4 Dynamic BlockState Equality (`ConstructionSession.isSatisfiedBlockState`)](#344-dynamic-blockstate-equality-constructionsessionissatisfiedblockstate)
    - [34.5 Survival Unobtainable Fallbacks](#345-survival-unobtainable-fallbacks)
35. [Architect Design Flight & Airborne Minion Anti-Fall Ground-Tracking](#35-architect-design-flight--airborne-minion-anti-fall-ground-tracking)
    - [35.1 Architect Aerial Flight in Design Mode (`DESIGN`)](#351-architect-aerial-flight-in-design-mode-design)
    - [35.2 Minion Anti-Fall Teleportation & Airborne Ground-Tracking](#352-minion-anti-fall-teleportation--airborne-ground-tracking)
36. [Modpack Compatibility Pack (Cross-Mod Support)](#36-modpack-compatibility-pack-cross-mod-support)
    - [36.1 Mod-Safe Registry-ID Blueprint Persistence](#361-mod-safe-registry-id-blueprint-persistence)
    - [36.2 Fabric Transfer API Modded Storage Integration](#362-fabric-transfer-api-modded-storage-integration)
    - [36.3 Dynamic RecipeManager Modded Auto-Crafting](#363-dynamic-recipemanager-modded-auto-crafting)
    - [36.4 Tag- & Component-Based Modded Gear, Weapons & Tools](#364-tag---component-based-modded-gear-weapons--tools)
37. [Blueprint Marketplace (SBM) & Local Blueprint Sharing](#37-blueprint-marketplace-sbm--local-blueprint-sharing)
    - [37.1 Marketplace Entry Points & 3D Preview Browser](#371-marketplace-entry-points--3d-preview-browser)
    - [37.2 Curated Category Taxonomy, Feed Filters & Searchable Dropdown](#372-curated-category-taxonomy-feed-filters--searchable-dropdown)
    - [37.3 Lossless Blueprint JSON Codec & Local .blueprint.json Exchange](#373-lossless-blueprint-json-codec--local-blueprintjson-exchange)
    - [37.4 Text-Only Creator Profiles, Badges, Allowlisted Handles & Top 3 Pins](#374-text-only-creator-profiles-badges-allowlisted-handles--top-3-pins)
    - [37.5 In-Game 🔔 Notifications, 2-Stage Account Deletion, Milestones & Deep Links](#375-in-game--notifications-2-stage-account-deletion-milestones--deep-links)
    - [37.6 Bounded Hybrid Caching, Real-Time Writes & Privacy Compliance](#376-bounded-hybrid-caching-real-time-writes--privacy-compliance)
38. [Server Administration, Permissions & Multiplayer Governance](#38-server-administration-permissions--multiplayer-governance)
    - [38.1 Server Config (`SovereignServerConfig`) & S2C Sync (`SyncServerConfigPayload`)](#381-server-config-sovereignserverconfig--s2c-sync-syncserverconfigpayload)
    - [38.2 Permissions (`SovereignPermissions`) & Land-Claim Protection (`MinionWorldProtectionHelper`)](#382-permissions-sovereignpermissions--land-claim-protection-minionworldprotectionhelper)
    - [38.3 Audit-Logged `/sovereign` Admin Command Suite (`SovereignAdminCommands`) & `README_SERVER_ADMIN.txt`](#383-audit-logged-sovereign-admin-command-suite-sovereignadmincommands--readme_server_admintxt)
39. [Large-Area Performance, Internal `16×16` Sectors, Exact Builds & Exact Teleport Recall](#39-large-area-performance-internal-1616-sectors-exact-builds--exact-teleport-recall)

---

## 1. Sovereign Command Scepter (`CommandScepterItem`)

The **Sovereign Command Scepter** is a high-tier tactical relic allowing players to command minion thralls, recruit mobs into servitude, and orchestrate automated multiblock construction.

```
                                       [Sovereign Command Scepter]
                                                   │
         ┌───────────────────┬─────────────────────┼─────────────────────┬───────────────────┐
         ▼                   ▼                     ▼                     ▼                   ▼
   [Shift + Right-Click] [BUILD Mode: Ground]  [MINE Mode: Ground]  [RECRUIT Mode: Mob]   [Tactical Broadcast]
    Open Command Hub GUI  Anchor Construction   Anchor Area Mine     Enthrall Mob into     FOLLOW / STAY
    (Or press [V] key)    (Sneak: Dismantle)    & Deconstruction     Minion Thrall         Radius: 64 blocks
```

### Technical Specifications

- **Identifier**: `modid-mmcli-agent-modding:command_scepter`
- **Class**: `com.example.item.custom.CommandScepterItem`
- **Creative Tabs**: `ItemGroups.COMBAT` and `ItemGroups.TOOLS`
- **Rarity**: `Rarity.EPIC` (purple item name with persistent enchanted glint)
- **Max Stack Size**: `1` (single handheld focus)

### 8 Operating Modes (`CommandMode`)

The scepter cycles through 8 distinct operational modes via **Sneak + Right-Click** (in air) or the Command Hub GUI:

1. **`FOLLOW`** (`0.8F` pitch, `§aFollow`): Directs matching squad thralls to break stationary posts, assemble into formation, and escort the commander.
2. **`STAY`** (`1.0F` pitch, `§eStay`): Directs matching squad thralls to halt movement and hold ground at attention.
3. **`MINE`** (`1.4F` pitch, `§6Mine`): Directs builders to begin top-down deconstruction of clicked multiblock structures or 3D terrain volumes. Supports dual sub-modes: **`DIRECT`** (instant point-and-click structure/ground dismantle up to 96m) and **`AREA`** (configurable 3D boundary mining with sequential corner selection `Pos1` ➔ `Pos2`, real-time height adjustment, and confirmation modal). Grants the commander **Arcane Mining Flight** (`§6✦ Quarry Aerial Surveyor`) in Survival mode.
4. **`BUILD`** (`1.6F` pitch, `§bBuild`): Projects blueprint holographic wireframes and anchors new multiblock construction sessions. Grants the commander **Arcane Build Flight** (`§b✦ Arcane Build Flight Active`) in Survival mode.
5. **`DESIGN`** (`1.7F` pitch, `§dDesign`): Sequential left-click spatial corner selection (1st left-click sets `Pos1`, 2nd left-click sets `Pos2`, subsequent left-clicks restart a new selection cycle) with real-time in-world holographic ghost grid structure rendering (semantic color-coded block outlines for doors, lighting, containers, stairs, and masonry) to capture, normalize, and compile existing world structures into custom blueprints.
6. **`RECRUIT`** (`1.8F` pitch, `§dRecruit`): Targets wild or enemy mobs to transfigure them into loyal minion thralls.
7. **`PATHWAY`** (`2.0F` pitch, `§3Pathway`): Projects 3D block wireframe checkpoints and establishes autonomous looping patrol routes across customizable color channels (starting with single default Route 1 🟡 Gold and newest-first custom route creation).
8. **`DEFAULT`** (`0.6F` pitch, `§7Default`): **Neutral Standby Mode**. Scepter completely suppresses tactical overrides, passing 100% of block, mob, and item interactions through to vanilla Minecraft gameplay in both main hand and off-hand. Open chests, operate crafting tables/furnaces, trade with villagers, breed animals, and eat food normally while holding the scepter. Press **`V`** or Sneak + Right-Click in air to access tactical commands.

> [!TIP]
> **Contextual Combat Control**:
> Operating mode `ATTACK` is retired. Combat is handled dynamically: quick-tap an enemy to focus-fire, or channel the 90° forward sector to launch a coordinated mass attack on an entire enemy formation!

### Long-Range Crosshair Targeting (64.0D Reach)

The scepter features an integrated 64-block line-of-sight raycasting engine:

- **Direct Minion Selection**: Aiming crosshair at an owned minion and right-clicking toggles unit selection with audio/visual feedback (chime + hearts to select; bass + smoke to deselect). Selected minions display team glowing outlines and an amber star in their overhead badge.
- **Selective Ground Waypoint Pings**: Right-clicking terrain up to 64 blocks away drops a ground beacon beam (`END_ROD` + `GLOW`). Selected minions matching the active squad channel sprint to the ping and automatically arrange into tactical combat stations, holding position upright at attention in the unified **Stationed** position (`holdingPosition == true`, `guardAnchorPos` set). Deployed minions are **automatically deselected** (`minion.setSelected(false)`), clearing selection outlines and freeing the commander's selection buffer for immediate subsequent squad micro-management without requiring manual deselection inputs.
- **Hostile Focus-Fire Raycasting**: Aiming crosshair directly at a hostile mob up to 64 blocks away and right-clicking issues a squad-wide focus-fire ping, accompanied by war drum cadences and crit particles.
- **Direct Scepter Follow & Single-Click Station Toggle**: Right-clicking an owned minion while it is stationed (either via an RTS Waypoint Ping or close-up guard) immediately commands that individual unit to break guard stance and follow master on the very first click, unifying waypoint and close-up stationing.
- **Skyward Broadcast Directives**: Right-clicking the open sky broadcasts the active mode (`FOLLOW` or `STAY`) to all matching squad units within 64 blocks.
- **Rapid Army Deselection**: In-world Sneak + Left-Click against any block in non-`BUILD` modes immediately deselects all active minions with bass audio and smoke puffs.

### Banner of Courage (Channeled 90° Forward Sector & Real-Time Highlighting)

- **90° Directional Forward Sector**: Holding right-click in `FOLLOW`, `STAY`, `RECRUIT`, or idle `PATHWAY` mode projects a unified expanding 90° forward conical sector (fan) aligned with the commander's horizontal line-of-sight yaw ($\pm 45^\circ$ FOV), extending smoothly from 3.0 up to 16.0 blocks away over 36 ticks (`computeSectorRadius` shared identically across client preview and server release) with rising pitch chime audio.
- **Visual 3D Holographic Sector Outline (`SectorCallHologramRenderer`)**: Renders a crisp dual-tier 3D wireframe 90° wedge (ground arc, waist-height crest arc, mid-range guide ring, `±45°` boundary rays, and vertical corner struts) via `WorldRenderEvents.AFTER_TRANSLUCENT` plus subtle server `PORTAL`/`FLAME` rays for multiplayer observers. The outline shifts dynamically between **Sovereign Gold** (Rally), **Crimson Red** (Targets Locked / Mass Assault), and **Tactical Cyan** (Sneaking `PATHWAY` dispatch).
- **Real-Time Targeting Illumination (`MinecraftClientMixin` & `WorldRendererMixin`)**:
  - While charging, eligible owned minions inside the expanding 90° sector immediately illuminate with squad-colored glowing outlines and emit beacon sparkle particles in real time. Minions outside the cone or ineligible units (e.g., builders/passive units during Mass Assault, or patrolling units during peaceful Rally) have their preview glow kept off.
  - All other valid targetable mobs inside the 90° sector illuminate instantly on the client with **crimson glowing outlines** (`0xFF3B30`) plus `ANGRY_VILLAGER` / `CRIT` particle cues. Villagers, wandering traders (`MerchantEntity`), iron golems (`IronGolemEntity`), armor stands, invulnerable/invisible entities, the commander's mount or tamed pets, and scoreboard teammates are strictly excluded (`isSectorTargetableEntity`) and never highlighted or attacked.
- **Coordinated Mass Assault on Release**:
  - If hostile mobs are enclosed in the 90° sector upon release, minions automatically unleash a coordinated **Mass Attack**! Frontline enemies are assigned to melee fighters, while backline or ranged enemies are assigned to archers. The attack is heralded by a raid horn fanfare (`SoundEvents.EVENT_RAID_HORN`) and war drum cadences. Villagers and iron golems caught in the cone are never included in the mass assault.
  - **Minion State Preservation (No Forced Following)**: Minions do **not** follow the player when attacking. Minions in hold position, following patrol routes, or freely roaming remain in their respective states throughout combat:
    - **Stationed / Hold Position Units**: Preserve their guard anchor post (`guardAnchorPos`). Sitting minions without an anchor are anchored at their current position before standing up to fight. Upon defeating the enemies, they return directly to their guard anchor post via `returnToOwnerPostCombat()`.
    - **Patrol Route Units**: Retain their assigned route (`patrolRouteId`). Upon defeating enemies, `MinionPatrolGoal` naturally resumes their patrol loop without returning to the player.
    - **Roaming Units**: Remain unselected (`isSelected() == false`) and resume ambient wandering once the sector hostiles are destroyed.
    - **Following Units**: Previously selected minions remain selected and regroup into the player's marching ranks after combat.
- **Persistent 90° Mass Assault Queue Targeting (Multi-Target Chaining)**:
  - When the 90° forward sector encloses multiple hostile mobs upon release, all enclosed hostiles are sorted frontline-to-backline and assigned to each participating minion as a persistent combat queue via `minion.setAssaultTargets(enclosedHostiles)`.
  - **Sequential Target Eradication**: Minions do not disengage after slaying a single mob. Explicit player-ordered targets (from 90° Mass Assault or clicked clusters) persist in `explicitAssaultTargetIds` so `acquireNextAssaultTarget()` and `evaluateAutoRole()` chain through every ordered mob—including `DEFAULT_DISABLED` or unchecked `Targets` mob types—while keeping role, `PASSIVE`/`DEFENSIVE`, PvP, ally, villager, and golem protections intact. When an assigned mob is defeated (`onKilledOther`) or invalidated in `tick()`, the minion checks `hasAssaultTargets()`, selects the nearest alive enemy in the queue within a 48-block engagement radius (`2304.0D` sq blocks), resets melee chase tracking on target switch (preventing false unreachable flags), and continues fighting until **all selected enemies in the sector are eliminated**. `DEFENSIVE` minions are consistently excluded alongside `PASSIVE` from proactive Mass Assault and cluster-attack orders.
  - **Frontline vs. Backline Distribution**: Frontline melee combatants engage proximal targets, while ranged archers prioritize rearward and backline hostiles (`enclosedHostiles.size() - 1 - ...`).
  - **Formation Leash Preservation**: `MinionFormationFollowGoal` yields priority to the ongoing assault while alive queued targets remain in the engagement zone, preventing minions from prematurely disengaging back into marching formation during active combat.
  - **Graceful Post-Combat Regrouping**: Only after the entire assault queue is cleared does `returnToOwnerPostCombat()` trigger, returning stationed units to their guard posts, escorts to their squad leaders, and selected units to the commander while patrolling units resume their routes and roaming units wander.
  - **Tactical Override & Queue Flushing**: Issuing a panic retreat (Keybind `R` / `RetreatPayload`), dropping a ground waypoint ping, or commanding units to sit/hold immediately flushes the assault queue (`clearAssaultTargets()`), allowing instant tactical disengagement.
- **War Horn Blast & Focused Rally**: When no hostiles are enclosed, releasing sounds a goat horn blast (`SoundEvents.ITEM_GOAT_HORN_PLAY`), gathering all enclosed minions strictly within the 90° sector into the active squad channel, clearing stale guard posts, commanding them to `FOLLOW`, and discharging an arcane release burst along the 90° perimeter arc and boundary rays.
- **Channeled Mass Transfiguration**: If a target archetype role has been primed on the scepter (via the Command Hub GUI toggle bar or `TARGET_ROLE` data component), all minions enclosed in the 90° sector are automatically transfigured into that role, auto-equipped from their backpacks, enveloped in `ENCHANT` particles, and celebrated with a level-up chime (`SoundEvents.ENTITY_PLAYER_LEVELUP`).
- **Quick-Tap Preservation**: Quick taps (<8 ticks) instantly dispatch targeted raycast commands or blueprint placement without charging the sector or leaving residual glow states.

### 4-Quadrant Blueprint Rotation & Door Offset Beacons

In `BUILD` mode, commanders can rotate structures prior to placement:

- **Rotation Controls**: Pressing **`R`** (or clicking **`[ ↻ Rotate ]`** in the Command Hub GUI) rotates the structure 90° clockwise (0° → 90° → 180° → 270°). Left-clicking in `BUILD` mode performs standard attacks or block breaks and never accidentally rotates blueprints.
- **Door Offset Discovery**: The rotation engine automatically tracks lower door coordinates, projecting vertical sparkle beams (`HAPPY_VILLAGER` + `END_ROD`) and displaying the door's facing compass direction in the HUD actionbar (`§6🏗 [Name] §8| §bRotation: [Deg]° §8| §a🚪 Door: [Dir]`).

### Arcane Mob Recruitment (`RECRUIT` Mode)

- Right-clicking any living non-minion mob transfigures it into an obedient Minion Thrall bound to the player.
- Preserves existing worn armor and held items, binds the player's owner UUID, triggers arcane conversion particle VFX, and plays level-up chime audio.

### Interaction Matrix

| Interaction                        | Condition                             | Behavior                                                                                                                                                                                                    |
| :--------------------------------- | :------------------------------------ | :---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Left-Click**                     | `DESIGN` Mode (Air / Block / Entity)  | Sets sequential corner (`Pos1` on 1st click, `Pos2` on 2nd click, cycle on next click) without breaking blocks or attacking. Authoritative click handling prevents duplicate triggers.                      |
| **Left-Click**                     | `MINE` Mode (`AREA` Sub-Mode)         | Sets sequential mining corner (`Pos1` on 1st click, `Pos2` on 2nd click, cycle on next click) with fiery orange/amber wireframes without breaking blocks.                                                   |
| **Sneak + Left-Click**             | `DESIGN` Mode (Air / Block / Entity)  | Resets corners back to initial state (wipes `Pos1` & `Pos2`, plays bass tone, guarantees next click places `Pos1`).                                                                                         |
| **Sneak + Left-Click**             | `MINE` Mode (`AREA` Sub-Mode)         | Resets mining corners back to initial state (wipes `Pos1` & `Pos2`, plays bass tone, guarantees next click places `Pos1`).                                                                                  |
| **Right-Click (Quick Tap)**        | `DESIGN` Mode (with Pos1 & Pos2)      | Opens **Capture Custom Blueprint** modal (`BlueprintCaptureModalScreen`) on ground or air.                                                                                                                  |
| **Right-Click (Quick Tap)**        | `MINE` Mode (`AREA` with Pos1 & Pos2) | Opens **Mining Area Confirmation** modal (`MiningConfirmModalScreen`) on ground or air.                                                                                                                     |
| **Right-Click (Quick Tap)**        | `MINE` Mode (`DIRECT` Sub-Mode)       | Anchors point/structure dismantle session immediately up to 96m away.                                                                                                                                       |
| **Right-Click (Quick Tap)**        | Hostile Mob ($\le 64\text{D}$)        | Focus-fire attack order; squad units focus target with drum cadence.                                                                                                                                        |
| **Right-Click (Quick Tap)**        | Ground Block ($\le 64\text{D}$)       | Drops ground waypoint; selected squad units sprint, form up, hold station, and **automatically deselect**.                                                                                                  |
| **Right-Click (Quick Tap)**        | Owned Minion ($\le 64\text{D}$)       | Toggles unit selection (chime/hearts vs bass/smoke).                                                                                                                                                        |
| **`Cmd/Ctrl` + Right-Click**       | `FOLLOW` / `STAY` (Anywhere)          | Broadcasts active `FOLLOW` or `STAY` directive to active squad within 64-block radius anywhere—underground, indoors, or aiming at blocks/chests/entities (replaces sky-aiming).                              |
| **Hold Right-Click (>8 ticks)**    | Targets in 90° Sector                 | Projects 3D Crimson 90° sector outline & highlights valid mobs (excluding villagers, iron golems, armor stands, pets, and allies); launches coordinated **Mass Attack** while strictly preserving hold positions, patrol routes, and roaming states. |
| **Hold Right-Click (>8 ticks)**    | Minions in Sector                     | Projects 3D Gold 90° sector outline & highlights eligible minions; rallies, selects, and transfigures enclosed minions into primed role.                                                                                                         |
| **Sneak + Right-Click**            | Aiming at Air                         | Cycles scepter command mode forward (`FOLLOW` → `STAY` → `MINE` → `BUILD` → `RECRUIT`).                                                                                                                     |
| **Sneak + Right-Click**            | Owned Minion                          | Opens interactive **Minion Management GUI** (`MinionScreen`).                                                                                                                                               |
| **Sneak + Left-Click**             | Non-`BUILD`/`DESIGN` Modes            | Deselects all active minions immediately with bass/smoke feedback.                                                                                                                                          |
| **Left-Click**                     | `BUILD` Mode                          | Standard attack/break; does not rotate blueprint (blueprint rotation is done via **`R`** key or GUI).                                                                                                       |
| **Right-Click #1 / #2**            | `BUILD` Mode (`BLUEPRINT`)            | **Stage & Confirm**: #1 locks Sovereign Gold hologram + top-left HUD; #2 (after button release) confirms exact nudged anchor (`exactAnchor`).                                                               |
| **Arrow Keys / `Cmd`/`Ctrl`+`↑↓`** | While Blueprint Staged                | **Facing-Relative Nudge**: `↑↓←→` shifts 1 block along `-X/+X/-Z/+Z` relative to viewer facing; `Cmd+↑↓` (macOS) / `Ctrl+↑↓` (Windows/Linux) adjusts `±Y`.                                                  |
| **`Esc` Key**                      | While Blueprint Staged                | **Cancel Staging**: Dismisses staged blueprint without opening the pause screen.                                                                                                                            |
| **`Cmd + G` / `Ctrl + G`**         | Anytime / Command Hub                 | **Toggle Active Build & Mine Grid**: Hides/shows 3D hologram/ghost grid boxes for all active Blueprint, Area Build, and Mining jobs (also **`▦ Grid: ON/OFF`** in Command Hub header).                                         |
| **Shift + Left-Click**             | `BUILD` Mode                          | Standard attack/break; does not rotate blueprint.                                                                                                                                                           |
| **Press [V] Key**                  | In-Game Hotkey                        | Opens the **Command Hub GUI** (`CommandScepterScreen`).                                                                                                                                                     |
| **Press [R] Key**                  | `BUILD` Mode                          | **Rotate Blueprint**: Rotates hologram 90° clockwise (0° → 90° → 180° → 270°).                                                                                                                              |
| **Press [R] Key**                  | Other Modes                           | **Tactical Panic Retreat**: Sounds warning bell, clears minion targets, and recalls all units to formation.                                                                                                 |

---

## 2. Autonomous Minion Thralls (`MinionEntity`) & Spawn Egg

The **Minion Thrall** is an autonomous bipedal worker, builder, and combat entity bound to its summoning commander.

### Technical Specifications

- **Entity Identifier**: `modid-mmcli-agent-modding:minion`
- **Entity Class**: `com.example.entity.custom.MinionEntity`
- **Base Class**: `net.minecraft.entity.passive.TameableEntity`
- **Spawn Egg**: `modid-mmcli-agent-modding:minion_spawn_egg` (navy base `0x2C3E50`, arcane gold spots `0xF1C40F`)

### Combat Attributes & Movement Kinematics

- **Max Health**: `40.0` HP (20 hearts)
- **Base Armor**: `4.0` points (+ dynamic worn armor defense)
- **Movement Speed**: `0.30` base speed
- **Attack Damage**: `5.0` base physical damage (`+4.0` frontline damage bonus for Warriors via `WARRIOR_ATTACK_DAMAGE_BONUS`, raising unarmed strikes to `9.0` base damage and scaling all equipped melee weapons; Sentinels and Builders remain at base `5.0`).
- **Step Height**: `1.25D` base step height, allowing smooth traversal over slabs, stairs, and 1-block terrain steps without jumping.
- **Follow Tracking Range**: `64.0D` base tracking radius (`EntityAttributes.GENERIC_FOLLOW_RANGE`), enabling minions to acquire targets, maintain formation, and respond to orders across large battlefields.
- **Emergency Teleport Leash**: `64.0D` distance threshold (`TELEPORT_DISTANCE_THRESHOLD`), allowing units to engage distant hostiles and maneuver across complex terrain without prematurely snapping back to the commander.

### Upright Attention Stance & Posture

- Minions holding position or stationed on guard stand tall at full 100% height at attention.
- The legacy sitting offset (`-0.3125D`) and decoupled riding pose have been eliminated, ensuring units maintain a disciplined military posture on station.

### Clean-Slate Spawning & Dynamic Role Disarming

- **Bare-Handed Initialization**: Minions summoned via spawn egg or recruited from wild mobs initialize with empty equipment hands and an empty 9-slot backpack.
- **Dynamic Role Disarming**: When a minion's role changes (e.g. from Warrior to Builder), any equipped mainhand weapon incompatible with the new role is immediately disarmed and moved into the backpack, or dropped at feet if the backpack is full.
- **Warrior Combat Modality & Thrown Weapon Arsenal**: Warriors dynamically adapt combat styles based on their equipped arsenal:
  - **Frontline Melee & Vanguard Damage Boost**: Swords, axes, and maces trigger aggressive melee assault pathfinding backed by the `+4.0` Attack Damage bonus (`WARRIOR_ATTACK_DAMAGE_BONUS`), dealing ferocious damage with bare fists (`9.0` HP) or equipped weapons (`15.0` HP with Iron Sword, `16.0` HP with Diamond Sword).
  - **Visceral Audio-Visual Impact**: Every successful Warrior strike triggers server-side critical strike particles (`ParticleTypes.CRIT`, 12 particles) and impactful knockback audio (`SoundEvents.ENTITY_PLAYER_ATTACK_KNOCKBACK`), giving visceral sensory feedback to their heavy hits.
  - **Ranged Archery & Smart Crossbows**: Bows and crossbows trigger strafing ranged skirmishing AI (`MinionRangedAttackGoal`). Crossbows preload both idle and in combat (`CHARGED_PROJECTILES`), respect `Quick Charge` (`CrossbowItem.getPullTime`), `Multishot` spread, and `Piercing`, and fire **explosive Firework Rockets** (consuming 1 rocket from offhand/backpack, skipping flight-only rockets, and holding shots when blast safety blocks them).
  - **Blast-Aware Thrown Ordnance**: Frost Grenade Sticks and TNT Sticks allow warriors to lob tactical projectiles while checking thrower clearance and impact safety radii (`6.0m` TNT / `4.5m` Frost) against allies, villagers, golems, Sovereign Barriers, active/completed blueprints, land claims, and storage containers (respecting `allowFrostGrenadeTerrainGrief`).
  - **Trident Duality, Single-Instance Loyalty & Riptide**: Tridents engage in close-quarters melee ($\le 5.0\text{D}$) and thrown javelins ($5.0\text{D} < d \le 20.0\text{D}$). **Loyalty** tridents leave the minion's hand while in flight (NBT-persisted, zero visual/item duplication, auto-equip locked on that slot, void/unload/`8s` timeout restore, death-drop respecting Curse of Vanishing, and `TridentEntityMixin` deduplication). **Riptide** tridents are never thrown and launch wet spin-dash attacks (`3–14m`, lava/void/drop/ceiling safety, friendly-fire-free `tickRiptide`).
  - **Curse Safety**: Skips auto-equipping **Curse of Binding** armor (`PREVENT_ARMOR_CHANGE`, still removable in GUI) and respects **Curse of Vanishing** (`PREVENT_EQUIPMENT_DROP`) in the 9-slot backpack and mid-flight Loyalty trident on death.
- **Warrior Ranged vs. Melee Suppression**: When equipped with pure ranged weapons (bow, crossbow, frost grenade stick), melee strike behaviors are suppressed, allowing them to strafe and skirmish. When equipped with melee weapons, close-range combat engages automatically.

### Health Regeneration & Interactive Feeding

- **Passive Out-of-Combat Regeneration**: Regenerates 1.0 HP every 20 ticks (1.0s) when free from hostile combat for $\ge 40$ ticks (2.0s).
- **Interactive Healing**: Right-clicking an injured minion restores health:
  - **Food Items**: Restores health proportional to food hunger points.
  - **Gold Nugget**: Restores `+1.0` HP.
  - **Gold Ingot**: Restores `+4.0` HP.
  - **Gold Block**: Restores `+20.0` HP (full heal).
  - Triggers eating sound effects and rising heart particles.

### Allied Friendly-Fire & Damage Gating

- **Friendly-Fire Immunity & Attack Pass-Through**: Allied damage gating cancels incoming damage (UUID-safe across owner melee/sweep, allied minions, dead-minion/offline-owner projectiles via `ProjectileEntityAccessor`, and indirect projectiles/TNT) while Left-Click punches (`MinecraftClientMixin` + `ExampleModClient.resolveMeleePassThroughTarget` on `doAttack` and held `handleBlockBreaking`, skipping own minions and dying corpses onto enemies, rival players, rival minions, or blocks behind them) and player/ally projectiles (`ProjectileEntityMixin` + `MinionPvpTargetingHelper.isSameCommanderProjectile`) pass harmlessly through friendly squadmates (and ally-minion projectiles pass through their commander) without disturbing Right-Click minion equipping/interaction (`doItemUse`) or Scepter-mode minion selection.
- **In-Wall Suffocation Immunity**: Minions levitating, climbing, or standing within terrain obstacles, structures, or blocks are completely immune to `DamageTypes.IN_WALL` suffocation damage.

### Post-Combat Regrouping & Assault Queue Chaining (`assaultTargets`)

- **Assault Queue Lifecycle**:
  - `hasAssaultTargets()`: Validates and dynamic-prunes dead, removed, or out-of-world targets, returning `true` if alive enemies remain in the queue.
  - `getAssaultTargets()`: Returns an unmodifiable view of pending assault targets.
  - `acquireNextAssaultTarget()`: Automatically selects the closest living target in the queue within 48 blocks (`2304.0D` sq blocks), updates entity target, and sets sprint navigation at 1.35D.
  - `clearAssaultTargets()`: Immediately purges the queue upon retreat, ground repositioning, or hold directives.
- **Orderly Post-Combat Formation Return**: Only once the assault queue is completely empty (`hasAssaultTargets() == false`) does the minion increment `outOfCombatTicks` and execute `returnToOwnerPostCombat()`. If assigned a guard anchor or patrol, it returns to its station; if selected (`isSelected() == true`), it returns to its commander; unselected wandering minions remain in their area and resume normal wandering. Only selected minions ever follow the commander.

### Minion Hearts Health Display & Real-Time Visualization

To ensure commanders can monitor their thralls' vital status at a glance during combat and building operations, the mod provides real-time hearts health rendering across both in-world visual badges and management GUIs:

- **Dual-Layer Health Monitoring**:
  - **In-World Overhead Billboard**: Renders an animated hearts health bar directly above the minion's head (`MinionOverheadBadgeFeatureRenderer.getHealthDisplay`).
  - **GUI Preview Panel**: Renders a dedicated health plate at the base of the 3D entity preview in `MinionScreen`.
- **Automatic Server-Client Synchronization**: Powered directly by vanilla `LivingEntity.HEALTH` tracked data (`TrackedData<Float>`), updating smoothly on client displays whenever minions take damage or heal without requiring custom network packets.

### Singleplayer Host Auto-Adoption

- Server-side singleplayer host validation automatically evaluates ownership on server load, rebinding orphaned or unowned minions to the host player across offline development restarts.

### Direct Player Interactions (Without Scepter)

- **Unified Stationing & Single-Click Follow**:
  - Minions can be stationed up-close via empty-hand right-click or remotely up to 64m away via RTS Waypoint Pings. Both actions place the unit into the unified **Stationed** position (`isHoldingPosition()`).
  - Right-clicking any stationed minion with an empty hand immediately orders them to break station and follow the commander on the **very first click** (`setSitting(false)`, `setGuardAnchorPos(null)`, `setSelected(true)`).
  - Right-clicking a following minion with an empty hand stations them at their current position (`setSitting(true)`, `setGuardAnchorPos(pos)`, `setSelected(false)`).
  - Minion Screen status tooltips accurately show `§eStatus: §7Holding Position (Stationed)` for both forms of stationing.
- **Sneak + Right-Click**: Opens the **Minion Management GUI** (`MinionScreen`).

### Minion Spawn Egg (`MinionSpawnEggItem`)

- Summons minion thralls bound to the player in standby guard stance with level-up chime audio and heart particles.
- **Spawner Reconfiguration**: Right-clicking a vanilla mob spawner with the spawn egg reconfigures the spawner to produce Minion Thralls.

---

## 3. Tactical Army Architecture: Roles, Squads & Formations

### 3 Specialized Archetype Roles (`MinionRole`)

| Role           | Color        | Combat Profile                                                    | Primary Equipment                                                                                  | Behaviors                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
| :------------- | :----------- | :---------------------------------------------------------------- | :------------------------------------------------------------------------------------------------- | :-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **`WARRIOR`**  | Red (`§c`)   | Frontline Melee, Ranged Skirmish **&** Tactical Procurement Hunts | Swords, Axes, Maces, Tridents **OR** Bows, Crossbows, Thrown Ordnance (Frost Grenades, TNT Sticks) | **Offensive Vanguard & Hunter**: Frontline shock combatant empowered by a permanent `+4.0` Attack Damage bonus (`WARRIOR_ATTACK_DAMAGE_BONUS = 4.0D`), boosting unarmed fists to `9.0` base damage (vs. Sentinel/Builder `5.0`) and scaling all equipped melee weapons (`15.0` damage with Iron Sword; `16.0` with Diamond Sword). On-hit attacks trigger server-side critical strike particles (`CRIT`) and heavy knockback audio cues (`ENTITY_PLAYER_ATTACK_KNOCKBACK`). Features **Trident Duality** ($\le 5\text{D}$ melee, $5\text{D}\text{--}20\text{D}$ ranged javelin) with **Single-Instance Loyalty Throw/Catch** (`MinionCombatWeaponsHelper` + `TridentEntityMixin` dedupe), **Wet Riptide Spin-Dashes**, **Preloaded Crossbows** (`Quick Charge`/`Multishot`/`Piercing`/explosive Fireworks), **Blast-Aware TNT/Frost Ordnance**, and **Curse Safety**. Automatically accepts **Squad Material Procurement Contracts** commissioned by Builder thralls to hunt mob resources (wool, bones, slime, leather, etc.), synthesize refined goods, and deliver drops via peer logistics. Leads formation frontline ($+4.0\text{D}$ forward offset).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
| **`SENTINEL`** | Green (`§a`) | Perimeter Guard & Combat Medic                                    | Sword + Shield                                                                                     | **Defensive Bulwark, Combat Medic & Bastion Sentry**: Holds designated anchor; 8-block guard zone; 128-block leash freedom; prioritizes shields in offhand. Deals baseline `5.0` physical damage (unaffected by warrior damage boosts) to dedicate attributes to defensive endurance and squad sustain. **Wall-Penetrating "Hearing" & Sentry Senses**: Detects and targets hostiles through solid walls, closed doors, and floors/ceilings within 24m horizontal and 12m vertical via `ignoreVisibility()`. Emits sculk soul particles, sculk clicking SFX, and amethyst resonance cues when sensing obscured enemies, snapping gaze toward vibrations and dispatching nearby allied combat minions (within 16m) to investigate. **Warrior Combat Dual-Mode**: Sentinels fight like Warriors (actively scanning for hostiles via `MinionActiveTargetGoal`, using melee attack strikes at 1.35D speed, and wielding ranged/thrown weapons via `MinionRangedAttackGoal`) **ONLY if all nearby allied minions, friendly Iron Golems, Villagers, and player commanders need zero healing AND this minion is not actively/ready to channel Aegis self-healing**. The moment any nearby friendly minion, non-hostile Iron Golem, Villager, or commander takes damage (`health < maxHealth`) or the unit needs Aegis healing (`shouldSuppressCombatForHealing()`), combat goals cease immediately, break aggro (`setTarget(null)`), and prioritize medical support and defensive guarding. **Aegis of Restoration**: Autonomously channels healing—including **in-place while stationed (`STAY` / `isSitting()`)**—to the player commander, allied minions, non-hostile/allied **Iron Golems**, **Villagers**, and **self** under 70% HP within 10 blocks (prioritizing the wounded player commander, then most critical minion, Iron Golem, or Villager ally), restoring 6.0 HP (3 hearts) and granting Regeneration II for 5s with heart VFX, amethyst chime audio, and an action bar confirmation message (6s cooldown; fallback self-heal below 40% HP for dedicated Sentinels, below 70% HP for Auto units). Recognized as friendly teammates alongside Iron Golems and Villagers via `isAlliedTeammate()`. |
| **`BUILDER`**  | Blue (`§9`)  | Construction, Deconstruction & Logistics Procurement              | Pickaxes, Axes, Shovels                                                                            | Master architect, resource excavator, and logistics specialist. Autonomously constructs blueprints, deconstructs areas, quarries natural stone, harvests timber via agro-forestry (using bone meal for instant growth), self-crafts tools, shares blocks via peer energy beams, deploys supply depot chests, and commissions **Squad Material Procurement** contracts to nearby Warrior thralls for mob-derived construction materials. Equipped with **Ceiling Clearance Raycasts**, **Doorway Traversal Fallbacks**, **Line-of-Sight Hover Stations**, and **Self-Intersection Entombment Prevention**. **Absolute Non-Combatant**: Builders have complete combat immunity—they strictly never acquire targets, never retaliate, bypass all melee and ranged attack goals, and are completely excluded from assault orders and ally defense alarms.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       |

### Archetype Combat Specialization: Offensive Warriors vs. Defensive Sentinels

While both Warriors and Sentinels can engage hostile targets in melee combat, their tactical design philosophies, damage outputs, and battlefield roles are fundamentally distinct:

```
                          TACTICAL MELEE & COMBAT PROFILE COMPARISON
       ═══════════════════════════════════════════════════════════════════════════════
       Attribute / Metric            ⚔ WARRIOR                      🛡 SENTINEL
       ───────────────────────────────────────────────────────────────────────────────
       Base Unarmed Attack           9.0 HP (4.5 Hearts) [BOOSTED]  5.0 HP (2.5 Hearts) [BASELINE]
       Iron Sword Damage (+6)        15.0 HP (7.5 Hearts)           11.0 HP (5.5 Hearts)
       Diamond Sword Damage (+7)     16.0 HP (8.0 Hearts)           12.0 HP (6.0 Hearts)
       Netherite Sword Damage (+8)   17.0 HP (8.5 Hearts)           13.0 HP (6.5 Hearts)
       Frontline Damage Bonus        +4.0 Generic Attack Damage     +0.0 (None)
       On-Hit Feedback Visuals       Server CRIT Particle Bursts    Standard Hit Feedback
       On-Hit Feedback Audio         Knockback Impact SFX           Standard Hit SFX
       Sensory Perception            Line-of-Sight Only (canSee)    Wall-Penetrating "Hearing" (Echolocation)
       Vertical Sentry Reach         ±4.0D Standard Height          ±12.0D Expanded Bastion Reach
       Cover / Obscurity Memory      Drops aggro after 60t unseen   Infinite sensory tracking behind walls
       Echolocation Alert SFX/VFX    None                           Sculk Soul, Sculk Click & Amethyst Chime
       Outpost Mobilization Broadcast None                           Mobilizes idle combat allies within 16m
       Combat Primary Role           Offensive Shock Vanguard       Defensive Perimeter Guardian
       Secondary Combat Function     Ranged Skirmish / Javelin      Aegis Field Medic (6.0 HP heal)
       Offhand Preference            Dual Weapon / Ordnance / None  Defensive Shield (Block Stance)
       Formation Depth Offset        +4.0D Forward (Spearhead)      +1.8D Forward (Protective Escort)
       Dynamic AUTO Role Trigger     Hostiles ≤ 16m or Combat       Allies < 70% HP or Guard Post
       Aggro Break Threshold         Never (Fights to eradicate)    Immediately breaks aggro if
                                                                    any ally health < 100%
       ═══════════════════════════════════════════════════════════════════════════════
```

- **Offensive Shock Vanguard (`WARRIOR`)**:
  - Engineered for pure offensive devastation. Powered by `MinionEntity.WARRIOR_ATTACK_DAMAGE_BONUS = 4.0D`, Warriors hit significantly harder whether fighting bare-fisted or wielding forged weaponry.
  - An unarmed Warrior punches for `9.0` damage—almost double a Sentinel's bare-handed `5.0` damage—allowing newly spawned or disarmed warriors to fend off zombies, skeletons, and spiders with lethal efficiency.
  - Armed with a Diamond Sword, a Warrior inflicts `16.0` damage per strike, cleaving through enemy formations with critical strike particle bursts (`ParticleTypes.CRIT`) and sharp knockback sound cues (`SoundEvents.ENTITY_PLAYER_ATTACK_KNOCKBACK`).
- **Active Shield Defense, Axe Disables & Beacon Buff Sharing (`MinionEntity`)**:
  - Minions carrying a Shield raise active shield blocking cleanly when threatened (`tickShieldBlocking`, gated at `<= 5m` for melee chase or `<= 10m` against ranged/recent hits so shields never slow distant pursuits), negate incoming non-bypassing hits (`tryShieldBlockDamage`) with authentic shield durability/audio, and enter a standard axe disable cooldown (`shieldDisableCooldownTicks`) when hit by axe attackers.
  - Owned minions operating within active vanilla `BeaconBlockEntity` radii periodically inherit beacon status effects (`tickBeaconEffects`) matching players.
  - Post-construction and post-mining idle roaming anchors around `postWorkAnchorPos` (`WanderAroundFarGoal` `14`-block radius cap) so free-roaming workers stay near completed bases rather than wandering across biomes.
  - Positioned at the vanguard ($+4.0\text{D}$ forward) in formation battle ranks to intercept threats before they can reach the commander or civilian builders.
- **Defensive Perimeter Guardian & Combat Medic (`SENTINEL`)**:
  - Engineered for defense, tactical durability, and battlefield longevity. Sentinels remain at the standard `5.0` base physical damage, intentionally eschewing bonus attack damage to focus their operational priority on squad preservation.
  - Rather than relentlessly pursuing hostiles, Sentinels anchor defensive perimeters (8-block radius) and wield offhand shields to absorb incoming fire.
  - **Wall-Penetrating "Hearing" & Sentry Senses (`MinionActiveTargetGoal`, `MinionEntity.hasSentrySense()`)**:
    - Unlike Warriors who require uninterrupted line of sight (`canSee == true`), Sentinels possess supernatural acute hearing and vibrational echolocation (`TargetPredicate.createAttackable().ignoreVisibility()`).
    - **Expanded Bastion Search Volume**: Detects hostile intruders within 24 blocks horizontally and an expanded vertical ceiling/floor search box of $\pm 12.0\text{D}$ (vs. standard $4.0\text{D}$ for Warriors), detecting underground miners or intruders infiltrating battlements above and below.
    - **Echolocation Alert & Vibration Feedback**: Detecting an enemy concealed behind walls triggers `triggerSentinelSentrySenseAlert()`. The Sentinel snaps its head directly toward the vibration vector, emits teal sculk soul particles (`SCULK_SOUL`) and enchanting glyphs (`ENCHANT`), and rings out with sculk sensor clicks (`BLOCK_SCULK_SENSOR_CLICKING`) and resonant amethyst vibrations (`BLOCK_AMETHYST_BLOCK_RESONATE`). Echolocation pulses continue every 20 ticks (1.0s) while tracking an obscured enemy.
    - **Tactical Outpost Mobilization**: The alert immediately rallies nearby allied combat minions (Warriors and Sentinels within 16 blocks lacking an active target) to investigate and intercept the detected hostile.
    - **Unbroken Sensory Tracking**: While Warriors abort engagement after losing sight for 60 ticks (`unseenMemoryTicks`), Sentinels maintain continuous sensory lock on obscured hostiles, navigating along paths or flanking cover until line of sight is gained for ranged or melee strikes.
  - Equipped with **Aegis of Restoration**, Sentinels constantly monitor the health of commanders, allied minions, and friendly Iron Golems. The moment an ally is damaged, the Sentinel immediately breaks combat aggro, retreats from the frontline, and channels restorative healing (restoring 6.0 HP and applying Regeneration II).
- **Civilian Architect & Absolute Combat Immunity (`BUILDER`)**:
  - Engineered exclusively for construction, mining, and logistics. Builder minions possess **100% complete combat immunity** and zero combat AI.
  - **Strict Target Rejection**: `setTarget(LivingEntity)` and `isTargetAllowed(LivingEntity)` unconditionally reject and clear non-null targets for builders. Transitioning to `BUILDER` immediately sets target to null and clears assault target queues.
  - **Full AI Combat Goal Suppression**: Melee attack (`MeleeAttackGoal`), ranged attack (`MinionRangedAttackGoal`), retaliation (`RevengeGoal`), owner combat tracking (`TrackOwnerAttackerGoal`, `AttackWithOwnerGoal`), and squad leader combat tracking (`TrackLeaderAttackerGoal`, `AttackWithLeaderGoal`) are strictly suppressed and cannot start for builders.
  - **Tactical Signal & Command Exclusion**: Builders are filtered out from player scepter attack orders (Mass Assault cone sweeps, targeted clicks, `ATTACK` mode broadcasts), Sentinel echolocation alarms, and Patrol Route breach alerts.
  - **Non-Aggressive Physical Attacks**: `tryAttack` and `shootAt` immediately return `false`/no-op for builders, preventing tool-swinging melee or ranged damage against mobs.
  - **Dynamic Adaptation in `AUTO` Mode**: Minions in `AUTO` mode follow a strict priority chain: stay in **Warrior** continuously while actively fighting threats (stopping healing/building cleanly); once threats clear, switch into **Sentinel** and remain Sentinel until itself and all eligible allies within 10m reach `>= 70%` HP before starting any blueprint; build/mine in **Builder** when safe and everyone is `>= 70%` HP; and rest in **Sentinel** standby using direct line-of-sight checks when idle.
- **Dynamic AUTO Role Adaptation**:
  - Minions operating under `MinionRole.AUTO` evaluate their environment every 5 ticks (and react immediately when taking damage):
    - **Combat Only (`WARRIOR`)**: If actively targeting, recently attacked (`<= 40` ticks self / `<= 60` ticks owner), pursuing assault targets, or seeing visible hostiles within 16m, they switch to and stay strictly in **Warrior** until all threats are cleared (gaining `+4.0` Attack Damage and ranged/melee combat AI).
    - **Recovery (`SENTINEL` `< 70%` HP)**: Once threats are clear, if this minion itself or any nearby owner, minion, Iron Golem, allied player, or Villager within 10m is `< 70%` HP, they adapt to **Sentinel** (including in-place while stationed in `STAY`), remaining Sentinel across Aegis cooldowns until everyone reaches `>= 70%` HP—even pausing newly placed blueprints until healing completes.
    - **Work (`BUILDER`)**: Once safe and everyone nearby is `>= 70%` HP, active construction or mining sessions within 128m (`112m` if sitting) shift them into **Builder**.
    - **Peacetime Standby (`SENTINEL`)**: When peaceful, healed (`>= 70%` HP), and idle with no active blueprints or mines, `AUTO` rests in **Sentinel** (requiring direct LOS rather than wall-penetrating cave hearing).

### 5 Tactical Squad Channels (`SquadGroup`)

Commanders can organize forces into discrete squad channels or issue army-wide directives:

- **`ALL`** (`§f`, White): Army-wide wildcard broadcast channel.
- **`ALPHA`** (`§c`, Red `0xE74C3C`): Shock vanguard division.
- **`BRAVO`** (`§9`, Blue `0x3498DB`): Heavy bulwark division.
- **`CHARLIE`** (`§a`, Green `0x2ECC71`): Scout and archery division.
- **`DELTA`** (`§6`, Gold `0xF39C12`): Engineering and demolition division.

### Ranked Army Line Formations (`MinionFormationFollowGoal`)

When following the commander or holding waypoint stations, minions deploy into straight, parallel military battle ranks (lines of 4 units) with uniform forward depth per rank line:

```
                            [Commander / Master] (Yaw)
                                       │
     Line -1 (Rank 1): [W4]     [W5]   │   [W6]     [W7]      ◄── Warrior Line 1 (+2.0 forward)
     Line  0 (Rank 0): [W2]   [W0]     │     [W1]   [W3]      ◄── Warrior Line 0 (+4.0 forward)
                       (-3.6) (-1.35)  │    (+1.35) (+3.6)
                                       │
                       [S2]   [S0]     │     [S1]   [S3]      ◄── Sentinel Midline (+1.8 forward)
                                       │
                                   [Master]
                                       │
                       [B2]   [B0]     │     [B1]   [B3]      ◄── Builder Rearguard (-2.0 rear)
```

- **Straight Parallel Battle Ranks**: Every 4 units in a role share the exact same `forwardOffset`, eliminating curving arcs or wedges and presenting a disciplined military battle front.
- **Frontline Lines (Warriors)**: $+4.0\text{D}$ forward (stepping back $2.0\text{D}$ per rank line), intercepting head-on threats with both melee swordsmen and archers.
- **Midline Escort Lines (Sentinels)**: $+1.8\text{D}$ forward, providing an immediate defensive bulwark shielding the commander within an expanded 128-block leash.
- **Rearguard Support Lines (Builders)**: $-2.0\text{D}$ rear, staying tucked safely behind the commander.
- **Open Central Command Lane**: Inner units flank at $\pm 1.35\text{D}$ and outer units at $\pm 3.60\text{D}$, leaving an open central corridor for the commander to lead, aim scepters, and shoot without friendly obstruction.
- **Movement Hysteresis Yaw Anchoring**: Formation heading locks during stationary camera sweeps ($\le 0.04\text{ blocks}^2$ displacement), preventing minions from orbiting dizzyingly when the player looks around.
- **Formation Anti-Jitter & Mutual Push Suppression**: Minions suppress mutual physical collision shoving (`pushAwayFrom`) between allied minions when idle, guarding, or standing in formation, preventing units from jostling each other out of alignment. Consistent `walkableY` resolution and arrival velocity zeroing eliminate station-hunting oscillations.
- **Universal Arcane Levitation Traversal & Anti-Skyrocket Safety**: All minions possess 3D Arcane Levitation mobility for navigating vertical terrain, descending cliffs ($\Delta Y < -1.5\text{D}$), ascending bluffs ($\Delta Y > 1.25\text{D}$), and vaulting obstacle stalls. Upward lift is ceiling-restricted to above-target vectors ($\Delta Y > 0.5\text{D}$) or short obstacle hops, non-builder thralls are capped at 40 levitation ticks with auto-landing over solid ground, and melee warriors immediately ground themselves when engaging ground combat targets to prevent launching into the stratosphere.

### Automatic Waypoint Combat Formations & Auto-Deselect Flow

When the commander drops a ground waypoint ping, selected minions automatically deploy into their respective Ranked Army Lines facing the commander's line-of-sight yaw:

- **Automatic Selection Clearance**: Selected minions dispatched to the waypoint are immediately deselected (`setSelected(false)`). Their overhead star and squad glowing outlines extinguish as they lock into stationary guard attention at the destination coordinates.
- **Warriors**: Form straight battle lines ahead of the objective.
- **Sentinels**: Form protective bulwark lines behind the vanguard.
- **Builders**: Form disciplined support and logistics lines to the rear.
- **Safe Surface & Headroom Detection**: Evaluates vertical column to ensure stations land on solid ground with 2 blocks of clear headroom.
- **Elevation Gliding**: If the designated waypoint is elevated on a ledge or down in a ravine ($\Delta Y > 1.25\text{D}$ or $\Delta Y < -1.5\text{D}$), minions engage Arcane Levitation to glide smoothly to their designated formation slots.

### Formation Geometries

Commanders can also choose overarching formation shapes via the Command Hub GUI:

- **`WEDGE`**: Arrowhead wedge spearheading forward.
- **`LINE`**: Lateral battle line perpendicular to commander heading.
- **`BOX`**: Defensive perimeter box surrounding the commander.

---

## 4. Client Visuals, Holograms & Overhead Crest Badges

### Billboarded Overhead Crest Badges & Hearts Health Display (`MinionOverheadBadgeFeatureRenderer`)

Floating billboard badges render directly above each minion's head using exact LIFO matrix reversal:

- **3-Line Vertical Layout**:
  - **Line 1 (Top Line, $y = -\text{LINE\_SPACING}$)**: **Squad Banner** — Displays squad flag, name, Roman numerals (`⚑ SQUAD ALPHA [I]`), and an amber star (`§6★ `) when selected.
  - **Line 2 (Middle Line, $y = 0.0\text{F}$)**: **Role Crest** — Displays tactical icon and role (`⚔ WARRIOR`, `🛡 SENTINEL`, etc.) with an amber `[HOLD]` indicator when stationed.
  - **Line 3 (Bottom Line, $y = +\text{LINE\_SPACING}$)**: **Hearts Health Bar** — Real-time hearts health visualization (`getHealthDisplay(float health, float maxHealth)`).
- **Dynamic Heart Glyph Formatting (`getHealthDisplay`)**:
  - **10-Heart Visual Scale**: Renders up to 10 heart glyphs (`TOTAL_HEARTS = 10`, glyph `❤`).
  - **Vivid Color Contrast**: Filled hearts render in vibrant red (`§c❤`), while missing/depleted health renders in dark gray (`§8❤`), followed by exact numeric HP (`§f[current]/[max]`, e.g. `§c❤❤❤❤❤§8❤❤❤❤❤ §f20/40`).
  - **Boundary Safeguards**: Damaged minions ($0 < \text{HP} < \text{Max}$) never display 100% filled hearts, and living minions ($\text{HP} > 0$) never display 0 filled hearts, guaranteeing immediate visual injury recognition.
- **Two-Pass Fullbright Rendering**:
  - Pass 1: Translucent see-through pass with background plate (`0x20FFFFFF`) visible through solid terrain walls.
  - Pass 2: High-contrast normal pass with full opacity text and transparent plate when in direct line of sight.
  - Rendered with `LightmapTextureManager.MAX_LIGHT_COORDINATE` for crisp, fullbright legibility in deep caves, underwater trenches, and midnight skirmishes.

### In-World Tactical HUD Overlays (`BuildModeControlsHudRenderer`, `SquadCommandHudRenderer`)

- **Build Mode Controls Card (`BuildModeControlsHudRenderer`, `ClientKeybindLabels`)**: Whenever holding the Command Scepter in `BUILD` (`BLUEPRINT`, `AREA`, `BARRIER`), `DESIGN`, `MINE (AREA)`, `PATHWAY`, `FOLLOW`, or `STAY` modes, a crisp compact top-right HUD card summarizes active mouse controls, context-specific keyboard hotkeys (`Arrows`, `Cmd/Ctrl`, `[ / ]`, `Esc`, `Cmd/Ctrl + G`), and dynamically resolved keybind labels (`attackKey` / `useKey` / `sneakKey` / `jumpKey` and mod keys `commandHubKey` / `retreatKey` via `ClientKeybindLabels`) with a bottom abbreviation legend (`LC=Left Click`, `RC=Right Click`, `Cmd=Command/Ctrl` — automatically omitting `LC` / `RC` legend entries whenever rebound away from default mouse buttons). When a `BLUEPRINT` is actively staged, `BuildModeControlsHudRenderer` automatically suppresses this top-right card so only the single top-left **`StagedBlueprintHudRenderer`** card stays on screen without duplicate HUD panels. Dynamic live keybind reflection also drives `StagedBlueprintHudRenderer`, `BarrierHologramRenderer`, `PathwayHologramRenderer`, `BuildFlightManager`, `CommandScepterItem` tooltips (via common-safe `ScepterKeybindLabels`), `CommandScepterScreen`, `MinionScreen`, modal prompts, and `MouseMixin` / `KeyboardMixin` (`Cmd/Ctrl + <Attack>` parity for rebound mouse or keyboard Attack bindings).
- **Hotbar Squad Channel & Mode Badge (`SquadCommandHudRenderer`) & Top-Left Action Bar Status Card (`ActionBarHudRenderer`, `InGameHudMixin`, `BuildFlightManager.FlightBannerState`)**: `SquadCommandHudRenderer` displays a live color-coded Squad + Mode badge (`ALL` white, `ALPHA` red, `BRAVO` blue, `CHARLIE` green, `DELTA` gold/orange via `SquadGroup.getFormatting()`, plus the active scepter mode and sub-mode such as `MODE: BUILD (AREA)` or `MODE: MINE (DIRECT)`) above the hotbar whenever holding the scepter in a non-`DEFAULT` mode. `InGameHudMixin` redirects Minecraft's Action Bar pop-up messages (`overlayMessage`) out of the crowded hotbar area into the compact top-left obsidian card **`ActionBarHudRenderer`** (dynamically stacking `5px` below any active `StagedBlueprintHudRenderer` or `MissingResourceHudRenderer` card, wrapping up to `4` lines with smooth fade and semantic status accent colors, while pausing flight banners for `3.5s` on real warnings/confirmations and letting `Safe Descent Engaged` flow without blocking re-entry). Furthermore, **`BuildFlightManager.FlightBannerState`** replaces continuous `50`-tick refreshes with a one-shot ground-reset lifecycle: the flight card appears **once** upon entering `BUILD`/`MINE`/`DESIGN` flight (waiting for open GUIs to close, resetting on world/respawn transitions, and ignoring ground-level `Sneak` releases or mid-air wobbles), disappears until you touch the ground, and reappears once when you fly again.

### Biped Player Model & Dynamic Arm Poses (`MinionEntityRenderer`, `MinionClothingFeatureRenderer`)

- **Player Biped Model**: Renders using `PlayerEntityModel<MinionEntity>` with dual-layer armor trims and outer clothing layers.
- **Dynamic Arm Poses**: Automatically switches poses for shield blocking, bow drawing, crossbow charging/holding, and trident aiming.
- **Glowing Squad Outlines**: Selected minions glow with squad-specific team outline colors (Alpha Red, Bravo Blue, Charlie Green, Delta Gold, All White).

### Persistent 3D Blueprint Holograms (`BlueprintHologramRenderer` & `ClientConstructionTracker`)

- **Server-Synchronized Lifecycle**: Dispatches `SyncConstructionSessionPayload` on start and `EndConstructionSessionPayload` on completion/cancel to client trackers.
- **Semantic Color-Coded Ghost Wireframes**: Replaces messy particle clutter with crisp, high-visibility wireframe bounding boxes color-coded by architectural element:
  - **Doors**: 🟢 Emerald Green (`#00FF88`, full 2-block tall portal box).
  - **Illumination (Torches & Lanterns)**: 🟡 Amber Gold (`#FFCC00`).
  - **Utilities, POIs & Beds**: 🟣 Arcane Purple (`#9933FF`).
  - **Structural Walls, Columns & Foundations**: 🔵 Diamond Cyan (`#00D4FF`).
  - **Roof Trim, Stairs & Battlement Eaves**: ❄️ Ice Blue (`#70B8FF`).
- **Dynamic In-World Projection & Shape-Aware `BUILD` Wireframes**:
  - `BUILD` Sessions (`BLUEPRINT` & `AREA`): Color-coded blueprint wireframe with bright yellow (`1.0F, 0.86F, 0.12F`) shape-aware inner coverings nestled inside an outer blue (`0.0F, 0.72F, 1.0F`) `1×1×1` alignment cage for vanilla non-full blocks (`StairsBlock` L/corner shapes, `SlabBlock` top/bottom halves, trapdoors, carpets, fences, walls, panes, beds, chests, lanterns, torches—plus axial pillar cores and horizontal front-face markers in `AREA` mode). **Modded (`!minecraft:`) blocks stay strictly default `1×1×1` blue boxes only.**
  - `DISMANTLE` Sessions (`MINE`): Fiery orange uniform `1×1×1` wireframe bounding boxes.
  - `DESIGN` Spatial Captures: Full 3D holographic bounding box and in-world ghost grid structure rendering around the ground and targeted building. Scans non-air blocks in real-time within the spatial volume and renders semantic color-coded 3D ghost grid block boxes (Emerald Green doors, Amber Gold lighting, Arcane Purple utilities/containers, Ice Blue stairs, and Vibrant Cyan-Magenta masonry).
  - Dynamic Quadrant Rotation: Wireframe and ghost blocks dynamically rotate to match the active scepter rotation.
  - Remains visible in the world while minions construct, vanishing automatically once the last block is placed.
  - **Exact Custom Blueprint Geometry**: Every captured blueprint preserves its exact captured dimensions, block coordinates, and orientations without falling back to defaults. Construction wireframes and ghost blocks reflect the exact blueprint structure 1:1 in real time.
  - **Real-Time Per-Block Ghost Dissolution & Active Build Grid Toggle (`ClientBlueprintGridConfig`)**: As builder minions place each block in the world, the corresponding wireframe block dissolves immediately from the client hologram renderer. Once the final block is placed, the remaining ghost grid disappears, triumphant totem particles and chime sound play, and builders cleanly disengage levitation to return to their commander or assigned post. Players can also toggle **`▦ Grid: ON/OFF`** in the Command Hub header or press **`Cmd + G`** (macOS) / **`Ctrl + G`** (Windows/Linux) at any time to completely hide hologram/ghost grid boxes across all active Blueprint Build, Blueprint Dismantle, Area Build, and Area Mining jobs (persisted to `config/sovereign-sim-client.json`, leaving placement/selection previews and pulsing red missing-resource cells visible).

### Arcane Build Flight & Tactical Build System (`BuildFlightManager`, `CommandScepterItem`)

- **Airborne Mining Speed Sync (`PlayerEntityMixin` & `ScepterWorldInteractionHelper.shouldIgnoreAirborneMiningPenalty`)**: Cancels vanilla's `5x` airborne block-breaking penalty on both client and server while actively using dry Survival Sovereign flight (`BUILD`, `MINE`, `DESIGN` with server-permitted flight), keeping underwater Aqua Affinity rules vanilla and eliminating break-reappear-disappear rubber-banding while hovering.
- **Sneak + Right-Click Interactive Block Pass-Through (`ScepterWorldInteractionHelper.isInteractiveBlock`)**: When crouching with the Command Scepter and aiming at an interactive block (chests, barrels, shulker boxes, modded storage, doors, trapdoors, fence gates, buttons, levers, crafting tables, furnaces, anvils, beds, workstations, lecterns, bells, note blocks, composters), opens/toggles that block directly via `onUse(...)` (and consumes non-accepted hits like Iron Doors) instead of opening the Command Hub. Sneak + Right-Click on non-interactive blocks or air continues opening the Command Hub as normal.
- **Free Survival Build Flight & Physical Arcane Flight**: When holding the Command Scepter in `BUILD` mode, the commander is immediately granted physical Arcane Flight in both Survival and Creative modes. Unlike detached 3rd-person camera boom offsets which create cursor-to-world parallax, Arcane Build Flight physically controls the player's avatar while keeping the camera centered on the player's true perspective:
  - **Unconstrained 3D Vanilla Flight in Survival**: In Survival mode, players experience fluid, unconstrained 3D flight matching creative flight physics. Ascend with **`Space`**, descend with **`Shift`**, and glide in any direction with WASD without rigid hover altitude locking or velocity clamping.
  - **Unrestricted Water & Underwater Construction Flight**: Commanders can freely fly over oceans, lakes, and deep rivers, as well as fly underwater to build docks, bridges, harbors, ocean monuments, and submerged installations. Builders engaged in construction or levitation do not drown and yield `SwimGoal` so they remain stationed at work underwater without forced surfacing.
  - **Indoor & Cave Ceiling Clamping**: In enclosed areas, raycasts check overhead terrain and ensure safe headroom below solid ceilings.
  - **Adaptive Height Adjustments**: Cycling to a taller or shorter blueprint dynamically updates target hover height in real time.
  - **Graceful Descent & Zero Fall Damage**: When switching out of `BUILD` mode, stowing the scepter, or descending to ground/water, the player lands smoothly with complete fall damage immunity enforced by server-side tracking (`ACTIVE_SERVER_BUILD_FLIERS`).
- **Two-Step Staged Aerial Placement & Camera Raycasting (`AnchorConstructionPayload`, `ClientStagedBlueprintTracker`, `KeyboardMixin`, `StagedBlueprintHudRenderer`)**: Camera-aligned raycasting (96m reach) eliminates vanilla reach limits cleanly across client and server:
  - **Right-Click #1 (Stage / Lock)**: Validates 128m command range (while suppressing chest/door GUIs via server `UseBlockCallback`), locks the Sovereign Gold hologram preview at the targeted ground anchor, and shows only the top-left HUD card (`StagedBlueprintHudRenderer`, suppressing the top-right controls box so only one HUD panel appears).
  - **Fine Nudge & Cancel**: Arrow keys nudge along `-X/+X/-Z/+Z` relative to viewer facing, **`Cmd + ↑/↓`** (macOS) / **`Ctrl + ↑/↓`** (Windows/Linux) adjust `±Y`, **`R`** rotates 90° clockwise in place, and **`Esc`** cancels cleanly without opening the pause menu.
  - **Right-Click #2 (Confirm)**: Requires releasing the use key first (`awaitingReleaseAfterStage`), then transmits `AnchorConstructionPayload(..., exactAnchor = true)` so construction starts at the exact nudged coordinate without re-applying face offsets.
  - **Persistent Blueprint Selection**: Neither air/sky right-clicks nor Left-Clicks accidentally cycle your armed blueprint.
- **Dedicated Zoom Controls & Hotbar Conflict Resolution**:
  - Pressing the **`H`** key cycles tactical camera zoom presets (`0.75x`, `1.0x` default, `1.5x`, `2.0x`).
  - Holding **`Ctrl` + Mouse Scroll** smoothly zooms in and out without cycling hotbar item slots.
- **Camera Hook Injection**: Integrated via `CameraMixin` and `CameraAccessor` into net.minecraft.client.render.Camera.

---

## 5. Interactive GUIs: Command Hub & Minion Management

### 5.1 Command Hub GUI (`CommandScepterScreen`)

Opened via **Shift + Right-Click** with the scepter or pressing the **`V`** key. Features the **`436 × 288`** modal frame with scissored Context Workspace, header **`▶ Quick Guide`**, and top-right **`▦ Grid: ON/OFF`** toggle:

```
+------------------------------------------------------------------------+
| [▶ Quick Guide]       ✦ SOVEREIGN COMMAND HUB ✦     [Shift]Close [Grid]|
+------------------------------------------------------------------------+
|  [ SQUAD: ALL / ALPHA / BRAVO / CHARLIE / DELTA ]        [🎯 Targets]  |
+------------------------+-----------------------------------------------+
|  COMMAND RAIL          |  CONTEXT WORKSPACE ([Blueprint|Area|Barrier]) |
|  [FOLLOW] [STAY]       |  [🛒 Market][🔍 3D View][↻ Rot][📋 BOM]        |
|  [MINE]   [BUILD]      |  +-----------------------------------------+  |
|  [RECRUIT][DESIGN]     |  | Village Manor (11x9)   ∞ Creative / ✔%  |  |
|  [PATHWAY][DEFAULT]    |  +-----------------------------------------+  |
|                        |  | Guard Bastion (7x7)    ∞ Creative / X%  |  |
|  SUMMARY / FORMATIONS  |  +-----------------------------------------+  |
|  & ROLE ARCHETYPES     |  [ ◀ ]           Page 1/2            [ ▶ ]    |
+------------------------+-----------------------------------------------+
|  [Execute]  [✕ Deselect]  [✦ Teleport]  [✖ Destroy]       [Close]     |
+------------------------------------------------------------------------+
```

- **Contextual Command Hub GUI Layout**:
  - **Standard Modes (`FOLLOW`, `STAY`, `RECRUIT`)**: Displays the Mass Role Archetype selector (`⚔ Warrior`, `🛡 Sentinel`, `🔨 Builder`, `⚙ Auto`) for converting minions, priming channeled rally rings, or pre-configuring the role applied when recruiting wild mobs (`transfigureEntityToMinion`, persisted across Command Hub close/reopen).
  - **No Preselected Default Archetype**: By default, no archetype is preselected (`selectedRole = null`). This protects players from unintentionally transfiguring their army when opening the Command Hub GUI or right-clicking without a deliberate selection.
  - **`BUILD` Mode Directives & Tabs**: Explicit **`Blueprint`**, **`Area Fill`**, and **`Barrier`** sub-tabs sit at the top of the right workspace; `Blueprint` exposes `[ 🛒 Market ]`, `[ 🔍 3D View ]`, `[ ↻ Rotate ]`, and `[ 📋 BOM ]`.
- **Custom Blueprint Catalog, Readiness & Pagination**:
  - Embedded between pagination arrows in the Blueprint Catalog section with clean `Page X/Y` indicators (`3` cards per page).
  - Displays user-authored, `sbm_` marketplace-imported, and `.blueprint.json` blueprints with dimensions, block counts, deletion controls (`[✕]`), and live readiness badges (**`∞ Creative`** / `Unlimited Materials` in Creative mode, or Survival `✔100%` / `X%` / `0%` readiness).
  - When no custom blueprints exist, displays helpful guidance directing players to `DESIGN` mode or the Blueprint Marketplace.
- **Header Global Controls**: **`[ ▶ Quick Guide ]`** opens the online manual via `ConfirmLinkScreen`, and **`[ ▦ Grid: ON/OFF ]`** toggles active Build, Area, and Mine hologram grids (`Cmd/Ctrl + G`).
- **Squad Filter Bar**: Selects target squad division for directives and mass assignments.
- **Directives & Formations**: Radio buttons for quick operational mode and marching shape toggles.
- **Paginated Blueprint Viewport**: Displays 3 cards per page with dynamic `◀` and `▶` controls, block counts, dimensions, and `[✕]` delete buttons.
- **Global Actions**:
  - `Execute`: Dispatches active configuration.
  - `Teleport All`: Recalls all owned minions to player location.
  - `§c✖ Destroy All`: Decommissions all owned minions within range.
  - `Close`: Exits the GUI.
- **Header Controls & Creative Readiness**:
  - **Top-Left `▶ Quick Guide`**: Opens `https://sovereign-simulator.vercel.app/guide/quick-start` via `ConfirmLinkScreen` (matching `modmenu.quick_guide`).
  - **Top-Right `▦ Grid: ON / OFF`**: Toggles active hologram/ghost grid boxes across all active Blueprint Build, Blueprint Dismantle, Area Build, and Area Mining jobs (`ClientBlueprintGridConfig`, synced with **`Cmd + G`** / **`Ctrl + G`**).
  - **Creative-Mode Blueprint Readiness**: When the player is in Creative mode, blueprint cards, `BUILD` info cards, and `BlueprintResourceEstimatorModalScreen` display **`∞ Creative`** / **`Unlimited Materials`** instead of Survival chest-readiness percentages.
- **Shift-to-Close Architecture**: Tap Shift to dismiss the GUI immediately once opened. Latching open-state guard prevents accidental closing when opened via sneak-right-click.
- **`[ ⚔ Targets ]` Minion Target Filter Button**: Always-visible button in the first free slot beneath the Command Mode grid. Opens the **Minion Target Filter modal** (`MinionTargetFilterModalScreen`) featuring **`Mobs | Players`** tabs:
  - **Mobs Tab (World-Sorted Sections)**: Scrollable 3-column grid of every hostile (monster spawn group) mob type registered in the game, grouped under clickable section headers by world/dimension (**Overworld**, **The Nether**, **The End**, and **Modded / Other**) and sorted alphabetically within each world. Each cell shows its **spawn egg icon** (mob-head fallback for eggless mobs such as the Ender Dragon, Wither, and Giant), **name**, and a **checkbox**; clicking any world section header toggles all visible mobs in that dimension. Mouse-wheel and draggable scrollbar supported; hover shows the registry id, world section, and current state.
  - **Real-Time Mob & Player Search Bar**: Interactive text field dynamically filtering mob names, IDs, or world names (`"overworld"`, `"nether"`, `"end"`) on the `Mobs` tab, or **username / Profile ID (UUID, dashed or undashed)** on the `Players` tab.
  - **Players Tab (Opt-In Rival & Army PvP Targeting)**: Lists other players currently in the same game/server (excluding yourself, with any already-checked offline rivals retained as `[Offline]` so you can still uncheck them). All players start **unchecked** by default, and mob presets / `[Select All]` never check players. Checking a player authorizes your `WARRIOR`, `SENTINEL`, and `AUTO` minions (under `GLOBAL` or `CUSTOM` policy) to engage **that player AND every minion owned by that player regardless of role** (`WARRIOR`, `SENTINEL`, `BUILDER`, `AUTO`), gated strictly by `server.isPvpEnabled()`, scoreboard team alliances, Creative/Spectator immunity, and `ServerLivingEntityEvents.ALLOW_DAMAGE` across all melee, arrow, trident, frost, and TNT damage. Minions owned by targeted players display a red `⚔ HOSTILE [<Owner>]` overhead crest badge, defending owners receive rate-limited raid alerts, and selections persist across disconnects in `data/minion_target_filter.dat` so logging out cannot clear them.
  - **Named Presets**: One-click cycling and application via the **`[ 📋 Preset: <Name> ]`** button (Shift-Click to cycle backwards):
    - `All Hostiles`: Enables all hostiles.
    - `Creeper Safe`: Unchecks Creepers so minions never provoke catastrophic point-blank explosions near your fortress.
    - `Undead Only`: Targets Zombies, Skeletons, Phantoms, Drowned, Husks, Strays, Withers, and Zombified Piglins.
    - `Raiders`: Targets Pillagers, Vindicators, Evokers, Ravagers, and Witches.
    - `None (Passive)`: Disables all on-sight aggression.
  - **Player Custom Presets & JSON Persistence**: Click **`[ 💾 Save ]`** to open the unblurred **`TargetPresetTitleModalScreen`** modal requiring a unique custom title (up to `32` chars; strips formatting/control characters, collapses whitespace, preserves your draft selections on cancel/resize, and live-validates duplicate titles vs. duplicate mob selections). Custom presets persist to `config/sovereign-sim/target_filter_presets.json` and appear immediately in the preset cycling button. Built-in presets are protected, while custom presets can be removed via **`[ ✖ ]`**.
  - **Semantics**: Checked = `AUTO`, `SENTINEL`, and `WARRIOR` minions may attack the mob **on sight** (or through solid walls via **Wall-Penetrating Sentry Senses** for Sentinels). Unchecked = the mob is ignored by proactive target acquisition (`MinionActiveTargetGoal`). Retaliation (`RevengeGoal`), owner/leader assist goals, and explicit scepter pings are never filtered. `AUTO` minions also disregard unchecked mobs when evaluating whether to morph into `WARRIOR`.
  - **Actions**: `[ ✔ Select All ]`, `[ ✖ Clear All ]`, `[ ✔ Submit ]` (`Enter`) and `[ ✖ Cancel ]` (`Esc`). Cancel discards all pending checkbox changes.
  - **Persistence & Sync**: Submit sends `UpdateTargetFilterPayload` (C2S) containing both **unchecked** mob ids and opted-in **targeted player UUIDs**. The server sanitizes mob types and player UUIDs (requiring online game presence unless already saved, stripping self), immediately clears any active/queued rival targets if unchecked, stores them per owner UUID in `MinionTargetFilterManager` / `MinionTargetFilterPersistentState` (`data/minion_target_filter.dat`), and echoes the accepted filter back through `SyncTargetFilterPayload` (S2C) alongside last-known usernames. The filter is also synced on world join and cached client-side in `ClientTargetFilterTracker`.
  - **Default Filter**: Because the filter stores _disabled_ types, newly registered modded hostiles are attacked by default. Owners who never customized the filter use `MinionTargetFilterManager.DEFAULT_DISABLED` (slime, magma cube, ghast, phantom, shulker, hoglin, ender dragon) which preserves the legacy `HostileEntity`-only behavior; every other monster starts checked.

### 5.2 Minion Management GUI (`MinionScreen`)

Opened via **Sneak + Right-Click** directly on an owned minion. Features an expanded 248px modal:

- **Header Plate & Tactical Badge Bar**:
  - Displays custom minion name/title and squad division color banner.
  - Interactive Role and Squad cycle buttons.
  - **Combat Policy Cycling Badge (`MinionCombatPolicy`)**: Positioned in the upper header badge row (`badgeY = this.y - 22`), allowing commanders to customize rules of engagement per minion:
    - `GLOBAL` (`§b🌐 Global` / Default): Adheres strictly to the master global target filter configured in the Command Hub.
    - `PASSIVE` (`§a🕊 Passive`): Complete pacifist mode. Never targets hostiles on sight, never retaliates when hurt, and suppresses combat AI goals.
    - `DEFENSIVE` (`§6🛡 Defensive`): Retaliates only when the minion or its leader/commander is directly attacked, ignoring unprovoked hostiles.
    - `CUSTOM` (`§d🎯 Custom`): Overrides the global filter with a dedicated per-minion target list! Activates a **`[ 🎯 Targets ]`** button in the bottom action panel to open the target filter modal for this individual minion.
- **Labels**: Clean, prominent bolded `"Inventory"` ($x = 116, y = 5$) header above the 9-slot backpack (redundant Equipment text removed for streamlined visual clarity).
- **6 Dedicated Equipment Slots**: Head, Chest, Legs, Feet, Mainhand, and Offhand with ghost item sprites.
- **9-Slot Backpack Grid**: Internal storage matrix for minion resources and scavenged blocks.
- **Live 3D Entity Preview & Hearts Health Plate**:
  - Interactive model preview reflecting equipped armor and held weapons, with comprehensive status tooltip (HP, armor rating, role, squad, stance).
  - **Prominent Hearts Health Plate**: Positioned directly beneath the 3D entity preview ($y = \text{previewBottom} - 12$ to $\text{previewBottom} - 1$) with a squad-colored border and translucent dark backdrop (`0xDD101520`), rendering the live hearts display (`getHealthDisplay`) centered with auto-width scaling (`healthScale`).
- **Dual-Row Action Buttons**:
  - **Row 1**: `✦ Teleport to Me` (168px full-width button).
  - **Row 2**: `§c✖ Destroy` on the left (82px) and `Cancel` on the right (82px) for safe exit (or `[ 🎯 Targets ]` when in `CUSTOM` combat policy).
- **Smart Shift-to-Close (`SmartCloseHandler`)**: Clicking inventory slots while holding Shift transfers items (`quickMove`) without closing the modal; clean Shift taps close immediately.

### 5.3 Clean & Crisp In-Game GUI Overlays (Universal Background Blur Removal)

- **Elimination of Vanilla Background Blur**: In vanilla Minecraft 1.21 (Yarn mappings), standard `Screen.renderBackground(DrawContext, int, int, float)` calls automatically invoke `this.applyBlur(delta)`, which triggers the costly `GameRenderer.renderBlur()` post-processing shader pass. In a high-tempo tactical strategy mod, blurring the world background obscures nearby combat skirmishes, minion construction progress, pathway wireframes, and tactical positioning, while introducing unnecessary visual lag.
- **Universal No-Op Blur Bypass Across All Screens**: By overriding `protected void applyBlur(float delta)` with a clean no-op (`{}`) across all custom screens, background blurring is completely eliminated across the entire mod interface suite:
  1. **`CommandScepterScreen`** (`extends Screen`): Tactical Command Hub, squad assignments, directive toggles, custom area quarry actions, and blueprint catalog.
  2. **`MinionScreen`** (`extends HandledScreen<MinionScreenHandler>`): Minion backpack inventory, 6 equipment slots, hearts health display, and role cycle controls.
  3. **`BlueprintCaptureModalScreen`** (`extends Screen`): In-world spatial blueprint capture dialog, dimension inspection, and naming modal.
  4. **`MiningConfirmModalScreen`** (`extends Screen`): Mining area boundary inspection, dimension and volume verification, height fine-tuning steppers, and confirmation dialog.
- **Architectural & Aesthetic Advantages**:
  - **100% In-Game Situational Awareness**: Commanders maintain complete, crisp visual tracking of the 3D battlefield, active minion worker swarms, building wireframes, and approaching threats while managing inventories or dispatching squad orders.
  - **High-Contrast Thematic UI Styling**: Replaces shader blur with stylized dark translucent backdrops (`context.fill` slate plates `0xEE111822` / `0xEE101622`), polished gold/cyan borders, and crisp typography for maximum legibility.
  - **Zero Post-Processing Framebuffer Overhead**: Completely bypasses Minecraft's intermediate blur shader passes and render target copies, ensuring instant, zero-latency modal opening and buttery frame rates.

---

## 6. Multiblock Construction & Blueprint Engine

### 6.1 Three Operational Sub-Modes: BLUEPRINT, AREA & BARRIER Building

The **`BUILD`** operational mode features three complementary sub-modes supporting pre-fabricated blueprint placement, custom volumetric area construction, and sovereign territory defense:

```
                                              [BUILD Operating Mode]
                                                        │
                      ┌─────────────────────────────────┼─────────────────────────────────┐
                      ▼                                 ▼                                 ▼
            [BLUEPRINT Sub-Mode]                 [AREA Sub-Mode]                  [BARRIER Sub-Mode]
      • Multiblock structure placement     • Volumetric area filling & solid • Polygonal defense perimeters
      • Armed from blueprint catalog       • Arbitrary block selection       • Zero accidental harvesting
      • Rotatable 3D holograms             • Sequential Left-Clicks: Pos1➔Pos2 • Multi-node points: 1..N
      • 96m aerial crosshair placement     • Real-time height (Ctrl+Scroll)  • Left-Click place/extend/seal
      • Multi-tier material BOM modal      • Cyan/Aqua ghost grid wireframe  • Right-Click remove/modal
      • Persistent blueprint chaining      • Dedicated Confirmation Modal    • 100% clean, open interior
```

- **Seamless Sub-Mode Tabs & Quick Guide**: Commanders switch cleanly between **`Blueprint`**, **`Area Fill`**, and **`Barrier`** sub-tabs directly inside the upgraded `436 × 288` Command Hub Context Workspace (`CommandScepterScreen`, with scissored/wrapped copy preventing Barrier text overlap) or cycle building sub-modes on the Command Scepter (`CommandScepterItem.cycleBuildingMode()`). The Command Hub header and Mod Menu metadata also expose a direct **`▶ Quick Guide`** link (`MarketplaceConfig.getQuickGuideUrl()` -> `https://sovereign-simulator.vercel.app/guide/quick-start`) via Minecraft's `ConfirmLinkScreen`.
- **NBT Component Backing**: Synchronized across client and server via the `BUILDING_MODE` item component (`ModDataComponents.BUILDING_MODE`), preserving active sub-mode state across weapon swaps, deaths, and world restarts.
- **Complete Wall-Variant Block Item Mapping (`BlueprintBlock.getRequiredItem`)**:
  - Automatically translates wall-mounted variant blocks into their corresponding inventory item counterparts, preventing fallbacks to `Items.AIR`:
    - `WALL_TORCH` $\to$ `Items.TORCH`, `SOUL_WALL_TORCH` $\to$ `Items.SOUL_TORCH`, `REDSTONE_WALL_TORCH` $\to$ `Items.REDSTONE_TORCH`
    - Wall Hanging Signs & Wall Signs $\to$ corresponding Hanging Sign / Sign item stacks
    - Wall Banners $\to$ corresponding Banner items
    - Wall Coral Fans $\to$ corresponding Coral Fan items
    - Mob Wall Skulls/Heads (`SKELETON_WALL_SKULL`, `WITHER_SKELETON_WALL_SKULL`, `PLAYER_WALL_HEAD`, `ZOMBIE_WALL_HEAD`, `CREEPER_WALL_HEAD`, `PIGLIN_WALL_HEAD`, `DRAGON_WALL_HEAD`) $\to$ corresponding skull/head items.
- **Modal Isolation, Two-Step Staging & Facing-Relative Nudging (`ClientStagedBlueprintTracker`, `KeyboardMixin`, `StagedBlueprintHudRenderer`)**:
  - **Right-Click #1 (Stage)** locks the `BLUEPRINT` preview at the targeted ground anchor as a **Sovereign Gold** hologram and opens only the single **top-left HUD card** (`StagedBlueprintHudRenderer`, suppressing the redundant top-right `BuildModeControlsHudRenderer` card) showing blueprint dimensions, rotation, `ΔX / ΔY / ΔZ` offsets, target coordinates, distance, and shortcuts (including `Cmd/Ctrl + G` Grid, arrows, `R`, `RC Confirm`, and `Esc Cancel`) without immediately dispatching minions.
  - **Arrow Key Nudging**: Press **`↑`/`↓`/`←`/`→`** to shift the staged hologram along cardinal `-x / +x / -z / +z` axes **relative to the viewer's facing**, or **`Cmd + ↑`/`↓`** (macOS) / **`Ctrl + ↑`/`↓`** (Windows/Linux) for **`+Y`/`-Y`** elevation (clamped to world build height and server placement radius), while **`R`** continues rotating 90° clockwise in place.
  - **Right-Click #2 (Confirm)** dispatches `AnchorConstructionPayload(..., exactAnchor = true)` so construction starts at the exact nudged coordinate; **`Esc`** cancels staging (intercepted via `KeyboardMixin` so `Esc` never opens the pause screen).
  - **Active Build & Mine Grid Visibility Toggle (`ClientBlueprintGridConfig`)**: Toggle **`▦ Grid: ON/OFF`** in the `CommandScepterScreen` header or press **`Cmd + G`** (macOS) / **`Ctrl + G`** (Windows/Linux) at any time to completely hide/show hologram/ghost grid boxes across all active Blueprint Build, Blueprint Dismantle, Area Build, and Area Mining jobs (persisted in `config/sovereign-sim-client.json`), while leaving placement/staged/selection previews and pulsing red missing-resource cells visible.
  - Leftover `AREA` corners (`pos1`/`pos2`) never interfere with `BLUEPRINT` placement (`buildingMode == BuildingMode.AREA`).

### 6.2 Configurable 3D Area Boundary & Sequential Corner Invariants

In **`AREA`** building mode, commanders define the target construction volume in the world using the Command Scepter without opening menus:

1. **Sequential Left-Click Selection Protocol**:
   - **Corner 1 (`Pos1`)**: Aim at any world block and left-click. Anchors `Pos1` directly on top of the targeted surface adhering to the Unified Surface Anchoring Contract. Emits cyan sparkle particles, plays an energetic chime (`BLOCK_AMETHYST_BLOCK_CHIME`), and logs `✦ Build Pos1: [X, Y, Z]` to the action bar.
   - **Candidate Bounding Preview**: Aiming across the world dynamically renders a candidate bounding wireframe and live ghost grid from `Pos1` to the targeted crosshair position.
   - **Corner 2 (`Pos2`)**: Left-clicking a second block sets `Pos2` on the opposite diagonal, locking the base boundary. Emits celebratory particles, plays resonant chime audio, and updates the action bar with locked dimensions (`✦ Build Area Defined: WxHxL (V blocks)`).
   - **Cycle Stepping (`stepCorner`)**: Subsequent left-clicks seamlessly initiate a new selection cycle (`Pos1` updated to new target, `Pos2` cleared), allowing rapid re-targeting.
   - **Instant Reset (`clearBuildCorners`)**: Pressing **`Cmd/Ctrl + Left-Click`** in air or on ground instantly wipes both corners with a low bass tone (`BLOCK_NOTE_BLOCK_BASS`), resetting to empty state (**`Arrows` / `Cmd/Ctrl + ↑/↓`** move the completed box; Top/Bottom half is adjusted via the Area menu button).

### 6.3 Real-Time In-World Height & Depth Adjustment (Unified Bi-Directional Control)

Commanders can customize the vertical height and underground depth of the construction volume directly in the world without placing temporary scaffolding or nerd-poling dirt towers:

- **Unified Bi-Directional Height & Underground Depth (`AreaSelectionHeightHelper`, `ClientBuildCaptureTracker`)**:
  - **Above Ground**: Scrolling or stepping upward increases vertical fill height ($+1 / +5$), clamped cleanly to `MAX_HEIGHT` and world build height. Decreasing height shrinks down toward the baseline surface layer (`initialBaseY`) where the player started the selection.
  - **Surface-Layer Isolation & Underground Expansion**: Decreasing past height 1 at `initialBaseY` first shifts the 1-block selection slice down once onto the block layer beneath (`baseY - 1`), letting players replace only the top floor layer (e.g. changing layer `50` instead of adding blocks at `51`) before further downward steps expand the bottom deeper underground.
  - **Seamless Bi-Directional Crossover**: When underground, increasing height shrinks underground depth back to the single top ground layer (`baseY - 1`), pops back onto `initialBaseY`, and smoothly crosses over into above-ground expansion. (`setHeight` and confirmation modals preserve the `baseY - 1` cap while underground.)
- **Box Movement & Height Shortcuts**: With both `Pos1` and `Pos2` set in `BUILD -> AREA`, **`MINE -> AREA`**, or **`DESIGN`**, **Arrow Keys (`↑ ↓ ← →`)** move the selection horizontally relative to camera facing and **`Cmd/Ctrl + ↑/↓`** shifts it vertically (`±Y`) via `AreaSelectionHeightHelper.nudgeCornersRelative`. Pressing **`[`** / **`]`** or **`PageUp`** / **`PageDown`** (or holding **`Cmd/Ctrl` + Scroll**) adjusts height/depth by $\pm 1$ block; holding **`Cmd`/`Ctrl` + `[`/`]`** (or **`Shift` + `Cmd/Ctrl` + Scroll**) accelerates adjustments by $\pm 5$ blocks. (Top/Bottom half orientation in `AREA` is edited strictly via modal buttons rather than `Cmd/Ctrl + R`.)
- **Live HUD Feedback**: The action bar displays real-time dimension feedback with depth indicator during adjustments (`✦ Build Area Height: H [↓ Xb deep] (WxHxL - V blocks)`).

### 6.4 In-World Shape-Aware Ghost Grid Wireframes (`BlueprintHologramRenderer`)

- **Outer Blue Grid Cell + Shape-Aware Inner Covering (`resolveCoveringBoxes`)**:
  - Fillable `BUILD -> AREA` cells render a faint outer blue `1×1×1` cell outline (`0.0F, 0.72F, 1.0F, 0.20F`) paired with an inset bright yellow (`1.0F, 0.86F, 0.12F, 0.80F`) inner covering matching the selected vanilla block's live state (`resolveBuildAreaPreviewState()`): 2-box L-shaped stairs, top/bottom slabs, vertical/horizontal pillar axis bars, or compact single-box coverings for trapdoors, carpets, walls, fences, and chests.
  - Directional vanilla full blocks (Furnaces, Pistons, Observers, Dispensers) display a small emerald-cyan front-face tick (`createFrontFaceMarker`) on their active `facing` face while pressing **`R`** live in-world (with automatic volume caps at `8,192` / `16,384` blocks). **All modded (`!minecraft:`) blocks remain default `1×1×1` blue boxes only**, and the legacy floating overhead yellow gizmo has been completely removed.
  - Already-solid blocks render as dimmer blue `1×1×1` outlines (`0.2F, 0.6F, 0.8F, 0.15F`), cleanly distinguishing construction zones from Amber (`#FF7700`) mining excavation quarries and Magenta (`#FF00FF`) design captures.
- **Depth-Tested Hologram Pipeline**: Renders with translucent alpha blending (`GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA`) and selective depth-testing, ensuring complete visibility through terrain and cavern walls while preserving spatial depth perception.

### 6.5 Area Fill Confirmation Modal Screen (`BuildAreaConfirmModalScreen`)

Right-clicking with both `Pos1` and `Pos2` armed opens the dedicated glassmorphic confirmation modal:

- **Volume & Dimension Inspection**: Displays clear width, height, length, and total volume calculation (`W × H × L • V blocks`).
- **Interactive Fine-Tuning Steppers & Preserved Player-Relative Orientation**: Provides `[-5]`, `[-1]`, `[+1]`, and `[+5]` height steppers, preserves in-world **`R`** facing selections across modal opens (`ClientBuildCaptureTracker.hasCustomFacing()`), updates the in-world shape-aware `BUILD -> AREA` ghost grid live in `BlueprintHologramRenderer`, and displays player-relative orientation labels (`Steps→You / Away / Left / Right` for Stairs distinguishing open steps from climb direction, and `Front→...` for directional blocks) alongside a 16×16 miniature preview diagram inside `BuildAreaConfirmModalScreen`.
- **Block Selection, Plants & Non-`BlockItem` Surface Items, MRU Memory & True-Shape 3D Voxel Editor**:
  - Defaults to the most recently used fill block (`ClientBuildCaptureTracker`, initially `minecraft:stone_bricks`), excludes `InfestedBlock` variants and internal duplicate stem/plant variants (`KELP_PLANT`, `TWISTING_VINES_PLANT`, `WEEPING_VINES_PLANT`, `CAVE_VINES_PLANT`, `BAMBOO_SAPLING`, `ATTACHED_MELON_STEM`, `ATTACHED_PUMPKIN_STEM`, `POTTED_*`), adds **`All` | `Blocks` | `🌱 Plants & Items`** category tabs plus surface-requirement tooltips (`BlueprintBlock.describeSurfaceRequirement`) inside `BlockPickerModalScreen` (`380×256`), exposes vanilla & modded crops, seeds, saplings, flowers, bushes, mushrooms, fungi, vines, kelp, seagrass, coral, cacti, sugar cane, bamboo, moss/carpets, dripstone, lichen/sculk veins, rails, redstone, torches, `Powder Snow` (`Powder Snow Bucket`), `Tripwire` (`String`), still fluid buckets, and modded non-`BlockItem` placeables (`isSurvivalPlaceableBlock`), enforces real-world `canPlaceAt`, horizontal spacing, soil/farmland/soul-sand/jungle-log/water/submerged/ceiling/wall support checks across ALL Area box heights (`sizeY >= 1`) in `BlockJoiningHelper.shouldIncludeAreaFillCell` and `Area3DEditorWidget` (`Fill Air` / `✔ Replace Sel`, automatically skipping invalid surfaces), preserves chosen vertical orientations (`Top`/`Bottom` slabs, `HANGING`, `BLOCK_FACE`, `VERTICAL_DIRECTION`), and provides **`[ 🎨 Open 3D Area Editor ]`** (`BuildArea3DEditorModalScreen` + `VoxelPreviewRenderHelper`) rendering a glowing 3D cyan wireframe bounding-box border around the entire selected `(sizeX × sizeY × sizeZ)` area (`Area3DEditorWidget.drawProjectedBoundingBoxEdges`, plus an amber Y-slice ring when sliced via `drawProjectedHorizontalRect`), **seamless `[-0.5, +0.5]` half-slabs & straight/inner/outer L-stairs** with flush slab neighbor culling (`shouldCullSlabFace`) and tapered seam padding (`applyTaperedSeamPad`), **authentic baked non-full 3D geometry** (`extractNonFullPreviewQuads`, `resolveConnectedPreviewState` & `resolveBuiltinFallbackBoxes` for torches, `22.5°` wall torches, auto-connected fences/walls/panes/bars, doors, trapdoors, lanterns, split diagonal flora crosses, chests, beds, signs, banners & skulls), **single-draw-call block-atlas textures**, **baked 4-corner Ambient Occlusion (`computeFaceCornerAo`)** & emissive lighting, and **2-tier idle-frame projection caching** (skipping projection + sorting when the camera and mesh stay unchanged), live **`[ ⟳ Dir ]`** (`R`) / **`[ ⬍ Half ]`** rotation (`reorientPlacedBlocks`), air hiding until **`Fill Air`** is toggled ON, click-drag multi-select or multi-unselect voxels or filter by dynamically updated block types, replace different selections with different block types independently (clearing selection after each apply), **`↶ Undo` / `↷ Redo`** (`Cmd/Ctrl+Z`/`Y` or `Cmd+Shift+Z`) covering both block edits and single-click / multi-drag / checkbox / `Clear` selections (`EditorSnapshot` restoring `actions`, `targetStates`, and `selected`), and selectively Replace, Remove, or Leave Untouched before confirmation.
- **Action Buttons**:
  - **`[ ✔ Fill Area ]`**: Dispatches `StartBuildAreaPayload` to the server to initiate construction.
  - **`[ ⌫ Reset ]`**: Wipes corners and returns to selection.
  - **`[ ✖ Cancel ]`**: Closes the dialog while retaining armed corners.
- **Universal Blur Removal**: Inherits the zero-blur architecture, rendering cleanly with dark slate styling (`0xEE111822`) and cyan glowing borders without obscuring the background world.

### 6.6 Deterministic Bottom-Up Layer-by-Layer Topological Ordering

- **Foundation-First Construction & Automatic Enclosed Interior Clear (`StructureBlueprint.createAreaFillBlueprint`, `StructureBlueprint.findEnclosedInteriorOffsets`)**:
  - Generates an in-memory volumetric blueprint where block placement tasks are deterministically sorted bottom-to-top layer-by-layer ($Y = 0 \to H-1$), then structural blocks before surface-attached/hanging details (`BlueprintBlock.isSupportDependentDetail`: levers, buttons, pressure plates, torches, redstone, rails, carpets, signs, banners, ladders, hanging lanterns, etc.), and finally along Manhattan distance, $X$, and $Z$.
  - When placing hollow structures underground or inside solid terrain, `ConstructionManager` automatically schedules a top-down **enclosed interior clear** dismantle pre-pass (`blueprint_interior_clear_*`, skipping quarry wireframes) strictly for 6-connected enclosed interior rooms/cavities while leaving exterior dirt/stone untouched, ordered deterministically via `ConstructionSession.sequenceNumber` FIFO before the structure itself builds.
  - **Underground & Surface-Attached Support Dependencies (`BlockJoiningHelper`, `ConstructionSession`, `MinionBuildGoal`, `ConstructionTask`)**: Even when natural underground stone/dirt surrounds every block face, `ConstructionSession.isBuildTaskReady` enforces blueprint-task completion for physical supports (`getRequiredSupportDirections`, `hasMissingRequiredBlueprintSupport`, indexed via `tasksByWorldPos`) before releasing levers, buttons, pressure plates, redstone wire/gates, torches/wall torches, rails, signs, banners, ladders, hanging lanterns/bells, carpets, vines, multiface growths, dripstone, doors, or pots; `cleanPreExistingObstacles` clears terrain silently via `NOTIFY_LISTENERS` (without neighbor-update pop-offs and without deleting `hasBlueprintTaskAt(abovePos)` tasks); structure blueprints preserve exact captured facings (`allowReorientAttachment = false` outside Area Fills); and `reopenBrokenSupportDependentTasks` re-queues any popped detail block with valid support prior to session completion.
  - Guarantees that minions erect solid foundation layers first, enabling upper layers, walls, and ceilings to rest on completed substructures.
- **Autonomous Supply Integration**: Builder minions leverage their autonomous quarrying, timber harvesting, on-demand crafting, and container scavenging to procure the designated fill blocks in Survival mode, or place them freely in Creative mode.

### 100% Exact Block Fidelity & Custom Blueprint Architecture (`BlueprintRegistry`, `StructureBlueprint`)

- **Player-Driven Custom Catalog**: Construction relies entirely on player-designed structures captured in **`DESIGN`** mode. Legacy procedural generator archetypes, biome palettes, noise weathering, and arbitrary size selectors have been completely retired to give players absolute creative fidelity.
- **100% Exact Block Preservation**: Minion builders place every block (stairs, slabs, glass, lanterns, chests, doors, masonry) in the exact position, orientation, and block type captured in the world. Zero biome-specific block swaps, noise weathering, or procedural foundation stilts are added.
- **Deterministic 3D Rotation**: Rotating blueprints (0°, 90°, 180°, 270°) transforms coordinates and rotates block-facing properties directly via Minecraft's `BlockRotation` mappings.
- **Autonomous Stationed Mobilization**: Placing a blueprint alerts and mobilizes stationed builder minions within an expanded 112-block radius, eliminating the need to manually re-select builders on large construction sites.
- **Safe Empty Catalog Fallback**: When no structures have been captured yet, the Command Hub GUI displays empty-catalog guidance directing players to capture their first structure in `DESIGN` mode, with safe fallback handling preventing null errors.

### Universal Block Type Fidelity Across Construction (`BUILD` Mode)

Builder minions construct every block type with 100% state, property, and orientation fidelity:

- **Solid Structural Masonry & Timber**: Full support for all standard solid blocks (stone, cobblestone, deepslate, planks, bricks, terracotta, concrete, and custom mod blocks).
- **Transparent, Translucent & Glass**: Seamless construction of glass, tinted glass, stained glass variants, and glass panes with correct connecting geometry.
- **Lighting & Illumination**: Accurate placement of torches, wall torches, lanterns, hanging lanterns, campfires, sea lanterns, glowstone, froglights, redstone lamps, and end rods.
- **Containers, Utility & Workstations**: Single chests, double chests, barrels, furnaces, blast furnaces, smokers, crafting tables, anvils, looms, smithing tables, brewing stands, hoppers, droppers, dispensers, and shulker boxes.
- **Multi-Part Synchronized Placement**:
  - **Doors (`DoorBlock`)**: Automatically pairs and sets lower (`DoubleBlockHalf.LOWER`) and upper (`DoubleBlockHalf.UPPER`) halves simultaneously, nudging entities away and preventing neighbor-update breaking.
  - **Beds (`BedBlock`)**: Places and pairs `BedPart.FOOT` and `BedPart.HEAD` states simultaneously aligned with facing direction, preventing bed pop-offs.
  - **Tall Plants (`TallPlantBlock`)**: Synchronizes lower and upper halves of tall grass, large ferns, peonies, sunflowers, and lilacs.
- **Architectural Fixtures & Smart Block Joining (`BlockJoiningHelper`)**: Stairs, slabs, fences, fence gates, walls, iron bars, chains, banners, signs, rails, scaffolding, pointed dripstone, vertical vines/kelp/Big Dripleaf, regular `VineBlock`, and multiface growths (`Glow Lichen`, `Sculk Vein`) are placed with authentic directional facing and seamless joining across all modes (`BUILD -> AREA`, `BUILD -> BLUEPRINT`, `DESIGN`, and `MINE -> AREA` all snap onto open half-slabs, partial stackables, vines, and multiface growths cleanly, and both `BUILD -> AREA` and `BUILD -> BLUEPRINT` visualize `SlabType.DOUBLE` as two stacked gold halves and keep ghost blocks visible until `ConstructionSession.isSatisfiedBlockState` matches). Clicking or building onto compatible existing opposite half-slabs (`SlabBlock` -> `SlabType.DOUBLE`, while same-half replaces in-place), same-cell stackables (`SnowBlock.LAYERS`, `CandleBlock.CANDLES`, `SeaPickleBlock.PICKLES`, `TurtleEggBlock.EGGS`, `FlowerbedBlock.FLOWER_AMOUNT`), multiface/vine faces, or dry `Waterloggable` blocks with `Blocks.WATER` (auto-extinguishing waterlogged `CampfireBlock`) snaps and merges into the existing cell, consumes only the delta item count before placement (`getAdditionalItemCount`, preventing Survival partial-stack duplication), fills multi-layer `BUILD -> AREA` slab/snow stacks cleanly and underfills buried Grass/Mycelium/Podzol/Farmland/DirtPath/Nylium layers with Dirt/Netherrack, strides 2-block Doors/Beds/Tall Plants and checkerboards Cacti, filters non-vertically-stackable floor/ceiling/wall/aquatic attachments onto valid surfaces (`shouldIncludeAreaFillCell` + `attachDirectionalBlockToValidSurface`) while preserving water for `FluidFillable` underwater plants (`Kelp`, `Seagrass`, `TallSeagrass`) and single-block `PitcherCropBlock` ages `< 3`, updates rail curves/slopes (`RailPlacementHelper`), refreshes `ScaffoldingBlock` distance and `SnowyBlock` soil, propagates dripstone `Thickness` columns, and connects vertical plant stems.
- **Redstone & Mechanics**: Redstone dust, repeaters, comparators, levers, buttons, pressure plates, pistons, and observers.

### Custom Blueprint Architecture & World Persistence (`CustomBlueprintManager` & `CustomBlueprintPersistentState`)

- **Server-Authoritative Blueprint Manager (`CustomBlueprintManager`)**:
  - Singleton orchestrator (`getInstance()`) managing the lifecycle of user-designed custom blueprints across server sessions.
  - Integrates with the Overworld `PersistentStateManager` on world load (`init(ServerWorld)`), reading or creating the `CustomBlueprintPersistentState` instance.
  - Dynamically registers loaded and player-authored blueprints into `BlueprintRegistry` (`registerCustomBlueprint`), making them instantly available in the Command Hub GUI blueprint catalog for all connected players.
  - Handles server stopping hooks (`onServerStopping()`), ensuring all in-memory blueprints are flushed and committed to disk before world shutdown.
  - Synchronizes the custom blueprint catalog across clients upon player join (`syncToPlayer`) or on mutation events (`syncToAll`) using `SyncCustomBlueprintsPayload`.

- **World-Saved Persistent State (`CustomBlueprintPersistentState`)**:
  - World-saved persistent state stored under key `"minion_custom_blueprints"` (`data/minion_custom_blueprints.dat`).
  - Serializes blueprint definitions into structured NBT compounds containing unique string `id`, display `name`, `description`, and a compact `CustomBlueprints` list of `blocks`.
  - Block entries serialize relative coordinates (`x`, `y`, `z`) and registry-safe `"blockState"` NBT compounds (`NbtHelper.fromBlockState` / `NbtHelper.toBlockState`), falling back to legacy raw integer `"state"` IDs (`Block.getStateFromRawId`) only when migrating older saves, while omitting air blocks to maximize storage efficiency (see Section 36.1).
  - Thread-safe `ConcurrentHashMap<String, StructureBlueprint>` storage with automated `markDirty()` triggering on addition and deletion.

### Server Construction Manager (`ConstructionManager` & `ConstructionSession`)

Server-authoritative engine orchestrating automated multiblock building and demolition:

- **Task Queue & Topological Ordering**: Breaks blueprints into discrete block placement tasks sorted bottom-up.
- **Task Leasing, Collaborative Building & Peer Handoff**:
  - Minions claim leases on available tasks. If a builder runs out of materials or stalls, the lease releases for other workers.
  - **Dynamic Proximity Commuting & Workspace Spreading**: Builders outside `ON_SITE_CLAIM_RADIUS = 14.0D` blocks of the blueprint bounding box commute straight toward active work (`tickApproachConstructionSite` + `findApproachPointForMinion`) without locking block leases while crossing the map, allowing on-site crews to build continuously. Upon arriving within `14m`, joining minions seamlessly enter the claiming pool and score ready blocks on the active topological layer via `scoreCandidateTaskForMinion` (preferring closest open blocks while spreading away from peer-claimed neighbors).
  - **Dynamic Absentee & Fast Proximity Task Takeover**: When multiple builders work together, on-site peers (`<= 6m`) can quickly take over tasks from wandered claimants (`>= 12m` after `FAST_TAKEOVER_GRACE_TICKS = 15L`), alongside standard absentee/stalled thresholds (`> 24` blocks away, missing from the server, or stalled past `STEAL_GRACE_TICKS = 60L` / `STALLED_LEASE_TICKS = 200L`).
  - **Instant Peer Handoff & Memory Reset**: Each minion verifies lease ownership. If another minion completes or claims its task, the original worker invokes `forgetLostTask`—instantly forgetting the block without stalling—and claims the next available construction task.
  - **Pre-Completion World State Validation**: `ConstructionSession.claimNextTask()` checks if the target block already matches the blueprint state in the world, marking it completed immediately to prevent duplicate placement.
  - **Lease-Safe Releases**: `ConstructionTask.releaseIfOwnedBy(UUID)` ensures former claimants cannot inadvertently unclaim leases currently held by peer workers.
- **Dual Economics**:
  - **Creative Mode (Zero-Drop Guarantee)**: Zero-cost instant block placement. Automatically pre-clears any existing blocks (grass, flowers, snow, dirt, double plants, beds, doors) with zero dropped items, eliminating all clutter. In Creative mode, builders never craft or deploy chests—they discard unneeded blocks from their 9-slot inventory immediately, keeping backpacks clean and free for any materials. Any loose item entities spawned during building or upon session completion are automatically purged within the bounding box.
  - **Survival Mode Multi-Stage Logistics (Direct Chest Storage)**:
    1. _9-Slot Minion Backpack_: Consumes blocks currently carried in inventory.
    2. _Direct Dismantle & Mine Collection_: When deconstructing structures or clearing areas in `MINE` mode, mined blocks enter the minion's backpack directly rather than scattering onto the ground.
    3. _Nearby Container Scavenging_: Searches chests, barrels, shulkers, and compatible modded storage across the `128×64` village radius (`VILLAGE_CONTAINER_SEARCH_RADIUS = 128` horizontal, `VILLAGE_CONTAINER_VERTICAL_RADIUS = 64` vertical) for missing materials.
    4. _Peer-to-Peer Allied Sharing (`MinionLogisticsHelper`)_: Scans allied minions within 24m, transferring required blocks via green energy beams and pickup audio.
    5. _Autonomous Quarrying & Agro-Forestry (`MinionHarvestingHelper`)_: Autonomously quarries natural stone, deepslate, and earth. For timber, fells trees or plants saplings and accelerates maturity with bone meal. **Loot-Table-Faithful Drops**: Both `fellLog` and `quarryNaturalStone` use `Block.getDroppedStacks()` for drop computation, ensuring silk-touch axes yield logs, fortune pickaxes yield extra ores/gravel/flint, and all block-specific loot tables are respected. A fallback guarantees at least one resource unit if the loot table yields empty drops.
    6. _Squad Material Procurement & Mob Hunting Contracts (`MinionHarvestingHelper`)_: When organic or mob-derived materials are required (wool, bones, slime, leather, ink, prismarine, etc.), builders scan for target mobs within 32m and commission an available allied Warrior thrall. The warrior receives the contract via a weaponsmith audio cue and energy beam, hunts the target mob, synthesizes the required refined material, and delivers it directly to the builder. (If no warrior is available nearby, builders cleanly pause procurement and wait for combat thralls rather than engaging hostiles themselves).
    7. _In-Inventory Resource Synthesis Engine_: Automatically synthesizes high-tier multiblock components from raw mob ingredients (e.g. 4 String $\to$ 1 Wool, 1 Bone $\to$ 3 Bone Meal, 9 Bone Meal $\to$ 1 Bone Block, 9 Slimeballs $\to$ 1 Slime Block, 4 Magma Cream $\to$ 1 Magma Block, 1 Blaze Rod $\to$ 2 Blaze Powder, 1 Ender Pearl + 1 Blaze Powder $\to$ 1 Eye of Ender, 4 Prismarine Shards $\to$ 1 Prismarine, 9 Shards $\to$ 1 Prismarine Bricks, 4 Shards + 5 Crystals $\to$ 1 Sea Lantern, 4 Rabbit Hide $\to$ 1 Leather, 9 String $\to$ 1 Cobweb).
    8. _Strict Safety & Build Protection_: Never hunts player pets, named mobs, villagers, iron golems, allays, or allied minions (`isSafeHuntTarget`). Never breaks player-placed blocks, active blueprint structures, processed materials (planks, bricks, slabs, glass), or blocks within 12m of player beds, chests, or respawn anchors.
    9. _Hazard Avoidance_: Inspects all 6 orthogonal directions and refuses to break blocks adjacent to lava.
    10. _Tool Self-Crafting_: Synthesizes wooden or stone tools (pickaxes, axes, shovels) from timber and stone when tools break or are missing.
    11. _Autonomous Supply Depots & Mining Inventory Retention_: For construction sessions, builders deposit leftover building materials into nearby chests or craft an 8-plank Chest upon session completion so slots are clean for future builds. In mining/dismantle sessions, minions retain 100% of mined ores and materials in their 9-slot backpacks until their inventory is completely full. When mining blocks, if a minion's backpack fills to capacity, drops are shared with nearby teammate minions in the same session within 16m. If all teammates are full, minions craft and deploy an autonomous chest directly from planks or logs without inventory slot exhaustion. Food rations (`DataComponentTypes.FOOD`) and torches (`Items.TORCH`) are strictly protected from deposit. At session completion, loose site drops are vacuumed directly into minions' open backpack slots with audio feedback (`ENTITY_ITEM_PICKUP`) and persistence marking (`markDirty()`), with autonomous chest deployment fallback for overflow so no loot is lost.
- **Autonomous Blueprint & Mining Chaining Engine (`ConstructionManager`, `MinionBuildGoal`)**:
  - _Seamless Multi-Blueprint & Mining Transitions_: When builder minions finish a construction or dismantle/mining session, they immediately scan their 128-block vicinity for other pending active sessions belonging to their master instead of halting or grounding.
  - _Egress Exclusion & Zero Particle Traps_: `ConstructionManager.completeSession` completely bypasses building egress (`startEgressFromStructure`) whenever chaining to an active adjacent session (`nextSession.isPresent()`) for both construction and mining. Minions never trigger building egress, portal/enchant particle trails, or forced downward glide descent (`-0.22D`) that previously caused minions to stall until their feet hit the ground. Any active egress state is cleanly purged via `clearBuildingEgress()`.
  - _Uninterrupted 3D Arcane Levitation Flight_: Minions transition between consecutive mining and building sites via continuous 3D Arcane Levitation, keeping `activelyBuilding = true`, `arcaneLevitating = true`, and `noGravity = true`, bypassing perimeter stationing (`setSitting(false)`, `setGuardAnchorPos(null)`). Extended navigation stall thresholds (up to 160 ticks / 8.0s) allow open-air aerial flight across long distances without dropping into ground navigation even when transitioning to lower-elevation tasks.
  - _Multi-Site Placement During Active Work & Non-Destructive Queueing (with Deferred Mining Re-Scan)_: If the commander places down additional blueprints or mining areas while minions are actively working elsewhere (even overlapping the exact same site, such as excavating a hill and placing a structure blueprint on the cleared site, or placing a mining area over a structure that builders are still finishing), sessions never cancel each other. Instead, they queue cleanly in First-In, First-Out order—and any queued overlapping `DISMANTLE` / `MINE` session stays active (`markPendingRescanWhileBlocked`) without premature empty-area completion and automatically re-scans `worldBoundingBox` (`rescanDismantleTasksIfNeeded`) as soon as the older build finishes so newly placed blocks are mined too.
  - _Strict FIFO Task Ordering (100% Finish-Before-Start)_: Minions strictly commit 100% of their construction and excavation efforts to the earliest placed active session (`session.getCreatedTick()`) before any minion begins work on subsequently placed jobs. Minions will never abandon an older blueprint or mining area to start a newer job, even if the newer job is physically closer.
  - _3D Bounding Box Proximity Metric (`getSquaredDistanceToSession`)_: Proximity is evaluated against the session's 3D bounding box (`session.getWorldBoundingBox()`) rather than just the anchor coordinates, ensuring deep underground excavations (such as quarries extending down to bedrock at $Y=-60$) are always kept within the minion's 128m command radius.
  - _Deterministic Proximity Tiebreaking_: If multiple active sessions share the exact same creation tick, minions break ties by Euclidean distance to dispatch to the nearest site.
  - _Periodic 20-Tick Active Mobilization_: `ConstructionManager.tick` executes a 20-tick (1-second) mobilization pulse across a 128-block bounding box around active sessions, waking any stationed builders (`setSitting(false)`, `setGuardAnchorPos(null)`) so they never miss newly placed blueprints or mining areas even if they were stationed prior to placement.
  - _Autonomous `MinionBuildGoal` Persistence & Immediate Re-Leasing_: `ConstructionSession.markCompleted()` immediately deactivates completed sessions (`isActive() == false`). In `MinionBuildGoal.tryClaimTaskOrChainNextSession`, removed sessions are discarded immediately and chained tasks from the next session are claimed atomically without exiting the build goal.

### Arcane Builder Levitation & Player-Like Ground Navigation (`MinionBuildGoal`, `MinionEntity`, `WaypointHoldGoal`, `MinionFormationFollowGoal`, `SentinelGuardGoal`)

- **Pure Ground Navigation & Removal of Traversal Levitation**: Traversal levitation has been completely stripped from normal minion movement. Non-builder minions navigate on the ground using standard `MobNavigation` and enhanced player-like $1.25\text{D}$ step height:
  - **Player-Like Step Height ($1.25\text{D}$)**: With `GENERIC_STEP_HEIGHT = 1.25D`, minions walk smoothly over slabs (0.5D), stairs (0.5D/1.0D), carpets, trapdoors, and 1-block steps natively with zero physics hesitation, zero collision stall, and zero purple particles.
  - **Natural Barrier Pathfinding**: Minions pathfind _around_ 2-block obstacles, walls, fences, and pits using standard ground navigation just like vanilla mobs, eliminating unwanted launches into the sky.
  - **Smart Companion Catch-Up Teleportation**: Follower minions (`MinionFormationFollowGoal` and `MinionFollowLeaderGoal`) feature companion catch-up teleportation:
    - If a minion falls into a deep chasm, pit, or gets trapped behind a high wall ($> 10$ blocks away from leader/owner) and remains navigationally stuck for $\ge 40$ consecutive ticks ($2.0\text{s}$), it automatically teleports directly to its commander or squad leader.
    - If distance exceeds 24 blocks ($576.0\text{D}^2$), the minion immediately teleports to catch up, ensuring squad cohesion without aerial launches.
  - **Combat Grounding**: Minions fighting ground targets remain firmly grounded and never launch into the air from entity collisions.
  - **Selected-Only GUI Teleportation**: The Command Scepter GUI "✦ Teleport" action exclusively recalls **selected minions** within the 64-block command radius (and can also pull selected/deferred minions across loaded dimensions). Unselected minions remain stationed at their posts or on their patrol routes. If no minions are selected, the button remains disabled with informative feedback.
  - **Universal Cross-Dimension Following (`MinionDimensionFollowHelper`, `MinionEntity.teleportToPlayerAndResolve`, `ExampleMod`)**: Listening to `ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD`, actively following minions (`isSelected()`, non-sitting, non-anchored, non-patrolling, non-building, non-leashed, non-riding) and non-sitting escorts of transferred Squad Leaders automatically transition across dimensions (Overworld, Nether, The End, and modded dimensions) via `TeleportTarget.ADD_PORTAL_CHUNK_TICKET`—refreshing formation anchors, preferring non-portal safe blocks beside portals, resetting portal cooldown (`resetPortalCooldown()`) to prevent bounce-back, and deferring safely on `ServerTickEvents.END_SERVER_TICK` if the player arrives over open Nether lava or End void until solid ground is reached.
  - **2x2 Shore Platform Enforcement Over Lava (`MinionEntity.findSafeTeleportDestination`, `hasAdjacentLavaOrHazard`)**: When a commander is airborne over a lava lake, teleport destination lookup rejects 1-block wall protrusions/ledges in both downward column scans and expanded shore scans (`3–16` blocks), requiring a verified `2x2` standable platform (preferring shore ground at/below player elevation and interior blocks away from adjacent lava/fire) and limiting 1-wide bridge/portal ledge fallbacks strictly to grounded commanders.
  - **Patrol Route Detachment**: Selecting a patrolling minion to follow the player explicitly and permanently detaches it from its patrol route (`setPatrolRouteId(-1)`), allowing direct command without goal conflicts.
  - **Hierarchical Destination Resolution**: `resolveActiveTargetDestination()` dynamically reconciles explicit goal destinations, active combat targets, waypoint/guard anchors, commander positions, and navigation waypoints.

- **Arcane Builder Levitation**: Elevated multiblock construction completely transcends temporary scaffolding generation and block climbing. Builders maintain permanent 3D Arcane Levitation throughout construction:
  - **Dynamic 3D Hover Station**: The minion calculates an optimal 3D air station adjacent to the target block ($1.4\text{D} \to 1.8\text{D}$ horizontally away, with unobstructed headroom) and smoothly glides to it at $0.35\text{D}$ velocity.
  - **Arcane Runes & Safe Hovering**: Emits purple and cyan portal/enchant particles (`PORTAL` and `ENCHANT`) around the builder's boots while hovering. Gravity is suppressed and fall damage is 100% neutralized.
  - **Elevated Task Chaining**: Upon placing or dismantling a block, the builder immediately leases the next topological task in the sequence and glides directly to the next block station without descending to the ground.
  - **Smooth Earthward Landing & Roof Exit**: When all tasks are completed or work is paused, the builder's `activelyBuilding` state releases, allowing universal levitation to carry the worker smoothly off the roof to the master or ground post.
  - **Zero Scaffolding Clutter**: Permanently eliminates minion suffocation inside scaffolding blocks, wall-scraping friction, and leftover scaffolding clutter with 100% pure Universal Arcane Levitation.

### Builder Ceiling Clearance, Doorway Navigation & Entombment Safety Systems (`MinionBuildGoal`, `MinionEntity`)

To eliminate issues where builders get stuck inside completed rooms, ram upward into solid ceilings when targeting roof blocks, ignore doorways, or become entombed inside placed blocks, `MinionBuildGoal` incorporates a comprehensive 5-layer navigation safety suite:

```
                            [Builder Task Assigned]
                                       │
                    ┌──────────────────┴──────────────────┐
                    ▼                                     ▼
        [Ceiling / LOS Obstructed?]             [Clear Overhead Headroom]
        • hasCeilingAboveMinion(3) == true      • hasCeilingAboveMinion(3) == false
        • hasLineOfSightToStation() == false    • hasLineOfSightToStation() == true
                    │                                     │
                    ▼                                     ▼
       [Ground Navigation Forced]              [Arcane Levitation Enabled]
       • MinionNavigation (A*)                 • 3D Air Hover Station (0.35D vel)
       • Door Traversal (canPathThroughDoors)  • Clamped vy <= 0 if ceiling within 1.9D
       • Pathfinds through doorway             • 12-tick stall fallback to ground
                    │                                     │
                    └──────────────────┬──────────────────┘
                                       │
                                       ▼
                   [Pre-Placement Entombment Safeguard]
                   • minionBox.intersects(targetBox)?
                   • Lateral Nudge >= 1.2D / Open Step
                                       │
                                       ▼
                     [Block Placed Safely & Cleanly]
```

1. **Ceiling Clearance Raycast & Suppressed Levitation**:
   - Before engaging 3D flight, `hasCeilingAboveMinion(serverWorld, 3)` scans up to 3 blocks directly above the minion's head/feet ($Y+2 \to Y+5$).
   - If solid ceiling blocks are detected overhead (e.g. minion is inside a room and the target block is on the roof or upper floor), Arcane Levitation is strictly suppressed and ground navigation is forced (`groundNavigationForced = true`).
   - This forces the builder to use standard A\* ground pathfinding (`MinionNavigation`) with open door traversal enabled (`setCanPathThroughDoors(true)`, `setCanEnterOpenDoors(true)`), guiding the builder naturally out through doorways and hallways rather than blindly lifting into ceilings.

2. **Line-of-Sight (LOS) Hover Station Validation**:
   - When evaluating candidate hover positions ($1.4\text{D} \to 1.8\text{D}$ offset), `hasLineOfSightToStation(serverWorld, candidateStation)` casts a collider raycast from the minion's eye position to the hover point (`stationVec + 0.2D`).
   - If interior walls, partitions, or ceilings obstruct direct line of sight, the hover candidate is rejected and the minion remains in ground navigation mode until an unobstructed path through a door or window is traversed.

3. **12-Tick Collision & Stall Fallback**:
   - While levitating, `MinionBuildGoal` tracks consecutive stall and collision ticks (`stallCollisionTicks`).
   - If the minion hits horizontal obstacles or encounters unexpected ceiling resistance while attempting upward movement (`minion.horizontalCollision || (hasCeiling && delta.y > 0)`), `stallCollisionTicks` increments.
   - Upon reaching 12 consecutive stall ticks ($\ge 0.6\text{s}$), the goal automatically cancels levitation (`setArcaneLevitating(false)`), resets the hover vector, drops the minion to the ground, and falls back to ground A\* pathfinding (`groundNavigationForced = true`) targeting a walkable stand position (`findSafeStandPositionNear`) through doorways.

4. **Vertical Velocity Ceiling Clamping**:
   - In both `MinionBuildGoal` kinematic velocity calculations and `MinionEntity` core travel ticking, vertical velocity is ceiling-checked:
     - `MinionBuildGoal`: If `hasCeilingAboveMinion(serverWorld, 2)` is true and desired vertical velocity $v_y > 0.0\text{D}$, upward velocity is hard-clamped to $0.0\text{D}$ (`vel = new Vec3d(vel.x, 0.0D, vel.z)`), fully preserving horizontal navigation while eliminating ceiling ramming.
     - `MinionEntity`: If `solidCeilingDirectlyOverhead` is true within $1.9\text{D}$ overhead, vertical traversal impulses $v_y > 0$ are clamped to $0.0\text{D}$.

5. **Self-Intersection Block Entombment Prevention (`nudgeMinionAwayFromTargetBlock`)**:
   - Before executing `serverWorld.setBlockState()` for any single-block or double-block (door) structure component, the goal tests bounding box intersection (`minionBox.intersects(targetBox)`).
   - If the minion is standing on or inside the target block coordinates:
     1. Scans orthogonal cardinal directions (`NORTH`, `SOUTH`, `EAST`, `WEST`, `UP`) for adjacent open ground with clear headroom.
     2. If found, teleports/nudges the minion cleanly to the adjacent coordinate (`requestTeleport(escapeVec)`).
     3. If surrounding spaces are tight, applies a normalized lateral push vector $\ge 1.2\text{D}$ away from the block center, resetting velocity to zero.
   - For double-block doors, the check is applied to both lower and upper door blocks (`targetPos` and `targetPos.up()`), completely eliminating entity suffocation and physics locking inside placed blocks.

6. **Builder Block Phasing (`noClip = true`) & Freedom of Movement**:
   - **Autonomous Block Phasing**: Builder minions can pass through blocks (`this.noClip = true`) **strictly and only** while actively building (`activelyBuilding = true`) or evacuating a structure post-completion (`exitingBuilding = true`).
   - **Complete Elimination of Indoor Trapping**: When placing upper-floor blocks, roofs, or battlements, builders are no longer trapped indoors looking up at ceilings. They fly directly through floors, walls, and ceilings in 3D without encountering collision obstruction or having vertical velocity clamped by intermediate ceilings.
   - **Mutual Shoving Suppression**: While phasing, builders ignore entity shoving and collision physics (`pushAwayFrom`, `isPushable`), ensuring they fly smoothly without interference from allies.
   - **Client-Server Synchronization**: Phasing status is synchronized to the client via `PHASING_BLOCKS` tracked data, guaranteeing zero client-side rubberbanding or jitter.

7. **Post-Construction Structure Egress & Free Roaming Perimeter Relocation**:
   - **Safe Exterior Evacuation Before Collision Restoration**: Builders never lose their block-phasing ability while still inside a structure. When construction completes (or if a session is cancelled), `startEgressFromStructure` is triggered. The builder remains in 3D levitation with `noClip = true` until it has physically moved outside the structure bounding box and reached clear ground with unobstructed headroom. Only then does `finishBuildingEgress` restore normal collision physics (`noClip = false`) and gravity.
   - **360° Angular Perimeter Waypoint Distribution (Guaranteed Full Flank Spread)**: Rather than clustering at the front door, perimeter waypoints are calculated along a continuous closed ring around all four sides of the structure (South/Front, East Flank, North/Back, West Flank). For $N$ builder minions, stations are distributed at uniform angular intervals ($360^\circ / N$) with unique deduplicated coordinates. Minions are safely relocated directly to their assigned flank station upon completion and evacuated from the structure with golden beacon beams (`END_ROD` + `GLOW`) and chime audio (`BLOCK_AMETHYST_BLOCK_CHIME`).
   - **Autonomous Free Roaming (No Hold Position Lock)**: Upon concluding a build or mining session with no chained blueprint queued, builder minions are released to roam freely on foot (`setSitting(false)`, `setGuardAnchorPos(null)`, `isSelected(false)`). They do not lock into a sit or guard stance, do not show `[HOLD]` badges, and naturally wander the local area (`WanderAroundFarGoal`).
   - **Autonomous Mobilization for New Blueprints**: Roaming or stationed builders automatically mobilize (`setSitting(false)`, `setGuardAnchorPos(null)`) and start constructing whenever a new blueprint or mining area is placed within 128 blocks (`MinionBuildGoal.canStart()`). Commanders never need to manually find or re-select them.
   - **Construction Drift Elimination**: While actively building with block-phasing enabled, builders fly directly in 3D through walls and ceilings straight to their target hover station. They never fall back to ground-based doorway exit waypoints (`findStructureExitWaypoint`), preventing them from wandering outside away from the build.
   - **Unified Stationing & First-Click Selection**: Stationing via remote scepter waypoint pings or close-up right-clicks shares the unified stationing contract (`isHoldingPosition()`). Right-clicking any stationed builder immediately transitions them to active follow mode on the first click.

8. **Persistent Zero-Timeout Builder Execution & Arcane Phase-Shift**:
   - **Eradication of Premature Halting & Timeout Loops**: Previously, builders stalled near completion on complex structures (e.g., Workshops, Smithies, Cottages) when only interior ground details (anvils, grindstones, blast furnaces, chests, lanterns) remained. Because exterior walls and roofs are completed earlier, roof-standing builders had line-of-sight to ground tasks occluded and could not pathfind down high roofs. Under the legacy architecture, an artificial 400-tick (20s) navigation timeout released the task lease, paused `activelyBuilding`, and triggered a failure cooldown, leaving builders frozen in place until manually re-selected.
   - **Arcane Phase-Shift Resolution**: All timeout loops, task surrender counters, and failure penalties have been eliminated. When an active builder encounters navigation stalls or physical obstacle occlusions for $\ge 40$ ticks (~2.0s), the builder initiates an **Arcane Phase-Shift**:
     - Teleports directly to the calculated work hover station or safe adjacent ground (`minion.requestTeleport(...)`).
     - Emits magical `PORTAL` particles and triggers an arcane enderman warp audio cue (`SoundEvents.ENTITY_ENDERMAN_TELEPORT`).
     - Immediately resumes continuous block placement without abandoning tasks.
   - **Continuous Goal Execution**: `MinionBuildGoal.shouldContinue()` remains active for the entire duration of an active construction session (`session != null && session.isActive()`). When `currentTask == null`, the builder polls `session.claimNextTask(...)` every tick while maintaining its active building stance without dropping back to idle.
   - **Double-Block Multi-Part Synchronization**: When placing lower halves of multi-part components such as doors (`DoubleBlockHalf.LOWER`), the server session automatically marks the corresponding upper task (`DoubleBlockHalf.UPPER`) as completed, preventing task desynchronization and eliminating stalls where builders wait for already-occupied spaces.
   - **Hanging Block Fast-Path Validation**: Hanging fixtures (`LanternBlock.HANGING`) are marked ready as soon as their overhead supporting block exists in the world, preventing detail blocks from being blocked indefinitely.
   - **World-Space Rotated Structure Exit Navigation**: `findStructureExitWaypoint` utilizes true transformed world positions rather than raw unrotated blueprint offsets, ensuring ground pathfinding accurately targets open doorways when navigating structures in any quadrant rotation.

---

## 7. Structure Deconstruction, Mining Area Clearance & Bedrock Immunity

The deconstruction engine (`CommandMode.MINE`, `MiningMode`, `ConstructionManager`, `ConstructionSession`, `MiningConfirmModalScreen`, `ClientMiningCaptureTracker`) operates exclusively via **Custom Area Boundary Selection** (`AREA`). While an experimental direct point-and-click dismantle mode was explored during development, mining was consolidated strictly into custom 3D boundary selection to eliminate unintended deconstruction of player builds, ensure comprehensive voxel count and bedrock safety verification, and support full underground depth adjustment with confirmation modals.

```
                              [MINE Operating Mode]
                                        │
                                        ▼
                         [Custom Area Quarry Selection]
    • Configurable 3D boundary volume (`Pos1` ➔ `Pos2`)
    • Fiery orange/amber ghost grid wireframes & block outlines
    • Unified bi-directional height & underground depth adjustment
    • Dedicated Confirmation Modal (`MiningConfirmModalScreen`)
    • Non-overlapping right-aligned stepper buttons: [-5] [-1] [+1] [+5]
    • Non-blocking FIFO minion job dispatch (stalled Survival builds never block other workable non-overlapping jobs)
```

### 7.1 Exclusive Operational Mode: Custom Area Quarry Selection (`AREA`)

Commanders establish exact 3D excavation boundaries in the world, working symmetrically to `DESIGN` mode grid selections but engineered to excavate blocks top-to-bottom:

- **Strict Custom Area Selection**: Scepter interactions and Command Hub GUI controls in `MINE` mode route directly and exclusively to custom area boundary selection (`MiningMode.AREA`).
- **Sequential Corner Selection**: Sequential left-clicks (`Pos1` ➔ `Pos2`) establish the horizontal footprint and baseline surface layer.
- **Bi-Directional Depth & Height**: In-world mouse scrolling and keyboard shortcuts allow vertical expansion upward or deep underground mining past the baseline layer.
- **Full Safety Modal**: A dedicated modal (`MiningConfirmModalScreen`) provides complete dimension metrics, destructible block counting, height adjustment, and one-click dispatch before minions begin excavation.

### 7.2 Configurable 3D Area Boundary & Sequential Corner Invariants

In **`AREA`** mining mode, commanders define the 3D excavation boundary using sequential left-clicks:

- **Unified Click Interception & Stepping (`ClientMiningCaptureTracker`)**:
  - Left-clicks in `MINE` mode (with `MiningMode.AREA` active) are intercepted via `AttackBlockCallback` and `attackKey` handlers, routing through authoritative corner-stepping logic.
  - **1st Left-Click (`Pos1`)**: Sets Corner 1 anchored on top of the targeted block surface adhering to the Unified Surface Anchoring Contract. Emits a vibrant fiery orange marker box (`0xFFFFA500`), sparkle particle burst, note block chime (`1.2F` pitch), and actionbar confirmation: `§6✦ Mining Pos1: §f[X, Y, Z]`.
  - **Live Candidate Aiming Preview**: Aiming around the world with `Pos1` set projects a live candidate bounding wireframe and real-time ghost grid block outlines spanning from `Pos1` to the targeted crosshair block.
  - **2nd Left-Click (`Pos2`)**: Sets Corner 2 on the opposite diagonal, completing the 3D volume footprint. Emits sparkle particles, resonant note block chime (`1.4F` pitch), and actionbar confirmation: `§6✦ Mining Pos2: §f[X, Y, Z]`.
  - **Subsequent Left-Clicks (Cycle)**: Left-clicking with both corners set starts a new selection cycle (`Pos1` set to clicked block, `Pos2` cleared).
  - **`Cmd/Ctrl` + Left-Click (Reset)**: Instantly clears both `Pos1` and `Pos2` anywhere (via `MouseMixin` / `ScepterAreaSelectionHelper`) with a bass tone (`BLOCK_NOTE_BLOCK_BASS`), guaranteeing the next left-click begins anew at `Pos1`.

### 7.3 Real-Time In-World Height & Depth Adjustment (Unified Bi-Directional Control)

Commanders can dynamically adjust excavation depth and height without placing temporary scaffolding blocks:

- **Unified Bi-Directional Height & Underground Digging (`AreaSelectionHeightHelper`, `ClientMiningCaptureTracker`)**:
  - **Above Ground**: Scrolling or stepping upward increases excavation height ($+1 / +5$), clamped cleanly to `MAX_HEIGHT` and world build height. Decreasing height shrinks down toward the baseline surface layer (`initialBaseY`) where the player placed the selection.
  - **Top-Layer Isolation & Underground Quarrying**: Decreasing past height 1 at `initialBaseY` first shifts the 1-block selection slice down once onto the top ground layer (`baseY - 1`), letting players skim or strip only that top layer before further downward steps expand the quarry floor deeper underground (clamped safely at world bottom).
  - **Seamless Bi-Directional Crossover**: When underground, increasing height pulls the quarry floor back up to the single top ground layer (`baseY - 1`), pops onto `initialBaseY`, and smoothly crosses over into above-ground expansion. (`setHeight` and `MiningConfirmModalScreen` preserve the `baseY - 1` cap while underground.)
- **Mouse Scroll Interception (`MouseMixin`)**:
  - Holding **`Cmd/Ctrl` + Mouse Scroll** while holding the Scepter in `MINE` mode (with `MiningMode.AREA` active):
    - Scroll **Up**: Expands height upward or pulls depth up from underground by +1 block.
    - Scroll **Down**: Lowers height downward or digs deeper underground by -1 block.
    - Holding **`Shift` + `Cmd/Ctrl` + Scroll**: Fast-steps height/depth by $\pm 5$ blocks.
    - Cancels vanilla mouse scroll to prevent cycling hotbar item slots.
- **Keyboard Controls**:
  - Pressing **`]`** (Right Bracket) or **`Page Up`**: Increases boundary height / pulls depth up (+5 with `Cmd/Ctrl`).
  - Pressing **`[`** (Left Bracket) or **`Page Down`**: Decreases boundary height / digs deeper underground (-5 with `Cmd/Ctrl`).
- **HUD & Audio Feedback**:
  - Actionbar displays live height updates with underground depth: `§6✦ Mining Box Height: §fH §c[↓ Xb deep] §8| §7Dimensions: WxHxD (Vb)`.
  - Emits crisp note block hat audio feedback (`SoundEvents.BLOCK_NOTE_BLOCK_HAT`).

### 7.4 In-World Ghost Grid Wireframes & Semantic Highlighting (`BlueprintHologramRenderer`)

When in `MINE` mode with `MiningMode.AREA` active, the client hologram renderer projects in-world visuals:

- **Fiery Orange/Amber 3D Bounding Box**: Renders a glowing, pulsing fiery orange/amber wireframe box (`1.0F, 0.45F, 0.05F`) enclosing the entire excavation volume.
- **8 Vertex Accent Cubes**: Vibrant gold accent cubes (`0xFFFFD700`) highlight all 8 corners of the 3D bounding box.
- **Corner Highlight Markers**: `Pos1` (Orange `0xFFFFA500`) and `Pos2` (Amber `0xFFFFD700`) corner markers clearly indicate selection endpoints.
- **Curation-Aware Ghost Grid Outlines**: Scans the enclosed 3D volume in real time and renders fiery wireframe block outlines:
  - **All-Block Default Highlight**: If no curation filter is applied, **all** solid, destructible blocks in the area are highlighted with fiery grid boxes.
  - **Selective Curation Isolation**: If the commander selects specific block types in the curation modal (e.g., 2 ore types), **strictly and exclusively those curated block types** are highlighted with grids. Unselected blocks (e.g., stone, dirt, bedrock) do not render grid boxes.
  - **Active Session Synchronization**: Confirmed mining sessions broadcast `curatedBlockIds` via `SyncConstructionSessionPayload` to all clients, allowing in-world active quarry sessions to persistently project ghost grids specifically for the targeted blocks while minions dismantle them.
  - **Dynamic Clearance Vanishing**: As minions mine the blocks and convert them to air, individual grid boxes vanish immediately.
- **Camera-Facing Dimension & Voxel Count Badge**:
  $$\text{Mining Area: } W \times H \times D \quad | \quad \text{Destructible: } N \text{ blocks}$$

### 7.5 Mining Confirmation Modal Screen (`MiningConfirmModalScreen`)

To prevent accidental excavation of large areas, establishing an `AREA` mining boundary requires confirmation:

- **Modal Launch Triggers**:
  - Standard **Right-Click** on ground or in air with the Scepter in `MINE` mode (`AREA` sub-mode) when corners (`Pos1` and `Pos2`) are established.
  - Clicking **`[ ⛏ Confirm Area ]`** in the Command Hub GUI (`CommandScepterScreen`).
- **Inspection Metrics**:
  - **Coordinates**: Displays exact `Pos1` and `Pos2` coordinates.
  - **Dimensions & Volume**: Displays Width $\times$ Height $\times$ Depth and total voxel volume.
  - **Destructible Block Counter**: Counts and displays the exact number of solid, destructible blocks queued for mining (excluding air and indestructible bedrock), dynamically reflecting any active curation filters.
  - **Live Curation Summary**: Displays real-time curation status (e.g., `§eTargets: §aAll Types §8(142 blocks)` or `§eTargets: §b2 / 5 Types §8(36 blocks)`).
  - **Dedicated Curation Launcher (`[ 🎯 Curate Blocks ]`)**: Located directly below the coordinates and spatial metrics (`startX + 180`, `startY + 86`), opening the granular **`MiningCurationModalScreen`**.
- **Right-Aligned Height/Depth Stepper Row**: Interactive **`[ -5 ]`**, **`[ -1 ]`**, **`[ +1 ]`**, and **`[ +5 ]`** buttons are right-aligned against the right modal boundary (`startX + 184` to `startX + 284`), cleanly separated from the `§eHeight / Depth:` label and underground depth indicator (`§c[↓ Xb deep]`) with zero visual overlap.
- **Modal Action Buttons**:
  - **`[ ✔ Start Mining ]`**: Dispatches `StartMiningAreaPayload(pos1, pos2, curatedBlockIds)` to the server, clears client corner selections, plays horn/chime audio, and initiates top-to-bottom selective excavation.
  - **`[ ⌫ Reset ]`**: Wipes `Pos1` and `Pos2` corners across tracker and scepter data components.
  - **`[ ✖ Cancel ]`**: Closes the modal safely without modifying selection corners.
- **Universal Blur Removal**: Overrides `applyBlur(float delta)` with a clean no-op (`{}`) to maintain 100% tactical situational awareness of the battlefield.

### 7.6 Mining Curation Modal Screen (`MiningCurationModalScreen`)

The Mining Curation Modal brings the selective granular precision of `DESIGN` mode to resource extraction, enabling commanders to focus minions exclusively on high-value targets while leaving environmental terrain or aesthetic structures completely untouched:

- **Modal Launch**:
  - Opened via the **`[ 🎯 Curate Blocks ]`** button on the `MiningConfirmModalScreen`.
  - Seamless back-and-forth navigation: returning to the confirmation modal restores previous height/depth, dimensions, and dynamically updates total destructible block counts.
- **Terrain Scanning & Live Frequency Tally**:
  - Inspects real-world blocks across the client world volume `[pos1, pos2]`.
  - Detects all unique destructible block types and fluids (water, lava, plants, flowers, torches) present in the volume and tallies exact block counts per type.
  - Sorts blocks descending by frequency, rendering rendered 3D block icons (`ItemStack`), localized block names, namespaced identifiers (`namespace:path`), and total count tallies (`×N`).
  - **Water & Lava Fluid Ingestion**: Water and Lava source blocks are recognized as valid curation entries, rendered with `WATER_BUCKET` and `LAVA_BUCKET` icons, and checked by default. Commanders can selectively uncheck them to preserve water bodies or check them to have minions drain and remove them.
- **Interactive Filtering & Bulk Controls**:
  - **Individual Block Row Toggles**: Click **`[ ✔ Mine ]`** (emerald green) or **`[ ✕ Don't Mine ]`** (dark red) to whitelist or blacklist specific block types.
  - **`[ ✔ All ]` Bulk Button**: Marks every detected block type as `✔ Mine` with a single click.
  - **`[ ✖ Clear ]` Bulk Button**: Marks all detected block types as `✕ Don't Mine`.
  - **`[ ⇄ Flip ]` Invert Button**: Swaps all `✔ Mine` and `✕ Don't Mine` states in one click—making it effortless to pick the blocks minions should **not** mine and invert, even after clearing.
  - **Automatic Persistent Exclusions**: Unchecked (`✕ Don't Mine`) block types stay automatically excluded when adjusting quarry height or nudging the bounding box (`ClientMiningCaptureTracker.applyExclusionsToDetectedBlocks`), and unchecking every block sends `SKIP_ALL_SENTINEL` rather than silently reverting to mining all blocks.
  - **Real-Time Search Bar (`[ 🔍 Search blocks... ]`)**: Live query filtering matching display names (e.g. `Oak`, `Iron`, `Water`), mod namespace prefixes (`minecraft`), or registry paths (`log`, `ore`, `water`).
- **Non-Overlapping Bottom Tray**:
  - The Selected Targets summary (`Selected: X / Y Types (N blocks to mine)`) renders in its own dedicated status bar elevated above the `[ ✖ Cancel ]` and `[ ✔ Apply ]` action buttons, ensuring zero overlap across all GUI scales.
- **Selective In-World Ghost Grid Highlighting & Curation Invariants**:
  - In MINE mode, `BlueprintHologramRenderer` dynamically filters in-world 1×1×1 fiery ghost grid boxes:
    - **No Curation**: All block types in the mining volume render ghost grid boxes (with water highlighted in vibrant aqua/cyan and lava in fiery orange-red).
    - **Specific Curation (e.g. 2 blocks)**: Only those selected block types render ghost grids; unselected blocks (and unselected fluids) are completely hidden from the grid overlay.
    - **Live Feedback**: Synchronizes live in real time as blocks are toggled inside the curation modal, with automatic revert if curation is canceled.
    - **Persistent In Active Excavation**: Once confirmed and mining begins, the ghost grid continues to highlight only the curated targets as minions break them.
- **Fail-Safe Apply vs. Skip-All Contract**:
  - Unchecking every detected block emits `SKIP_ALL_SENTINEL` and blocks starting an empty quarry in `MiningConfirmModalScreen` with a clear warning instead of silently reverting to mining all blocks!
- **Accurate In-World Completion Contract**:
  - `ConstructionSession.hasRemainingBlocksInWorld()` only evaluates curated block IDs.
  - Minions excavate only whitelisted blocks (e.g., harvesting oak logs and leaves in a clearing, or removing water). Once all curated blocks are mined, the session completes cleanly, celebrates with fanfare, and dismisses the wireframe outline immediately even if hundreds of unselected dirt or stone blocks remain in the area.
- **Uncurated World Block Safeguard (Dynamic Environmental Changes)**:
  - If a block at a queued task location is replaced or changed in the world (e.g. falling gravel, flowing fluid transforming into stone, or manual player block placement) into an uncurated block, `ConstructionSession.claimNextTask()` detects `isNotCurated` and auto-completes the task instantly without dispatching workers.
  - Furthermore, `MinionBuildGoal.executeDismantleWork()` checks that the target block is still in `curatedBlockIds` prior to breaking, guaranteeing minions never break uncurated blocks under any race condition.
- **Player Connect & Reconnect Synchronization (`ConstructionManager.syncToPlayer`)**:
  - Registered to `ServerPlayConnectionEvents.JOIN`, transmitting all ongoing active sessions, dimensions, and curation whitelists to players immediately upon joining the server. Wireframes and ghost grids render accurately without needing a client restart.

### 7.7 Reverse Topological Top-Down Execution & Zero Air-Mining Guarantee

- **Top-Down Reverse Demolition Sorting**: Scans the 3D bounding box and sorts tasks strictly from highest Y level down to lowest Y level ($Y_{\max} \to Y_{\min}$), ensuring structures and terrain are cleared safely top-to-bottom without collapsing overhead blocks.
- **Independent Column-Based Mining Progression**:
  - `ConstructionSession.isDismantleTaskReady()` evaluates overhead clearances vertically on a per-column basis ($(X, Z)$) rather than enforcing a global layer-wide freeze across the entire quarry.
  - Workers excavating separate columns advance to deeper layers immediately once their overhead vertical column is clear, without waiting for peers to finish the entire layer across the quarry.
- **Zero Air-Mining Guarantee**:
  - Air blocks are completely excluded from task generation.
  - When leasing tasks in `claimNextTask()` or ticking in `MinionBuildGoal`, any task position that is already air in the world is auto-completed immediately. Minions **never** pathfind to, hover at, or swing pickaxes at air blocks, and never play villager sounds at empty air.
- **Automatic Wireframe Dismissal & Celebration**:
  - The construction manager continuously monitors active dismantle sessions (`hasRemainingBlocksInWorld()`).
  - As soon as all destructible blocks in the selected volume are cleared, the session marks `COMPLETED`, broadcasts `EndConstructionSessionPayload`, plays only the sparkling amethyst completion chime (`SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME`), spawns celebratory particles (`HAPPY_VILLAGER`, `TOTEM_OF_UNDYING`), and **instantly dismisses the wireframe outline**.
- **Mining & Building Completion Symmetry (Perimeter Teleportation & Free Roaming)**:
  - When mining operations conclude, minions receive identical post-completion treatment as builders:
    - **Perimeter Waypoints**: Waypoints are generated along the rim of the quarry ($Y_{\max} + 1$) or excavated ground footprint ($Y_{\min}$), ensuring stations are safely grounded above pits and caverns.
    - **Perimeter Teleportation**: Minions are distributed evenly along the perimeter and teleported directly to their assigned stations (`requestTeleport(wx, waypoint.getY(), wz)`).
    - **Beacon Fanfare**: Golden beacon particle beams (`END_ROD` + `GLOW`) and chime audio (`BLOCK_AMETHYST_BLOCK_CHIME`) erupt at every perimeter waypoint.
    - **Autonomous Free Roaming**: Minions are released to roam freely on foot (`isSitting() = false`, `guardAnchorPos = null`, `isSelected() = false`), clearing levitation upon landing and naturally wandering the surrounding area (`WanderAroundFarGoal`) until the next blueprint or mining area is placed down.
- **Anti-Bobbing Mining Flight & Uniform Hover Kinematics**:
  - Minions share the exact same 3D Arcane Levitation flight as builders during mining operations.
  - Hover stations are calculated at a uniform elevated altitude `targetPos.getY() + 1.25D` directly above the mined block (or `+0.05D` under tight ceilings), eliminating the vertical oscillation between trench floor and elevated air.
  - Mining swings freeze velocity completely (`setVelocity(0, 0, 0)`) during work ticks.
  - Zero gravity is maintained throughout the operation, preventing miners from falling when blocks beneath them are broken.
- **Dynamic Tool Equipping**: Automatically equips pickaxes for stone/brick/ore, shovels for dirt/gravel, and axes for wood.
- **Survival Direct Collection & Chest Logistics vs. Creative Zero-Drop Demolition**: In Survival mode, broken blocks are collected directly into minion inventories via `Block.getDroppedStacks` with `drop = false` rather than scattering across the ground. Minions hold onto all mined materials in their 9-slot backpacks across mining jobs until their inventory is completely full (unable to fit new drops), at which point they deposit into nearby chests (across the `128×64` village storage radius) or craft and deploy autonomous supply depot chests. In Creative mode, blocks are cleared cleanly without spawning entity drops or deploying chests, preventing world and inventory clutter during large excavations.

### 7.8 Universal Block Type Fidelity Across Demolition (`MINE` Mode)

Area deconstruction and mining clear every block type within the selected 3D volume:

- **Solid Terrain & Masonry**: Excavates stone, dirt, sand, gravel, deepslate, ores, wood, and brick structures from top to bottom.
- **Transparent & Decorative**: Clears glass, panes, stairs, slabs, fences, gates, banners, signs, and decorative items.
- **Lighting & Fixtures**: Demolishes torches, lanterns, campfires, and overhead lights cleanly.
- **Containers & Storage**: Empties and recovers containers (chests, barrels, furnaces, hoppers) into builder backpacks and storage.
- **Multi-Part Component Clearance**: Breaks doors, beds, and tall double plants across both halves cleanly, preventing orphaned floating blocks or desynchronized world states.
- **Fluid & Liquid Demolition**: Builder minions actively remove standing water and lava sources within the mining volume unless curated not to be mined. Minions scoop water using empty buckets (saving them into filled water buckets), craft buckets from iron ingots, scavenge storage, or displace fluids with solid blocks, preventing flooding and cleanly draining quarry pits. In `BUILD` mode, builders also automatically clear water sources before placing construction blocks.
- **Loot-Table-Faithful Drop Collection**: All block breaks — both direct `MINE` dismantle tasks and autonomous quarrying/timber felling — use `Block.getDroppedStacks()` to compute drops against Minecraft loot tables. Silk-touch pickaxes yield ice/glass/ore, fortune pickaxes multiply gravel/flint/coal/diamond yields, and enchanted axes produce extra logs — exactly as the player expects.
- **4-Tier Bedrock Immunity**: Bedrock, barrier blocks, and unbreakable structures are 100% immune and preserved.

### 7.9 4-Tier Bedrock & Indestructible Immunity Safeguards

Guarantees minions never break bedrock, barrier blocks, or world boundaries:

1. **Session Generation Filter**: Omits blocks with hardness $< 0.0\text{F}$ or `Blocks.BEDROCK` during initial task queue generation.
2. **Task Readiness Check**: Re-verifies indestructible criteria before assigning tasks to minions.
3. **Execution Guard**: In `executeDismantleWork()`, if an indestructible block is encountered, block destruction is bypassed, an anvil clank SFX (`BLOCK_ANVIL_HIT`) plays with smoke particles, and the task marks complete safely.
4. **Zero-Scaffolding Architecture**: With builders utilizing 3D Arcane Levitation, temporary scaffolding generation and cleanup are completely retired, preventing any unintended block modifications or ground corruption.

---

## 8. Arcane Builder Levitation & Player-Like Ground Navigation

All ephemeral scaffolding and combat sapper goals (`MinionSapperGoal`, `TraversalScaffoldingManager`) have been completely retired. Minions utilize a clean dual-navigation model:

- **Builder Arcane Levitation**: Builders exclusively possess 3D Arcane Levitation flight and block phasing (`noClip`) during active construction and structure egress (`MinionBuildGoal`). They smoothly fly, hover at work stations, phase through ceilings/walls, and exit completed structures without scaffolding clutter.
- **Pure Ground Navigation for Non-Builders**: All other minions (Warriors, Sentinels, Rangers, Minion Followers) navigate exclusively on the ground via standard `MobNavigation`:
  - **Player-Like Step Height ($1.25\text{D}$)**: Enhanced step height allows minions to step over slabs, stairs, carpets, trapdoors, and 1-block steps without jumping or levitating.
  - **Natural Barrier Pathfinding**: Minions pathfind around 2-block obstacles, walls, and pits rather than attempting flight.
  - **Companion Catch-Up Teleportation**: If separated from their owner or leader and navigationally stuck in deep holes or behind walls for $\ge 40$ ticks ($2.0\text{s}$), followers automatically catch up via teleportation, preventing estrangement without aerial launches into the sky.
- **Universal Indoor Navigation Safeguards & Door Auto-Opening**:
  - Closed wooden doors and gates in a minion's path automatically open (`autoOpenNearbyDoors`), allowing fluid movement through doorways.
- **Builder & Miner Kinematics Isolation & Ground Navigation**:
  - `MinionEntity.tickUniversalArcaneLevitation()` returns immediately for all minions matching `MinionRole.BUILDER` (including `AUTO` minions adapting to construction/mining) during active construction and structure egress (`activelyBuilding || exitingBuilding`). This completely prevents egress velocity from being overridden by universal levitation launches.
  - **Ground Navigation Outside Construction**: Outside active construction sessions (when following the player, marching in formation, patrolling, wandering, or holding station), builder levitation is immediately terminated (`setArcaneLevitating(false); setNoGravity(false);`). Builders navigate 100% on foot like normal players with 1.25D step height, never levitating over terrain hurdles or launching out of depressions.
  - **Elimination of Upward Collision Rocket Impulses**: Upward collision launch impulses (`Math.max(vel.y, 0.40D)`) are completely excised for builders as well as miners. Scraping against walls never launches workers skyward; builders smoothly glide at normalized 3D velocity directly to their hover station (`delta.normalize().multiply(speed)`), and phase-shift cleanly if physically obstructed.
  - **Universal Gentle Landing Descent on Build Completion**: When construction tasks finish, airborne builders and miners execute `tickGentleDescent(serverWorld)` with an anti-gravity glide straight down to solid ground, cleanly landing and disabling levitation with portal particles rather than hanging suspended in the sky attempting to pathfind to the player.
- **Quarry Miner Fly-Away Elimination**:
  - **Inter-Task State Preservation**: When waiting for the next block lease in an active session, minions maintain `activelyBuilding = true`, freeze their velocity to `(0.0D, 0.0D, 0.0D)`, and hover in place rather than dropping state or triggering formation follow.
  - **Dismantle Kinematics**: Wall scrapes during deconstruction never impart upward rocket velocity; velocity dampening guides miners directly to elevated hover stations (`targetPos.getY() + 1.25D`).
  - **Quarry Stall Phase-Shift**: Collision stalls in pits immediately phase-shift directly to the hover station instead of falling back to ground navigation or searching for non-existent structure exit doors.
  - **Construction Proximity Gating**: Formation follow, catch-up teleports, leader follow, and patrol goals check `isMinionEngagedInConstruction(this.minion)` (within 48 blocks of an active session), preventing minions from abandoning active quarries.
- **Participant-Only Construction Completion Stationing**:
  - `ConstructionSession` tracks the exact set of verified minion UUIDs that claimed tasks or placed/mined blocks (`participatingMinions`).
  - When construction or deconstruction finishes (`ConstructionManager.completeSession`), candidate minions are strictly filtered to verified participant builders that are **not** engaged in another active session (`engagedSnapshot`), and only minions actually **inside the completed structure** (`isInsideStructure(box)`) or **still hovering while finishing this session** (`engagedInThisSession && isArcaneLevitating()`) are relocated onto perimeter waypoints.
  - Bodyguards, Warriors, Sentinels, uninvolved builders, sitting/patrolling/escort minions, builders engaged in other active jobs, and participants already standing safely on the ground outside the structure are **never hijacked** or teleported to perimeter waypoints, and their positions, selection, following orders, or guard stations remain undisturbed.
- **Complete Fall Damage Immunity & Safe Descents**:
  - **Zero Fall Damage**: Minions working atop buildings or mining elevated ledges never take fall damage or play hurt sounds upon descending or falling (`handleFallDamage` and `damage(DamageTypes.FALL)` are completely negated during building, mining, levitating, exiting, or within a 100-tick grace window of construction activity).
  - **Controlled Landing Glide**: Airborne minions descending from completed work or heights execute `tickGentleDescent(serverWorld)` with an anti-gravity glide straight to solid ground with zero accumulated fall distance.

---

## 9. Advanced Mob Pathfinding Engine

### Scaffolding Pathfinding Evaluation (`MinionPathNodeMaker`)

Vanilla Minecraft's `LandPathNodeMaker` treats scaffolding as `PathNodeType.BLOCKED`, preventing mobs from climbing or traversing temporary platforms. The mod's custom path node maker re-evaluates vanilla scaffolding (`Blocks.SCAFFOLDING`):

- **Player-Placed Scaffolding Awareness**: Evaluates player-placed vanilla scaffolding as `PathNodeType.OPEN` (or `WALKABLE` when supported from below), allowing vertical ascent and horizontal span crossing across elevated platforms.
- **Elevated Platforms**: Evaluates standing on top of scaffolding as `PathNodeType.WALKABLE`, enabling fluid ground navigation across high-altitude platforms.

### Custom Navigation (`MinionNavigation`) & Universal Door Traversal

- Integrates `MinionPathNodeMaker` into a custom `MobNavigation` pipeline.
- Pre-configured with open and closed door traversal (`setCanPathThroughDoors(true)`, `setCanEnterOpenDoors(true)`).
- **Universal Door Traversal & Auto-Opening (`autoOpenNearbyDoors`)**:
  - Integrated directly into `MinionEntity.tick()` movement loops and `MinionBuildGoal`.
  - As minions walk or navigate towards targets, closed non-iron wooden doors, gates, and trapdoors within a 1.5-block bounding box are automatically opened (`DoorBlock.setOpen`), allowing smooth, uninhibited passage through doorway portals and residential entryways without pathing halts.
  - Complemented by `MinionBuildGoal.autoOpenNearbyDoors()` for builders moving materials through doorways.

### Interior Door & Portal Traversal

- Sets pathfinding penalties for `DOOR_OPEN`, `DOOR_WOOD_CLOSED`, `WALKABLE_DOOR`, and `TRAPDOOR` to `0.0F`.
- Leverages `LongDoorInteractGoal` and dynamic auto-opening to allow minions to open, walk through, and navigate doors smoothly without pathing stalls.

---

## 10. Tactical Ordnance & Warrior Thrown Weapon Arsenal

### Warrior Thrown Weapon Arsenal & Trident Duality

The `WARRIOR` archetype possesses advanced mastery over thrown weapons and projectile ordnance:

#### 1. Trident Duality (`TridentItem` & `TridentEntity`)

- **Dual-Stance Weapon Kinetics**: The Trident acts as both a heavy melee polearm and a long-range piercing javelin:
  - **Melee Zone ($\le 5.0\text{D}$, $\le 25.0\text{D}^2$)**: `MinionRangedAttackGoal` suppresses ranged attack triggers; `MeleeAttackGoal` takes priority, executing rapid thrusts at close range.
  - **Ranged Zone ($5.0\text{D} < d \le 20.0\text{D}$, $\le 400.0\text{D}^2$)**: `MinionRangedAttackGoal` activates; the warrior maintains spacing, adopts the `THROW_SPEAR` arm pose, charges for 20--40 ticks, and launches a server-authoritative `TridentEntity` with $1.6\text{F}$ velocity, accurate pitch/yaw orientation, and `ITEM_TRIDENT_THROW` audio.
  - **Disallowed Pickup Protection**: Minion-launched tridents initialize with `TridentEntity.PickupPermission.DISALLOWED`, preventing infinite arrow/trident duplication while ensuring seamless combat balance.
  - **Dual-Wielding Priority**: If a warrior carries a pure ranged weapon (Bow/Crossbow) in offhand, offhand ranged skirmishing is prioritized; otherwise, mainhand Trident duality governs combat.

#### Trident Loyalty Return Interception & Orbit Fix (`TridentEntityMixin`)

In vanilla Minecraft, tridents enchanted with **Loyalty** return to their thrower when hitting blocks or entities. While vanilla handles the return flight physics via `noClip = true` and acceleration vectors toward owner coordinates, vanilla **only** collects and despawns returning tridents inside `TridentEntity.onPlayerCollision(PlayerEntity)`.

Because `MinionEntity` is a `TameableEntity` (extending `PassiveEntity` and `PathAwareEntity`, not `PlayerEntity`), returning Loyalty tridents endlessly overshoot the minion's eye position, accelerate back and forth, and enter an infinite, buzzing orbit loop around the minion thrall.

To solve this, `TridentEntityMixin` intercepts returning Loyalty tridents server-side:

```
                  [TridentEntity Thrown by Minion]
                                 │
                     (Hits Mob or Terrain Block)
                                 │
                                 ▼
                     [Loyalty Return Engaged]
               • noClip == true
               • Vector acceleration toward owner
                                 │
                                 ▼
                   [TridentEntityMixin Intercept]
               • Method: tick() @ HEAD
               • Owner: MinionEntity (alive)
               • Distance: distSq <= 2.25D (1.5 blocks)
                                 │
                                 ▼
              ┌──────────────────┴──────────────────┐
              ▼                                     ▼
   [Mainhand Empty?]                     [Mainhand Occupied?]
   • Equip to Mainhand                   • Check Offhand
                                                    │
                                         ┌──────────┴──────────┐
                                         ▼                     ▼
                              [Offhand Empty?]        [Offhand Occupied?]
                              • Equip to Offhand      • Store in 9-Slot Backpack
                                                               │
                                                      ┌────────┴────────┐
                                                      ▼                 ▼
                                            [Backpack Has Room]  [Backpack Full]
                                            • Add to Inventory   • Drop at Feet
                                                      │                 │
                                                      └────────┬────────┘
                                                               │
                                                               ▼
                                               [Return SFX & VFX Triggered]
                                               • SoundEvents.ITEM_TRIDENT_RETURN
                                               • 8x PORTAL Particles
                                               • trident.discard()
```

- **Bytecode Mixin Target**: Injects into `tick()` at `HEAD` on `TridentEntity` (registered in `modid.mixins.json`).
- **Proximity Interception ($\le 1.5\text{D}$ / $2.25\text{D}^2$)**: When `isNoClip()` is active on the server and `getOwner()` is an alive `MinionEntity`, the mixin monitors squared distance to the minion. As soon as the trident reaches within $1.5$ blocks ($d^2 \le 2.25\text{D}$), proximity capture triggers.
- **Prioritized Equipment & Inventory Recovery**:
  1. **Mainhand (Primary)**: If the minion's mainhand is empty, the returning trident is immediately re-equipped in the mainhand (`EquipmentSlot.MAINHAND`), instantly priming the minion for subsequent melee or ranged strikes.
  2. **Offhand (Secondary)**: If the mainhand is occupied (e.g. sword or tool), the trident is equipped into the offhand (`EquipmentSlot.OFFHAND`).
  3. **9-Slot Internal Backpack (Tertiary)**: If both hands are occupied, the trident is safely deposited into the minion's 9-slot persistent internal inventory (`minion.getInventory().addStack(...)`).
  4. **Ground Drop Fallback**: If hands and all 9 backpack slots are full, the stack safely drops at the minion's feet (`minion.dropStack(...)`).
- **Audio-Visual Catch Feedback**:
  - Plays authentic trident return audio (`SoundEvents.ITEM_TRIDENT_RETURN`, `SoundCategory.NEUTRAL`, volume `1.0F`, pitch `1.0F`).
  - Spawns 8 purple `PORTAL` particles in the `ServerWorld` around the minion's catch coordinates.
- **Entity Cleanup**: Calls `this.discard()` to safely despawn the returning projectile entity, permanently eliminating infinite orbital loops.

#### 2. Frost Grenade Launching (`FrostGrenadeStickItem` & `FrostGrenadeEntity`)

- Equipped Warriors identify Frost Grenade Sticks as ranged tactical ordnance (`isThrownWeapon`).
- In combat, warriors maintain an 8--16 block pocket and lob cryogenic frost grenades via `shootAt(LivingEntity, float)`, creating instant snow transmutation zones, flash-freezing fluids, deploying powder snow rings, and inflicting freezing debuffs on enemy formations.

#### 3. TNT Stick Launching (`TntStickItem` & `TntProjectileEntity`)

- Warriors equipped with TNT Sticks launch explosive projectiles at hostile clusters, providing heavy artillery support.

---

### Handheld Tactical Ordnance Items

Commanders and minions alike can employ dedicated handheld ordnance:

### TNT Stick (`TntStickItem`)

- **Identifier**: `modid-mmcli-agent-modding:tnt_stick`
- **Creative Tab**: `ItemGroups.COMBAT`
- **Rarity**: `Rarity.EPIC`
- **Cooldown**: 5 ticks (0.25s) anti-spam delay
- **Action**: Right-clicking launches a TNT projectile with fuse priming sound (`ENTITY_TNT_PRIMED`).

### TNT Projectile (`TntProjectileEntity`)

- **Identifier**: `modid-mmcli-agent-modding:tnt_projectile`
- **Flight Physics**: Aerodynamic velocity with continuous smoke trail and flame particles.
- **Detonation**: Explodes on server collision with solid blocks or entities with a $4.0\text{F}$ explosive power.

### Frost Grenade Projectile Stick (`FrostGrenadeStickItem`)

- **Identifier**: `modid-mmcli-agent-modding:frost_grenade_stick`
- **Creative Tab**: `ItemGroups.COMBAT`
- **Rarity**: `Rarity.RARE`
- **Max Stack Size**: `1`
- **Cooldown**: 10 ticks (0.5s) anti-spam delay
- **Action**: Right-clicking launches an aerodynamic cryogenic projectile with custom throwing audio (`ENTITY_SNOWBALL_THROW` and `BLOCK_POWDER_SNOW_STEP`).
- **In-Game Tooltip**: Color-coded tactical summary detailing block transmutation, fluid conversion, powder snow perimeter, and freezing debuffs.

### Frost Grenade Projectile (`FrostGrenadeEntity`)

- **Identifier**: `modid-mmcli-agent-modding:frost_projectile`
- **Flight Physics**: Arcing thrown item physics leaving client-side snowflake (`SNOWFLAKE`) and snowball (`ITEM_SNOWBALL`) particle trails.
- **Direct Impact (`onEntityHit`)**: Deals $3.0\text{F}$ direct cold/blunt damage on entity impact (+5.0 bonus damage against fire-elemental mobs like Blazes and Magma Cubes).
- **Zero Explosive Destruction**: Causes no destructive blast damage, safely transmuting the landscape without destroying blocks.
- **Block Transmutation to Snow ($r = 3.5\text{D}$)**:
  - **Solid Snow Block Transmutation**: Converts destructible solid blocks (grass blocks, dirt, stone, cobblestone, wood logs, planks, leaves, sand, gravel, terracotta, etc.) directly into solid Snow Blocks (`Blocks.SNOW_BLOCK`).
  - **Snow Layer Surface Coating**: Automatically blankets exposed ground, surfaces, and air/replaceable vegetation above solid blocks with Snow layers (`Blocks.SNOW`).
  - **Bedrock & Container Immunity**: Unbreakable blocks (bedrock, barrier) and block entities/containers (chests, furnaces, barrels, spawners) are strictly protected and never modified.
- **Fluid & Fire Transmutation ($r = 3.5\text{D}$)**:
  - **Water Flash-Freeze**: Both still and flowing water blocks instantly crystallize into solid ice (`Blocks.ICE`).
  - **Lava Crystallization**: Still lava pools turn into obsidian (`Blocks.OBSIDIAN`), and flowing lava converts to cobblestone (`Blocks.COBBLESTONE`) accompanied by `BLOCK_LAVA_EXTINGUISH` audio.
  - **Fire Extinguishment**: Active fires (`Blocks.FIRE`, `Blocks.SOUL_FIRE`) and lit campfires are quenched with steam and `BLOCK_FIRE_EXTINGUISH` audio.
- **Perimeter Powder Snow Ring ($r \in [2.0\text{D}, 3.5\text{D}]$)**:
  - Scans ground level on the outer circle of the blast zone.
  - Places a ring of powder snow (`Blocks.POWDER_SNOW`) only on air/replaceable positions supported by solid ground or ice below, preserving an open center around the impact point.
- **Entity Debuffs ($r = 5.0\text{D}$)**:
  - **Fire Quenching**: Burning entities caught in the blast are extinguished (`entity.extinguishWithSound()`).
  - **Freezing Ticks**: Inflicts $360$ frozen ticks (`FREEZE_TICKS`), instantly covering the player's screen in frost vignette and triggering shivering/cold damage for non-immune entities. Respects `entity.canFreeze()`.
  - **Slowness III**: Inflicts `StatusEffects.SLOWNESS` level III (amplifier 2) for 160 ticks (8.0 seconds).
- **Visual & Auditory Feedback**: Spawns 60 snowflake, 30 snowball, 20 cloud, and 1 flash particles, accompanied by glass shattering (`BLOCK_GLASS_BREAK`) and snow crunch audio.

---

## 11. Data Components & Network Protocol Architecture

### Minecraft 1.21 Data Components (`ModDataComponents`)

Type-safe, immutable components attached to items such as the Command Scepter:

- `COMMAND_MODE`: Encodes active operational mode (`FOLLOW`, `STAY`, `MINE`, `BUILD`, `DESIGN`, `RECRUIT`, `PATHWAY`, `DEFAULT`).
- `MINING_MODE`: Encodes the active mining sub-mode (`MiningMode.DIRECT` or `MiningMode.AREA`).
- `ACTIVE_BLUEPRINT`: Encodes active blueprint identifier string.
- `TARGET_SQUAD`: Encodes active squad channel filter (`ALL`, `ALPHA`, `BRAVO`, `CHARLIE`, `DELTA`).
- `STRUCTURE_ROTATION`: Encodes integer quadrant rotation index ($0 = 0^\circ, 1 = 90^\circ, 2 = 180^\circ, 3 = 270^\circ$).
- `TARGET_ROLE`: Encodes the optional target `MinionRole` archetype for channeled rally ring transfiguration.
- `DESIGN_POS1` & `DESIGN_POS2`: Encodes active spatial capture corner coordinates (`BlockPos`).
- `MINE_POS1` & `MINE_POS2`: Encodes active area mining boundary corner coordinates (`BlockPos`).
- `LEGACY_ARCHITECTURE_STYLE` & `LEGACY_BUILDING_SIZE`: Migration data components ensuring backward compatibility with older save files and player inventories, preventing Minecraft 1.21 item deserialization error logs.

### Client-to-Server (C2S) Payloads

1. **`UpdateScepterPayload`**: Synchronizes active command mode, selected blueprint, target squad channel, rotation index, optional target archetype role, and directive dispatch flags.
2. **`StartMiningAreaPayload`**: Dispatches 3D boundary mining area coordinates (`pos1`, `pos2`) to the server to initiate full top-down area excavation in `ConstructionManager`.
3. **`UpdateMinionConfigPayload`**: Updates an individual minion's role archetype and squad assignment.
4. **`MassRolePayload`**: Batch-assigns a role archetype to all selected minions (or all matching squad minions) within a 64-block radius.
5. **`TeleportMinionPayload`**: Recalls an individual minion or broadcast-teleports all squad minions to the player.
6. **`DismissMinionPayload`**: Decommissions an individual minion (`targetMinionId > 0`), all selected squad minions (`TARGET_SELECTED = -2`), or all owned minions (`TARGET_ALL = -1`) within 64 blocks, guarded by modal confirmation dialogs.
7. **`DeselectMinionsPayload`**: Clears active unit selection for an individual minion or the entire army.
8. **`RetreatPayload`**: Dispatches instant tactical panic retreat (`Keybind R`), resetting combat targets, canceling guard posts, and recalling all squad minions to formation at sprint speed.
9. **`AnchorConstructionPayload`**: Dispatches player-anchored construction or deconstruction requests (`BlockPos clickedPos`, `Direction side`, `boolean isDismantle`, `boolean exactAnchor`). When `exactAnchor = true`, the server honors the exact client-nudged `BlockPos` without re-applying face offsets and validates the `128`-block command range + world build height bounds.
10. **`ModifyPatrolRoutePayload`**: Dispatches patrol route and escort hierarchy updates (`Action: ADD_WAYPOINT, REMOVE_WAYPOINT, CLEAR_ROUTE, ASSIGN_MINION, SET_ESCORT, CLEAR_ESCORT, TOGGLE_PATROL_MODE, MOVE_WAYPOINT`), dynamic `routeId`, `BlockPos pos`, `minionId`, and `targetMinionId`.
11. **`ConfigurePatrolRoutePayload`**: Dispatches custom patrol route configuration updates (Action: `SAVE` / `DELETE`), route ID, custom display name, 24-bit RGB color, and `PatrolMode` (`LOOP` / `PING_PONG`).
12. **`CreateCustomBlueprintPayload`**: Transmits player-authored blueprints (`id`, `name`, `description`, `List<BlueprintBlock> blocks` with relative offsets and block states) captured in **`DESIGN`** mode to the server for validation, dynamic registry injection, world persistence, and multi-client broadcast sync.
13. **`DeleteCustomBlueprintPayload`**: Requests the deletion and unregistration of a custom blueprint by its unique identifier (`String blueprintId`) from `CustomBlueprintManager`, `CustomBlueprintPersistentState`, and `BlueprintRegistry`. Enforced server-side via `ModNetworking.canDeleteServerBlueprint` (requiring singleplayer/LAN host or `SovereignPermissions.isAdmin`), immediately reconciling the client catalog via `syncToPlayer` if denied.
14. **`ToggleProtectedStoragePayload` / `SetStorageFilterPayload` / `SyncMatchedContainerItemsPayload` / `ToggleDrainStoragePayload` / `OrganizeStoragePayload` / `QueryOrganizeStatusPayload`**: Manages 3-mode container access (`OPEN`, `TAKE_ONLY`, `LOCKED`), per-container item deposit allowlists + preview-only `Match Chest` server reads, eligible container `Drain` flags, live Manage-open Organize availability queries (`QueryOrganizeStatusPayload`), and `[ ✦ Organize ]` / `[ ⏹ Stop Org ]` storage sorting passes via `ProtectedStorageManager` and `StorageOrganizeManager`.
15. **`ManageConstructionSessionPayload`**: Dispatches C2S actions (`CONTINUE` / `CANCEL`) from `UnfinishedBlueprintModalScreen` against a specific stalled or active construction session ID, owned by the requesting player.

### Server-to-Client (S2C) Payloads

1. **`SyncConstructionSessionPayload` & `SyncConstructionMissingPayload`**: Broadcasts the start, anchor coordinate, blueprint ID, rotation index, dismantle mode, 3D bounding box dimensions (`sizeX`, `sizeY`, `sizeZ`), curated block lists, and exact active Area Fill placement cell lists (`areaBlocks` for `build_area_*` / `custom_area_sbuild_*`) so `BlueprintHologramRenderer` renders active grid boxes strictly on the actual target cells (hiding the giant outer cage and unsupported solid/air cells for surface-restricted plants & items both before and after confirmation) plus live per-block missing-resource coordinates and remaining item counts.
2. **`SyncConstructionSessionDetailPayload`**: Streams live progress (`completedBlocks`, `totalBlocks`, `awaitingResources`, `stallTicksRemaining`) and per-item chest inventory breakdown on demand for `UnfinishedBlueprintModalScreen`.
3. **`EndConstructionSessionPayload`**: Broadcasts the termination (completion or cancellation) of a construction session so client wireframe renderers clear holographic geometry.
4. **`SyncPatrolRoutesPayload`**: Broadcasts the full synchronized set of world patrol routes across all dynamic color-coded channels to connecting and active players.
5. **`SyncCustomBlueprintsPayload` & `SyncCustomBlueprintsChunkPayload`**: Transmits saved custom `StructureBlueprint` catalogs (`List<StructureBlueprint>`) using `BLUEPRINT_CODEC` (or `<= 200 KB` GZIP chunks above `30,000` blocks) to clients on world join, blueprint creation, or blueprint deletion.
6. **`SyncProtectedStoragePayload` & `SyncOrganizeStatusPayload`**: Synchronizes 3-mode storage access, item deposit filters, `Drain` states (`ProtectedStorageManager`), and live `[ ✦ Organize ]` / `[ ⏹ Stop Org ]` execution status (`StorageOrganizeManager`) to clients for HUDs, holograms, and `BarrierOverviewModalScreen`.

---

## 12. Survival vs. Creative Mode Economy & Mechanics

The commander's active game mode dynamically dictates minion logistics, resource consumption, and world interaction across building, mining, recruitment, and maintenance:

| Subsystem                           | Survival Mode (`/gamemode survival`)                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                             | Creative Mode (`/gamemode creative`)                                                                                                                                                                                                                                                                                                                                                                                                                                                          |
| :---------------------------------- | :----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | :-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Structure Building (`BUILD`)**    | **Autonomous Logistics, Harvesting & Procurement**: Builders consume carried blocks, scavenge nearby chests across the `128×64` village storage radius, transfer blocks via peer-to-peer beams from allies within 24m, autonomously quarry natural stone/deepslate, and harvest timber via bone-meal agro-forestry. When mob resources (wool, bones, slime, leather, etc.) are needed, builders commission nearby Warriors on tactical hunting contracts with automatic material synthesis. They self-craft replacement tools, collect deconstruction drops directly into inventory, and deposit 100% of excess materials into nearby or autonomous chests upon completion, leaving zero dropped items. (Only pauses with alert if non-harvestable materials are missing). | **Zero-Cost Free Placement & Zero-Drop Guarantee**: Builders place blocks freely and continuously without consuming items or requiring container inventories. Unneeded blocks are discarded directly from inventory slots (`inv.setStack(slot, ItemStack.EMPTY)`). Multi-part blocks (tall grass, flowers, beds, doors) are cleanly pre-cleared with zero dropped items, and post-session sweeps purge stray item entities within the bounding box, leaving zero dropped items on the ground. |
| **Area Mining (`MINE`)**            | **Direct Backpack Collection & Chest Logistics**: Excavated blocks are gathered directly into the builder's inventory (`drop = false`) instead of scattering onto the ground. When backpacks fill or sessions finish, builders offload into nearby containers or craft and deploy autonomous chests, gathering any loose ground items into storage. Items only drop on the ground as an absolute fallback if no chests exist and no wood is available.                                                                                                                                                                                                                                                                                           | **Zero-Drop Demolition**: Blocks are cleared without entity drops or chests, preventing world and inventory clutter during large excavations.                                                                                                                                                                                                                                                                                                                                                 |
| **Minion Taming**                   | Consumes **1 Gold Ingot** from player hand when binding an untamed minion.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       | Tames the minion instantly **without consuming** the held Gold Ingot.                                                                                                                                                                                                                                                                                                                                                                                                                         |
| **Feeding & Healing**               | Consumes **1 food or gold item** per healing interaction from the player's hand.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                 | Restores health to full **without consuming** held food or gold items.                                                                                                                                                                                                                                                                                                                                                                                                                        |
| **Spawn Egg Usage**                 | Consumes **1 spawn egg** per mob spawned from the item stack.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                    | Spawns minions infinitely **without depleting** the held spawn egg stack.                                                                                                                                                                                                                                                                                                                                                                                                                     |
| **Scepter Recruitment (`RECRUIT`)** | Transfigures target wild or enemy mobs into loyal minion thralls.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                | Transfigures target wild or enemy mobs into loyal minion thralls.                                                                                                                                                                                                                                                                                                                                                                                                                             |
| **Universal Arcane Traversal**      | **100% Zero-Footprint Arcane Levitation**: All minion roles (Warriors, Sentinels, Builders) traverse chasms, scale cliffs, and descend structures using zero-footprint 3D flight with zero ephemeral block generation.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                           | **100% Zero-Footprint Arcane Levitation**: Zero ephemeral blocks generated; fluid 3D flight and obstacle vaulting across all roles.                                                                                                                                                                                                                                                                                                                                                           |
| **Arcane Build Flight**             | **Free 3D Survival Build Flight**: Unconstrained 3D vanilla flight mobility with Space (ascend), Shift (descend), and WASD. Water Flight Cancellation Safeguard automatically revokes flight, reverts mode to `FOLLOW`, and cancels construction if entering water.                                                                                                                                                                                                                                                                                                                                                                                                                                                                              | **Creative Flight & Scepter Sync**: Full creative flight with high-altitude aerial placement (96m crosshair reach) and water cancellation safeguard.                                                                                                                                                                                                                                                                                                                                          |

---

## 13. Builder Minion Stability, Anti-Oscillation & Placement Idempotency

### Two-Step Stage Debouncing, Cooldown Protection & Placement Idempotency

- **Multi-Layer Stage & Placement Debounce**: A post-stage button-release gate (`ClientStagedBlueprintTracker.isAwaitingReleaseAfterStage()`) paired with short/standard `CommandScepterItem` cooldowns (`4` ticks on Stage #1, `10` ticks on Confirm #2) keeps clicks cleanly separated across the entire command pipeline:
  - **Client-Side**: `ExampleModClient.UseBlockCallback` & `UseItemCallback` verify `!isCoolingDown()` and `isAwaitingReleaseAfterStage()` before staging or dispatching `AnchorConstructionPayload(..., exactAnchor = true)`.
  - **Networking Gate**: `ModNetworking.handleAnchorConstruction` rejects packets if the commander's scepter is on cooldown, exceeds `128.0D` distance, or lies outside `[world.getBottomY(), world.getTopY())`.
  - **Server-Side Execution**: `CommandScepterItem.executeBuildPlacement` and `executeMinePlacement` verify `!isCoolingDown()` and stamp a 10-tick cooldown upon activation; non-sneaking server `UseBlockCallback` consumes close-range block clicks in `BUILD -> BLUEPRINT` so chests/doors never open accidentally.
- **Mouse Release Action Isolation**: Quick-tap release (`onStoppedUsing`) never cycles blueprints and never triggers `executeBuildPlacement` or `executeMinePlacement`, eliminating secondary placement or unintended catalog shifts on mouse release.
- **Construction Session Deduplication**: `ConstructionManager.startSession` scans existing active sessions owned by the player, automatically canceling and removing any session sharing the same anchor or intersecting the new structure's bounding box.

### Builder Anti-Oscillation & Positive Elevation Kinematics

- **Positive Target Elevation (`targetY = targetPos.getY() + 0.05D`)**:
  - Previously, `targetY` was calculated as `targetPos.getY() - 0.2D`, which placed the minion's target hovering coordinates $0.2\text{m}$ inside the solid floor or roof block beneath the target. The minion set downward velocity into the block, Minecraft's entity collision pushed it back up, and the AI pushed it back down, causing violent vertical oscillation ("sinking into the building and popping back up").
  - `findOptimalHoverStation` now anchors at `targetPos.getY() + 0.05D` and inspects solid blocks beneath candidate positions to ensure feet hover safely at `Math.max(targetY, candPos.getY() + 0.05D)`.
- **Upward-Biased Block Nudging (`nudgeMinionAwayFromTargetBlock`)**:
  - When placing blocks that intersect the minion's bounding box (e.g. roof tiles or floor blocks), the escape vector search prioritizes `Direction.UP`.
  - The minion steps safely onto the newly placed surface at `targetPos.getY() + 1.0D`.
  - Lateral fallback pushes now guarantee `safeY = Math.max(minion.getY(), targetPos.getY() + 1.0D)`, preventing builders from sinking into newly constructed surfaces.

### Builder Motion Continuity & Stall Tracking

- **Physical Collision Stall Detection**:
  - Previously, `stallCollisionTicks` incremented unconditionally whenever `hasCeilingObstruction && delta.y > 0.0D`. Any building with an upper floor or roof triggered 12 stall ticks within 0.6 seconds, dropping levitating minions to the ground and causing repeated stuttering and freezing.
  - Stall tracking now requires active physical collision (`horizontalCollision` or upward `verticalCollision`) combined with negligible velocity ($\|\mathbf{v}\|^2 < 0.005\text{D}$).
- **Headroom-Aware Line-of-Sight Fallback**:
  - Builders are no longer blocked from engaging levitation simply because an upper ceiling block exists overhead. If unobstructed line-of-sight to an optimal hover station exists and overhead velocity clamping prevents ramming, minions smoothly engage levitation to place ceilings, second-story walls, and roofs without pausing.
- **Distance-Dampened Station Velocity (Anti-Overshoot)**:
  - In `MinionBuildGoal`, hover velocity is dynamically calculated as $\text{speed} = \min(0.35\text{D}, \max(0.08\text{D}, \text{distToHover} \times 0.5\text{D}))$.
  - When within $0.35\text{m}$ of the hover station or within reach of the target block, velocity halts immediately to $(0, 0, 0)$, completely eliminating sub-block overshoot oscillations and perpetual purple portal particle trails under hovering builders.
- **Non-Structural Interior Furniture & Detail Isolation (`ConstructionSession.isBuildTaskReady`)**:
  - Detail and furniture blocks (`isNonStructuralDetail`: `BlockJoiningHelper.isSupportDependentDetailBlock` — levers, buttons, pressure plates, torches, redstone wire/gates, rails, carpets, signs, banners, ladders, lanterns, bells, vines, amethyst clusters, dripstone, plants — alongside Anvils, Grindstones, Smithing Tables, Furnaces, Blast Furnaces, Smokers, Chests, Barrels, Beds, Brewing Stands, Cauldrons, Campfires) are exempted from gating upper structural layers. If a lower-layer interior workstation or ceiling attachment awaits placement or its upper roof first, builders smoothly proceed with upper walls and roofs instead of deadlocking.
- **Autonomous Workstation Synthesis (`MinionHarvestingHelper`)**:
  - Builders autonomously craft specialized workstations (Smithing Tables, Grindstones, Blast Furnaces, Smokers, Anvils, Lanterns, Chests) from harvested ingots, cobblestone, and timber.
- **Doorway Navigation (`MobNavigation`)**:
  - Minions configure `mobNav.setCanPathThroughDoors(true)` and `setCanEnterOpenDoors(true)` alongside `LongDoorInteractGoal`, enabling them to route through and operate doors to access interior workstation locations.
- **Intelligent Indoor/Outdoor Structure Egress & Doorway Traversal (`findStructureExitWaypoint`, `autoOpenNearbyDoors`)**:
  - **Player-Like Navigation Behavior**: Eliminates the issue where builder minions get stuck inside completed rooms staring up at the ceiling when a roof block needs placement:
    - _Indoor-to-Outdoor Transition_: When an indoor minion has no line-of-sight to an exterior/roof hover station and cannot pathfind directly on foot, it automatically locates the nearest exterior exit doorway or open-sky perimeter waypoint (`findStructureExitWaypoint`). It walks out the door on the ground, automatically opens closed doors in its path (`autoOpenNearbyDoors`), and immediately engages Arcane Levitation to fly up to the roof station as soon as it reaches the open air.
    - _Outdoor-to-Indoor Transition_: When hovering in the air or on the roof and assigned an interior task (furniture, bed, workstation), the minion smoothly glides down outside to the entrance doorstep, disengages levitation, and walks through the doorway into the room.
    - _Emergency Arcane Phase Egress_: If a minion becomes trapped inside a completely sealed room with no doors or openings for 35+ ticks, it executes an Arcane Phase teleport to the outside ground with portal particles and teleport sound, guaranteeing minions are never permanently entombed.

### Resource Deficiency Visuals & Audio De-Spam (`MinionBuildGoal.handleResourceDeficiency`, `MissingResourceHudRenderer`)

- **Elimination of Repetitive Villager & Action-Bar Spam**: Completely removed `SoundEvents.ENTITY_VILLAGER_NO` and the action-bar `"Minion needs X..."` text alert from `handleResourceDeficiency`, replacing them with in-world visual highlighting scoped exclusively to the deficient placed blueprint (`SyncConstructionMissingPayload`).
- **Pulsing Crimson/Amber 3D Wireframe Highlight**: Unplaced cells in an active placed Survival blueprint (`BUILD -> BLUEPRINT` and `BUILD -> AREA`) whose materials workers ran short of shift from cyan/blue to a soft pulsing red/amber wireframe (visible even if normal active grid lines are toggled off via `Cmd/Ctrl+G`), and revert automatically the instant blocks are placed or restocked.
- **Tiny Top-Left Targeted Look-At HUD Card (`MissingResourceHudRenderer`)**: Aiming the crosshair directly at any pulsing red missing cell (up to `96` blocks away, respecting solid wall occlusion) reveals a compact top-left card displaying only that exact block's item icon, display name, exact remaining missing count (`×N missing`), and blueprint name—vanishing immediately when looking away.
- **Global Dispenser Fail Audio Throttling**: Softened `SoundEvents.BLOCK_DISPENSER_FAIL` volume to `0.5F` and throttled audio to play at most once every 5 seconds (100 ticks) across the entire village (`DEFICIENCY_SOUND_COOLDOWN_TICKS = 100L`).

---

## 14. Multi-Modal Blueprint Rotation & Arcane Build Flight Altitude Controls

### Intuitive Ways to Rotate Blueprints

- **Dedicated `R` Key Rotation**:
  - When holding the Command Scepter in **`BUILD`** mode, pressing **`R`** rotates the blueprint 90° clockwise (0° → 90° → 180° → 270° → 0°).
  - Emits note block chime audio feedback with pitch scaling per quadrant, action bar confirmation text (`🏗 Rotation: 90° (CLOCKWISE_90)`), and immediate server C2S packet synchronization (`UpdateScepterPayload`).
  - In all other command modes (`FOLLOW`, `STAY`, `MINE`, `RECRUIT`, `DESIGN`, `PATHWAY`), `R` continues to trigger Panic Retreat / Regroup.
- **Interactive Command Hub GUI Button (`[ ↻ Rotate: 90° ]`)**:
  - Inside the Command Hub screen (**`V`** or **`Shift + Right-Click`**), when in `BUILD` mode, a dedicated **`[ ↻ Rotate: X° (Direction) ]`** button appears in the mode footer box.
  - Clicking cycles the rotation orientation with audio feedback and syncs the held scepter before placement.
- **Protected Left-Click (Standard Hit / Break)**:
  - Left-clicking (with or without `Shift`) while in **`BUILD`** mode performs standard entity attacks (survival) or block breaks (creative). Ground hitting or punching never rotates blueprints, ensuring you never accidentally alter your structure's orientation while interacting with the world.

### Arcane Build Flight Space / Shift Altitude Control

- **Smooth Elevation Adjustment in Flight**:
  - In `BUILD` mode, Arcane Build Flight automatically elevates the player to the blueprint's build height.
  - Holding **`Space`** (Jump Key) smoothly ascends upward (safely clamped below any overhead ceilings via vertical raycasts).
  - Holding **`Shift`** (Sneak Key) smoothly descends downward toward the ground ($Y_{\text{ground}} + 1.5\text{m}$).
  - Releasing either key locks the hovering altitude at the current height with zero fall damage and full horizontal WASD panning.
- **Physical Sneak Key Compatibility**:
  - Vanilla Minecraft disables sneaking pose while flying. All command scepter checks now query `options.sneakKey.isPressed()`, ensuring that sneaking actions (such as opening the Command Hub GUI via Sneak + Right-Click) work flawlessly while airborne.

---

## 15. Builder Block Phasing, Post-Construction Structure Egress & Guaranteed Perimeter Flank Spread

### Builder Block Phasing (`noClip = true`) & Zero Drift

- **Phase-Through Physics**: Builder minions can pass through blocks (`this.noClip = true`, `setNoGravity(true)`) strictly and only while actively constructing (`activelyBuilding = true`) or evacuating a structure post-completion (`exitingBuilding = true`). Non-builder roles (Warriors, Sentinels) never receive `noClip`, preserving solid combat physics.
- **Client-Server Synchronization**: Phasing status is synchronized to the client via `PHASING_BLOCKS` tracked data, guaranteeing zero client-side rubberbanding or visual stutter.
- **Mutual Shoving Suppression**: While phasing, builders ignore entity shoving and collision physics (`pushAwayFrom`, `isPushable`), ensuring they fly smoothly in 3D without interference from allies.
- **Direct 3D Navigation**: Phasing builders fly directly through floors, walls, and ceilings straight to their target hover stations, bypassing intermediate ceilings and doorway navigation drift.

### Post-Construction Structure Egress Engine (`startEgressFromStructure`)

- **Safe Exterior Evacuation**: Builders never lose their block-phasing ability while still inside a structure. When construction finishes (or if a session is cancelled), `startEgressFromStructure` triggers. The builder remains in 3D levitation with `noClip = true` until it has physically moved outside the structure bounding box and reached clear ground with unobstructed headroom. Only then does `finishBuildingEgress` restore normal collision physics (`noClip = false`), gravity, and ground footing.

### Guaranteed 360° Perimeter Flank Spread (All Squad Channels)

- **Continuous Outer Perimeter Ring**: Rather than clustering at the front entrance doorway, perimeter stations are calculated along a continuous closed ring encircling all four flanks of the structure: South (Front), East flank, North (Back), and West flank.
- **Guaranteed Flank Stationing**: For $N$ builder minions, stations are distributed uniformly at angular intervals of $360^\circ / N$ along this ring with deduplicated coordinates. Minions are directly teleported (`minion.requestTeleport(wx, waypoint.getY(), wz)`) to their assigned perimeter stations upon build completion, ensuring minions surround the finished building regardless of their assigned squad channels.
- **Free Roaming Release Posture**: Upon arriving at their perimeter stations, minions safely exit the structure, clear levitation on landing, and are released to roam freely on foot (`setSitting(false)`, `setGuardAnchorPos(null)`, `isSelected(false)`) with golden beacon beams (`END_ROD` + `GLOW`) and chime audio (`BLOCK_AMETHYST_BLOCK_CHIME`), naturally wandering the surrounding area (`WanderAroundFarGoal`).
- **Autonomous Mobilization**: When a new blueprint is anchored within 112–128 blocks horizontally and vertically, roaming or stationed builders automatically mobilize (`setSitting(false)`, `setGuardAnchorPos(null)`) and start constructing immediately without requiring manual re-selection, providing comprehensive coverage for mega structures.

### Anti-Suffocation, Anti-Entombment & Safe Evacuation Subsystem (`MinionEntity`, `ConstructionManager`)

- **Strict Safe Standing Verification (`MinionEntity.isSafeStandingPosition`)**:
  - Evaluates both foot and head blocks, requiring an empty collision shape and non-suffocating space (zero solid blocks, zero lava, zero powder snow).
  - Validates the floor beneath the feet: requires a sturdy, solid, or scaffolding block while strictly rejecting hazardous blocks (fire, lava, magma blocks, campfires, cacti, sweet berry bushes).
- **Dynamic Full-Column & Underground-Bounded Scanning (`findSafePerimeterGround` & `resolvePerimeterScanCeilingY`)**:
  - Scans from the surface heightmap (`MOTION_BLOCKING_NO_LEAVES`) when columns are open to the sky, while clamping underground / solid-cover columns via `MinionEntity.isPositionUnderground` to local altitude (`pos.getY() + 8`) so minions finishing an underground or overhang-covered build never warp up onto the terrain surface above.
- **Continuous In-Wall Auto-Unstuck Safeguard (`MinionEntity.unstuckIfInSolidWall`)**:
  - Embedded directly into `MinionEntity.tick()`, `finishBuildingEgress()`, and `MinionBuildGoal.tick()`.
  - If a minion's foot or head collision box ever overlaps solid blocks while not phasing (due to block placement, entity pushing, or falling gravel), the server immediately executes an emergency extraction:
    - Finds the nearest safe standing space using expanding radial and vertical search (`findNearestSafeStandingPosition`).
    - Teleports the minion cleanly to open air with purple ender portal particles and chime audio cues.
- **Surface Quarry vs. Subterranean Excavation & Underground Build Evacuation**:
  - In `ConstructionManager.completeSession()`, both mining (`isSurfaceQuarry`) and construction (`isUndergroundBuildSite`) sessions distinguish between open-sky sites and subterranean rooms:
    - **Surface Quarries & Surface Builds**: Evacuates minions onto safe open-sky perimeter ground around the pit or building.
    - **Subterranean Excavations (`!isSurfaceQuarry`) & Sealed Underground Builds (`isUndergroundBuild`)**: Keep perimeter scans underground and fall back cleanly onto open interior cavern/room floors (`collectInteriorFloorWaypoints` / `findStructureExitWaypoint` enclosed fallback / `findExteriorExitPosition`) instead of forcing open-sky roofs or warping minions into surrounding stone rock.
  - `MinionBuildGoal.tickApproachConstructionSite` also detects surface-above-cave vertical stalls when commuting to subterranean jobs (`approachStallTicks`), shifting cleanly between ground cave entry and short-range phase entry rather than pressing down endlessly into surface ground.

---

## 16. Free Survival Build & Mining Flight & Aquatic Safeguards

### Unconstrained 3D Survival Flight (`BuildFlightManager`, `CommandScepterItem`)

- **Vanilla Flight Mechanics Across BUILD & MINE Modes**: Holding the Command Scepter in either `BUILD` or `MINE` mode grants the player true physical flight in Survival mode matching Creative flight freedom:
  - **Space (Jump)**: Ascend smoothly without altitude caps.
  - **Shift (Sneak)**: Descend smoothly toward the ground.
  - **WASD**: Complete, unconstrained horizontal navigation.
- **Dedicated HUD Mode Overlays**:
  - `BUILD` mode displays `§b✦ Arcane Build Flight Active` in the action bar.
  - `MINE` mode displays `§6✦ Quarry Aerial Surveyor` in the action bar, providing instant tactical aerial perspective when staging quarries, measuring surface boundaries, or surveying excavation pits.
- **Elimination of Velocity Clamping**: Rigid hover altitude locking and vertical velocity zeroing have been eliminated, allowing the commander to survey, position, and inspect blueprints and quarry volumes at any angle or altitude.
- **Graceful Descent & Zero Fall Damage**: Switching scepter modes, stowing the scepter, or touching down gently restores normal ground physics with complete fall damage immunity enforced server-side (`ACTIVE_SERVER_BUILD_FLIERS`).

### Unrestricted Aquatic & Marine Flight, Underwater Construction & Minion Breathing (`CommandScepterItem`, `BuildFlightManager`, `MinionEntity`, `MinionBuildGoal`)

- **Unrestricted Aquatic & Oceanic Flight**:
  - `CommandScepterItem.isPlayerOverWater` returns `false` unconditionally, completely lifting former 5-block water depth restrictions.
  - Commanders in `BUILD` mode can fly freely across oceans, deep lakes, rivers, moats, and water bodies of any depth without cancellation.
  - Enables effortless surveying, planning, and multi-minion construction of maritime bridges, harbors, lighthouses, docks, and submerged ocean bases.
- **Underwater Survey & Submerged Construction**:
  - Commanders can descend directly beneath the water surface while in `BUILD` mode to inspect foundations and stage aquatic blueprints without flight revocation or mode dropping.
- **Minion Underwater Construction & Breathing Protection**:
  - `MinionEntity.SwimGoal` dynamically yields while actively building or levitating so minions do not float uncontrollably to the water surface.
  - Builder minions working submerged have their air supply continually replenished (`setAir(getMaxAir())`), granting complete immunity to drowning during aquatic construction.
  - `MinionBuildGoal` hover station calculations recognize water fluid blocks as valid operational airspace for builder stations.
  - Autonomous water scooping, bucket clearance, and solid block displacement ensure structures are built cleanly in and around water.

---

## 17. Visual Pathway Patrol System & Minion Escort Hierarchy

### Autonomous Waypoint Patrol Engine (`MinionPatrolGoal`, `PatrolRouteManager`, `PatrolRoute`)

- **Single Initial Default Pathway (Zero Auto-Creation Invariant)**:
  - By default, commanders are initialized with exactly **one** default pathway route: **Route 1 (🟡 Gold `#FFD700`)**.
  - **Zero Auto-Creation**: The mod strictly eliminates auto-created pathways. Querying unassigned route IDs via Scepter cycling, minion badges, client trackers, or opening creation modals **never** auto-populates phantom routes in memory or world saves. Commanders must explicitly create additional routes on their own via the **`[ + Add New Route ]`** button in the Command Hub GUI.
  - If a player holds a route ID that no longer exists, right-clicking in the world gracefully falls back to their first valid existing route rather than spawning phantom channels.
- **Newest-First Route Ordering Architecture**:
  - Newly created routes are automatically placed **first in order** (at index 0 / Slide 1 Slot 1) across the server (`PatrolRouteManager`), world persistence (`PatrolRoutePersistentState`), and client UI (`ClientPatrolRouteTracker`, `CommandScepterScreen`).
  - Both server-side route storage and persistent NBT serialization employ `LinkedHashMap` data structures to ensure newly added routes are prepended to the head of the collection, matching the newest-first ergonomics established by the Custom Blueprint Catalog.
  - Existing route edits (renaming, recoloring, changing patrol mode, or adding/removing waypoints) update in-place without altering the route's established relative position in the dashboard.
  - Command Scepter route cycling (`Right-Click Air` in `PATHWAY` mode) traverses strictly through existing routes according to their visual dashboard order (newest-first).
- **Dynamic Custom Hex Colors & Route Channels**: Supports customizable dynamic patrol routes with arbitrary 24-bit hex colors (`#FFD700`, `#00E5FF`, `#00FF66`, `#B300FF`, `#FF2244`, or custom hex codes parsed via `PatrolRoute.parseHexColor`). Opening or selecting `PATHWAY` mode in the Command Hub GUI explicitly defaults the active route dashboard to **Route 1 (🟡 Gold `#FFD700`)** and synchronizes with the held scepter:
  - **Route 1**: 🟡 **Gold / Amber** (`0xFFD700`) — Citadel gates & primary courtyard (Initial Default Route).
  - **Additional Channels & Swatches**: 🔵 Azure (`0x00E5FF`), 🟢 Emerald (`0x00FF66`), 🟣 Arcane Purple (`0xB300FF`), 🔴 Crimson (`0xFF2244`), and custom hex codes created on demand.
  - **Custom Routes**: Players can create, rename, recolor, and delete custom routes on the fly.
- **Dedicated Route Edit Modal Screen (`PatrolRouteEditModalScreen`)**:
  - Accessible directly by clicking the **`Edit`** button on any patrol route card in the Command Hub GUI.
  - Includes a text input field for route naming, a live color swatch preview square, a custom hex color code text input (`#RRGGBB` / `0xRRGGBB`), and 8 quick-select preset color palette swatch buttons (`#FFD700` Gold, `#00E5FF` Cyan, `#00FF66` Emerald, `#B300FF` Purple, `#FF2244` Crimson, `#FF8800` Blaze Orange, `#3366FF` Royal Blue, `#FF3399` Hot Pink) rendering their vibrant swatch colors with active selection highlight borders.
  - Modal action buttons: **`[ ✔ Save Route ]`**, **`[ ✖ Delete Route ]`**, and **`[ Cancel ]`**.
  - Deleting a route safely detaches all patrolling minions assigned to that route (`setPatrolRouteId(-1)`), sets them into a stationed holding position (`setSitting(true)`), and cleanses persistent world state.
- **Paginated Pathway Dashboard in Command Hub (`CommandScepterScreen`)**:
  - Features paginated route management (`PATHWAY_PAGE_SIZE = 4`) with **`[ ◀ Prev ]`** and **`[ Next ▶ ]`** navigation buttons and **`[ + Add New Route ]`** creation.
  - Per-route control row: **Select / Unselect Route** (clicking the active row toggles it unselected), **Mode Toggle** (`Loop` vs `Ping`), **Edit** (opens configuration modal), **Clear** (empties waypoints), and **Del** (deletes custom route).
  - Footer controls inside the `240px` workspace: **`◀`** / **`▶`** paging, **`+ Add New Route`**, **`🔍 Search`** (opens unblurred **`PatrolRouteSearchModalScreen`** to filter routes by name, `#hex` color, route ID/number, or `Loop` / `Ping-Pong` mode with mouse-wheel paging, `Select` / `Unselect`, and `✎` Edit), and **`None`** (explicitly unselects the active route to `-1` with clear action-bar prompts across assignments, broadcasts, clears, and scepter tooltips).
- **In-World 3D Holographic Wireframes, Drafting, Relocation & Option A Splicing (`PathwayHologramRenderer`, `ClientPatrolRouteTracker`, `PathwayConfirmModalScreen`)**:
  - **Barrier Workflow Parity (Option A)**: `PATHWAY` mode shares the same tactile spatial interaction model as `BUILD -> BARRIER`:
    - **Left-Click** drafts numbered waypoints (`[ 1 ]`, `[ 2 ]`, `[ 3 ]`...) with a live ghost laser tether to your crosshair and emerald snap-to-close beacon on Point 1.
    - **Close & Confirm (`Right-Click` Ground/Air with ≥ 2 drafts, or Left-Click Point 1)**: Opens `PathwayConfirmModalScreen` to set the **Route Name**, **Hex Color / 8 Preset Swatches**, and **`PING_PONG` (default)** vs **`LOOP`**, plus **`✦ Create` / `✦ Seal`**, `✕ Cancel`, or `⌫ Remove` via `SealPatrolRoutePayload`. Existing routes with waypoints are **never overwritten** (users delete first to replace, or splice in-world to extend); empty routes created from **`+ Add New Route`** are populated cleanly. Overlapping draft waypoints display an explicit warning instead of failing silently.
    - **All Roles Supported (Including Builders)**: **Warriors**, **Sentinels**, **Auto**, and **Builders** can all be attached to Pathway patrol routes. Idle Builders patrol peacefully (remaining excluded from combat breach alarms), immediately yield to priority-`3` building, mining, and **`[ ✦ Organize ]`** tasks (`MinionPatrolGoal` runs at priority `4` and yields on `isActivelyBuilding()` / `isActivelyOrganizing()` / `isMinionEngagedInConstruction()`), and automatically resume patrolling at the nearest waypoint when finished.
    - **In-Place Node Relocation (`MOVE_NODE`)**: While idle, **Left-Click** any existing waypoint box (via block click or direct 3D floating marker raycast) to pick it up with live stretched preview wireframe and red original-position marker, then **Left-Click** a destination block to relocate it in-place preserving sequence order (`Esc` or Right-Click cancels cleanly without opening the pause screen).
    - **Two-Anchor Seam Splicing**: Drawing new waypoints and **Left-Clicking** two anchor waypoints on an existing route merges/replaces the shorter segment between anchors seamlessly (`ClientBarrierTracker.computeOptionASplice`).
    - **Single-Node Removal & Draft Reset**: **Right-Click** any draft or confirmed waypoint box/marker removes that single waypoint (auto-detaching minions if the route empties), **`Cmd/Ctrl + Left-Click`** resets unsealed drafts, **`Right-Click Minion`** still assigns/unassigns minions to the active route, idle **`Right-Click Air`** cycles routes, and **`Shift + Hold Right-Click`** sweeps a 90° forward sector! While customizing a route in-game (drafting, moving a node, or inside a Pathway modal), the **90° Cone Sweep** is completely disabled on both client and server (`SetPathwayCustomizingPayload`) so minions can never be accidentally selected or rallied.
  - **Selective Scepter Illumination**: Outlines, draft previews, hover highlights, and trajectory lines render exclusively while holding the Command Scepter in **`PATHWAY`** mode (plus a cyan top-right `BuildModeControlsHudRenderer` controls card).
  - **World Save Persistence (`PatrolRoutePersistentState` & `PatrolRouteManager`)**:
    - **Native NBT World Storage with Newest-First Fidelity**: All player route definitions, newest-first dashboard ordering (`LinkedHashMap`), and waypoints are stored in native world save data (`data/minion_patrol_routes.dat`) and reload seamlessly when joining or reloading a save.
    - **Root Data Unwrap & Multi-Session Resilience**: Deserialization safely unpacks the outer `"data"` compound used by Minecraft's `PersistentStateManager`, ensuring routes are never wiped or lost across game restarts.
    - **Immediate Disk Flushing**: Placing, removing, clearing, or modifying waypoints triggers an immediate `stateManager.save()` flush to disk rather than waiting for server shutdown.
    - **Lifecycle & Join Synchronization**: Guaranteed initialization via `ServerLifecycleEvents.SERVER_STARTED` and `ServerWorldEvents.LOAD` (`.equals(World.OVERWORLD)`), coupled with automatic fail-safe initialization in `syncToPlayer` on connection.
  - **Fail-Safe Route & Stance Guards**:
    - **Empty Route Rejection**: Assigning minions to routes with 0 waypoints via GUI, direct right-click, or Banner of Courage is cleanly rejected with an informative chat alert.
    - **Autonomous Ghost Route Detachment**: If a route is cleared while minions are assigned, `MinionPatrolGoal` automatically self-detaches (`setPatrolRouteId(-1)`), preventing minions from ever freezing in an unpatrollable state.
    - **Stationed Post Precedence**: Stationed minions holding an anchor post or ground ping yield in `MinionPatrolGoal` to ensure they maintain their defensive posts.
    - **Direct Command Precedence**: Toggling stance with an empty hand (following or stationed) immediately clears active patrol routes and escort links.
    - **Circular Escort Prevention**: Self-escort and reciprocal loops (A escorts B while B escorts A) are automatically rejected and broken.
    - **Zero-Overlap Protection & Universal Cross-Channel Removal**: Waypoints are mutually exclusive across all custom routes—a block coordinate can only belong to one route at a time. Right-clicking or punching an existing waypoint from ANY route removes/undoes it from whichever route it belongs to without adding duplicates on top.
  - **Surface Block Type Fidelity**:
    - Waypoints anchor cleanly on **any** surface block type (full solid blocks, slabs, stairs, carpets, fences, walls, glass roofs, leaves, and iron bars).
    - Elevated surface holograms (`y + 0.15D`) and vector laser tethers float cleanly atop the exact surface profile without clipping or appearing buried.
- **Patrol Kinematics & Vigilant Checkpoint Scanning**:
  - **Sequential Order Traversal**: Minions follow each pathway tile placed by players from first placed `[ 1 ]` to last `[ N ]` in sequence.
  - **Smooth Traversal (No Intermediate Stopping)**: Minions smoothly advance from checkpoint to checkpoint without stopping along the trail.
  - **Smart Door & Fence Gate Traversal (`MinionPathNodeMaker`, `MinionEntity`, `MinionBuildGoal`)**: Minions plan paths straight through closed fence gates (`DOOR_WOOD_CLOSED`) and hand-openable doors when returning to routes, chasing mobs, following their commander/leader, or building/mining, keep non-hand-openable doors (such as Iron Doors) locked, and automatically close minion-opened doors and fence gates behind them once clear of allies and players.
  - **End-Only Sentry Linger**: Upon reaching the **end** of a pathway (at the final waypoint in `LOOP` mode, or at the terminal endpoints before reversing in `PING_PONG` mode), minions pause for **200–300 ticks (10 to 15 seconds)**, performing periodic head-turn scanning across horizontal angles to detect threats like vigilant perimeter guards. If waypoints are removed or modified while lingering, linger ticks immediately reset to transition smoothly.
  - **Closed Loop vs. Linear Ping-Pong Patrol (`PatrolMode`)**:
    - **`PatrolMode.PING_PONG` _(Default)_**: Traverses forward, and upon reaching the final checkpoint, reverses traversal direction back to the origin ($1 \to 2 \to 3 \to 2 \to 1$), omitting the return line across base territory.
    - **`PatrolMode.LOOP`**: Connects sequential waypoints continuously, cycling from the final checkpoint straight back to point 1 ($1 \to 2 \to 3 \to 1$).
  - **Patrol Breach Alarm & Sentry Mobilization (`MinionPatrolGoal.triggerBreachAlarm`)**:
    - When a patrolling sentry detects hostile targets crossing its route, it activates an emergency sentry breach protocol:
      - Operates completely silently with zero audio sounds (no horn, bell, or chime sounds when breaking from routes).
      - Bursts angry villager particles (`ParticleTypes.ANGRY_VILLAGER`) above the sentry's head.
      - Scans a 16-block radius and alerts nearby idle allied minions, instantly mobilizing them to engage the threat.
  - **Smart Combat & Task Resumption**: If a hostile mob enters detection range, a blueprint is placed nearby, or an ally requires healing, the minion yields patrol duties silently (Warriors fight, Builders construct, Sentinels heal) without any sound effects. Once the combat or task resolves, the minion snaps to the nearest waypoint along its route and resumes the patrol cycle seamlessly. Patrolling minions strictly follow their routes and never return to or follow the commander unless explicitly selected (which cleanly detaches them from their route).
  - **Unconstrained Terrain Scaling & Anti-Stall Ground Navigation**:
    - **Normal Terrain Descents (1–3 Blocks Deep)**: Minions traverse down steps, ledges, and slopes using normal Minecraft gravity without triggering Arcane Levitation or emitting purple portal particles.
    - **Multi-Point Footprint Contact (`hasSolidGroundBeneath`)**: When vaulting or ascending over obstacles > 1 block high (2-block ledges, fences, walls), the minion's entire base footprint (`x ± 0.25, z ± 0.25`) is evaluated, instantly restoring gravity and planting the minion firmly on solid ground as soon as it clears the ledge lip.
    - **Anti-Oscillation Forward Thrust**: Upward clearance maintains level forward propulsion across obstacle crests rather than dragging downward into the block edge.
    - **Watchdog Cooldown Protection**: 15–20 tick cooldown prevents infinite levitation re-trigger loops if forward progress is blocked.

### Minion Escort Hierarchy & Squad Leaders (`MinionFollowLeaderGoal`)

- **Commander Delegation & Bodyguards**: Minions can be assigned to follow and bodyguard other minions instead of the player commander.
- **Method 1: Shift-Punch to Designate Squad Leader (Instant Mass Escort Assignment)**:
  - Select one or more minions using the Command Scepter (individual punch or 90° cone mass sweep, even while in **PATHWAY** mode).
  - With the Command Scepter in hand, **Shift + Left-Click (Shift-Punch)** an owned minion:
    - The punched minion becomes the **Squad Leader**!
    - All selected minions are instantly assigned to escort the punched minion as their designated Squad Leader!
    - **Self-Follow Immunity**: A minion cannot follow itself; if the punched minion was already selected and following the player commander, it remains selected as the point-man squad leader following the commander, while all other selected minions become its bodyguards.
    - **Automatic Deselection & Mutual Exclusivity**: All assigned escort minions are automatically deselected from the player commander (`setSelected(false)`). They strictly follow their squad leader and will never follow the player and the minion simultaneously.
    - **Automatic Detachment Upon Following Master**: Whenever a minion is ordered to follow the player (via normal punch, 90° cone sweep, or empty-hand right-click), any active escort bond is automatically severed (`clearLeader()`), returning it immediately to direct player following.
    - **Goal Conflict Resolution**: `SentinelGuardGoal` and `MinionFormationFollowGoal` strictly yield whenever a minion has an active leader (`hasLeader()`), preventing bodyguards from rubberbanding back to the player's anchor position.
    - **Loud Resonant Chime Feedback**: Plays a loud dual-chime sound effect (`BLOCK_NOTE_BLOCK_CHIME` + `BLOCK_AMETHYST_BLOCK_RESONATE` at 1.8F volume) at the player's position along with a burst of emerald happy villager particles.
  - **Shift + Left-Click (Shift-Punch)** an escort minion with 0 minions selected to dissolve its escort bond directly, returning it to direct player command.
- **Method 2: Tactile Scepter Escort Priming (Single-Target Pairing)**:
  - With 0 minions selected, **Sneak + Left-Click** an owned minion with the Scepter to prime it as an escort (plays amethyst chime).
  - **Right-Click** another owned minion to bind the primed escort to that leader with a happy villager particle burst, loud chime, and automatic player deselection. Reciprocal escort loops are automatically prevented.
  - **Shift + Left-Click** again or right-click the same minion to dissolve the escort bond and return to player following.
- **Escort Arcane Tether Beam (`PathwayHologramRenderer`)**:
  - When holding the Command Scepter, an arcane particle vector beam connects each escort to its squad leader.
  - Features high-energy cyan-to-magenta gradient particles streaming along the tether vector, allowing commanders to visualize intricate command chains in real time.
- **Dynamic Multi-Unit Army Formation Stations (Any Escort Squad Size)**:
  - **No Matter the Squad Size**: Supports any number of escort minions (from 1 up to 20+ units). Rather than clustering or sharing the same offset, every escort unit calculates a distinct, non-overlapping military rank offset around the squad leader using `MinionFormationFollowGoal.resolveRank` and `calculateFormationStation`.
  - **Tactical Formation Offsets**:
    - **Sentinels**: Assume flanking bodyguard ranks on lateral shoulders and outer wings ($\pm 1.35\text{D}$ to $\pm 3.60\text{D}$, $+1.8\text{D}$ forward), staying in optimal range to cast _Aegis of Restoration_ whenever their leader drops below 70% HP.
    - **Warriors**: Advance in straight frontline battle rows ($+4.0\text{D}$ forward, $-2.0\text{D}$ per subsequent rank), actively screening the leader in combat.
    - **Builders**: Trail in the protected rearguard support column ($-2.0\text{D}$ rearward).
  - **Surface Elevation & Heading Hysteresis**: Uses `resolveWalkableY` to anchor stations to valid walking surfaces on hills, stairs, and ledges. Anchors formation yaw relative to the leader to eliminate disorienting station spinning during small rotational adjustments.
  - **Emergency Teleportation**: If an escort is separated from their squad leader by >24 blocks (`distToLeaderSq > 576.0D`), or navigationally stuck for $\ge 40$ ticks while >10 blocks away (or across an underground layer mismatch), they immediately teleport to the leader with ender portal particles and SFX.
- **Dedicated Squad Leader Combat AI & Leash Enforcement**:
  - **Leader Target Sharing & Retaliation**: Escorts defend their squad leader directly: they target whatever strikes their leader (`TrackLeaderAttackerGoal`) and engage whichever enemy their leader attacks (`AttackWithLeaderGoal`), ignoring distant commander skirmishes.
  - **16-Block Combat Leash Override**: If an enemy lures an escort >16 blocks away from the squad leader (`COMBAT_LEASH_OVERRIDE_SQ = 256.0D`), combat aggro is instantly broken and the escort sprints back to formation.
  - **Post-Combat Return to Leader**: After clearing combat encounters, escorts sprint directly back to their squad leader (`returnToOwnerPostCombat`), never running to the commander.
  - **Wander AI Suppression**: `WanderAroundFarGoal` and stationary waypoint holding (`WaypointHoldGoal`) are strictly suppressed while a minion has an active squad leader.
- **Squad Patrol Synergy**:
  - Assigning a **Squad Leader** to a patrol route causes all follower bodyguards to march together along the route in full military escort formation, coordinating attacks and defense as a unified fireteam!

### Overhead Badge Status Indicators (`MinionOverheadBadgeFeatureRenderer`)

Minions project dynamic billboarding badges hovering above their nameplates:

- **Route Channel Badge**: Displays `[ 🟡 Route 1 ]`, `[ 🔵 Route 2 ]`, etc., tinted to the exact hex color of the assigned channel (only rendered when the assigned route contains active waypoints).
- **Escort Badge**: Displays `[ 🛡 Escort ]` when bound as a dedicated follower to another squad leader.
- **Auto Role Badge**: Displays `[ ⚙ AUTO: <Role> ]` in yellow, dynamically reflecting the autonomous agent's currently adapted role.

---

## 18. Autonomous Agent System (`MinionRole.AUTO` Dynamic Evaluation)

### Default Archetype & Dynamic Role Morphing Engine (`evaluateAutoRole`)

- **Default Role on Creation & Recruitment**: All minions dynamically spawned, summoned via egg/command, or recruited into thrall service via the Command Scepter (`RECRUIT` mode) now default to **`MinionRole.AUTO`** (`id = 3`, icon `⚙`, color `§e`).
- **Autonomous Tactical Adaptation**: Minions configured in Auto mode act as intelligent autonomous agents, dynamically evaluating their tactical environment every 5 ticks (0.25 seconds)—as well as every 5 ticks while actively constructing/mining in `MinionBuildGoal` and immediately upon taking damage on the server—adapting into the archetype best suited for current conditions:

1. **Strict Combat Phase (Priority 1 -> Warrior)**:
   - Evaluates active combat targets (`getTarget()`), recent valid attackers (`getAttacker()`, `<= 40` ticks), commander attackers (`owner.getAttacker()`, `<= 60` ticks), engageable scepter assault targets (`hasAssaultTargets()`), or line-of-sight visible hostile monsters/rivals within a 16-block spherical radius — honoring each minion's `MinionCombatPolicy` (`PASSIVE` suppresses combat overrides; `DEFENSIVE` suppresses proactive ambient sweeps and assault queues) and per-minion `CUSTOM` target filters (`isEntityTypeAllowedByPolicy`).
   - **Combat Stays Strictly Warrior**: `AUTO` reserves `WARRIOR` strictly for active combat/threats and remains in **`WARRIOR`** continuously until all active/visible threats are cleared (even if hurt `< 70%` HP or interrupted mid-heal/mid-build). If new combat starts while healing in `SENTINEL`, it immediately stops channeling Aegis and switches back to `WARRIOR`. Unseen cave mobs or targets sealed behind walls never stall `AUTO` minions (`MinionActiveTargetGoal` requires direct line of sight and drops targets unseen for `> 60` ticks for all non-dedicated Sentinels).
   - **Unreachable Melee Safeguard & 4-Block Re-Engagement**: If a melee-only minion makes no closing progress for 5 seconds (`100` ticks) against a target (mob or rival player on a pillar, cliff, or across water), it temporarily ignores that specific target for 10 seconds (`200` ticks, tracked per-target), immediately chains to the next reachable target in its `assaultTargets` queue via `acquireNextAssaultTarget()`, or clears into `SENTINEL` recovery/`BUILDER` under `AUTO`. Ignored targets automatically re-engage early if they come within 4 blocks at reachable elevation (`<= 1.75` vertical blocks) or melee reach, and ranged weapon wielders are exempt.
   - If an `AUTO` minion was actively constructing or mining when danger strikes, `MinionBuildGoal.shouldContinue()` and `MinionBuildGoal.tick()` detect the role shift immediately, stopping the build goal, releasing the task lease back to the session with zero progress loss, restoring weapons, and landing safely from Arcane Levitation to eliminate the threat.
2. **Medical Recovery Phase `< 70%` HP (Priority 2 -> Sentinel)**:
   - Once all threats are cleared, checks if the minion itself (`< 70%` max HP), an ongoing heal channel (`isContinuingHealChannel()`), or any eligible recipient via `SentinelHealAllyGoal.findMostWoundedAlly()` within **10 blocks (`HEAL_RANGE_SQ = 100.0D`)** (commander player priority, same-owner minions, non-hostile Iron Golems, non-targeted allied players, and Villagers) is below **70% max HP**.
   - While anyone within `10m` (or the minion itself) remains below `70%` HP, the `AUTO` minion switches into **`SENTINEL`** (equipping shield/melee) and **remains `SENTINEL` continuously across `6s` Aegis cooldowns**—channeling _Aegis of Restoration_ (`+6.0` HP + Regen II for `5s`) alongside passive out-of-combat regeneration (`1.0` HP/s after `2s`) until everyone reaches `>= 70%` HP, without consuming backpack food. Both roaming (`MinionPatrolGoal`), guard (`SentinelGuardGoal`), post-combat owner return navigation, and stationed (`STAY` / `isSitting()`) units channel cleanly in place (`isReadyOrChannelingMedicHeal()` pauses `SitGoal` solely while actively channeling/ready to heal while keeping sitting melee/wander locked).
   - **Heal Before Blueprints**: If a blueprint or mining job is placed while the minion or anyone within `10m` is still `< 70%` HP in `SENTINEL`, recovery completes to `>= 70%` HP first before transitioning to `BUILDER`.
3. **Civil Engineering & Blueprint Logistics (Priority 3 -> Builder)**:
   - Once threats are cleared AND the minion plus all eligible allies within `10m` are `>= 70%` HP, the minion inspects active construction or mining/dismantle sessions belonging to the commander within 128 blocks (`112` blocks if sitting) via `ConstructionManager.findNearestSessionForMinion`, or active block phasing.
   - If active, unblocked construction or excavation sessions have work available for the minion (`isActivelyBuilding`, `isPhasingBlocks`, or `ConstructionManager.isMinionEngagedInConstruction`), `WaypointHoldGoal` and `MinionPatrolGoal` yield immediately so the agent adapts cleanly into a **Builder**, taking flight with Arcane Levitation to resume construction, quarrying, or area filling—while idle **Builders** (not engaged in construction) still march cleanly to and hold assigned RTS ground waypoints via `WaypointHoldGoal` (supporting long-range chunked pathing up to 128m and unpathable catch-up). Post-combat transitions in `MinionEntity.tick()` and `onKilledOther()` also re-evaluate `AUTO` role before calling `returnToOwnerPostCombat()`.
4. **Peacetime Standby (Priority 4 -> Sentinel)**:
   - When peaceful, everyone within `10m` is `>= 70%` HP, and no active construction or mining sessions exist, `AUTO` minions rest in **`SENTINEL`** (`ADAPTIVE_ROLE_ID` initializes to `SENTINEL`) for stationary `STAY` guards, patrols, and escort protection until new combat (`WARRIOR`), healing (`< 70%`), or construction (`BUILDER`) begins.

### Universal Equipment & Goal Compatibility

- **Adaptive Role Querying (`getEffectiveRole()` & `matchesRole()`)**: All AI goals (`MinionActiveTargetGoal`, `MinionRangedAttackGoal`, `SentinelHealAllyGoal`, `MinionBuildGoal`, `ConstructionManager`, `MinionFormationFollowGoal`) query `matchesRole()` and `getEffectiveRole()`. This allows `AUTO` minions to seamlessly satisfy role requirements, rank properly in military formation ranks, phase through blocks during egress, and participate in squad tasks.
- **Survival Mining Resource Retention**: When mining or dismantling blocks in survival mode, `AUTO` minions hold onto all harvested materials (stone, dirt, ores, wood) in their backpack inventory just like dedicated `BUILDER` minions. Mined items are never prematurely offloaded or dropped when adapting roles.
- **Post-Construction Follower Preservation**: If an `AUTO` (or any other) minion was selected and actively following the commander when assisting in a build or mine operation, its selected status (`isSelected() == true`) is strictly preserved upon task completion. The minion immediately resumes formation escort via `MinionFormationFollowGoal` rather than being left behind. Unselected helpers are stationed at the site to guard and roam freely.
- **Universal Auto-Equip**: Auto minions intelligently accept weapons and tools of all disciplines (swords, bows, crossbows, tridents, pickaxes, axes, shovels) while rejecting non-weapon items in the main hand. Auto minions never disarm valid weapons.

---

## 19. Dual-Tier Panic Retreat & Emergency Citadel Call

The tactical retreat system (`RetreatPayload`, `ExampleModClient`, `CommandScepterItem`) provides two distinct tiers of emergency recall:

### Tier 1: Tactical Squad Retreat (Quick `R`)

- **Execution**: Press **`R`** while holding the Command Scepter.
- **Scope**: Affects **selected** units belonging to the active squad within **64 blocks** (strictly preserving units assigned to patrol routes as well as stationed units in hold position / sitting / anchored at guard posts).
- **Action**:
  - Only recalls units that are currently **selected** (`m.isSelected()`) and **not** on hold position (`!m.isHoldingPosition() && !m.isSitting() && m.getGuardAnchorPos() == null`).
  - Minions in hold position remain steadfast at their stations guarding perimeters or completed structures; commanders rely on the **`FOLLOW`** command mode to mobilize and select held minions.
  - Clears hostile combat targets (`setTarget(null)`) and clears assault queues on retreating units.
  - Dismisses 3D holographic wireframes (`ClientConstructionTracker.clear()`).
  - Cancels active construction sessions for the commander.
  - Recalls units directly into their **structured formation stations** (Warriors front, Sentinels mid, Builders rear) calculated via `calculateFormationStation` rather than crowding onto a single block.
- **Feedback**: Sounds a warning retreat bell (`SoundEvents.BLOCK_BELL_USE`) and displays action bar notification.

### Tier 2: Emergency Citadel Call (`Cmd/Ctrl + R`)

- **Execution**: Press **`Cmd + R`** (macOS) or **`Ctrl + R`** (Windows/Linux) while holding the Command Scepter outside `BUILD (AREA)` box editing.
- **Scope**: Fortress-wide emergency muster covering all owned minions within **128 blocks**.
- **Action**:
  - Unbinds **all minions from patrol duty** (`patrolRouteId = -1`).
  - Overrides all stationary hold postures and sitting positions.
  - Clears all combat targets and breaks worker focus across all squads.
  - Recalls every thrall on the map back to the player's immediate defense.
- **Feedback**: Sounds a resounding **Raid Horn** blast accompanied by a clanging **Iron Bell** (`SoundEvents.ITEM_GOAT_HORN_SOUND_0` and `SoundEvents.BLOCK_BELL_USE`), bursts smoke and portal particles, and displays urgent banner: `§c🚨 CITADEL CALL! All 128m units abandoning posts and rallying to commander!§r`.

---

## 20. Custom Blueprint Catalog Lifecycle & Decommissioning Safeguards

### 20.1 Pure Custom Blueprint Catalog Architecture

The construction system relies 100% on player-authored custom blueprints captured in **`DESIGN`** mode:

- **`BlueprintRegistry.getAll()` & `getActiveCatalog()`**: Returns exclusively custom blueprints from `CUSTOM_REGISTRY`. All legacy hardcoded presets have been completely retired from the catalog.
- **Immediate Catalog Sync**: Newly captured blueprints appear immediately in the Command Hub catalog across all connected players.
- **Empty State Guidance**: On fresh worlds without custom blueprints, the catalog renders a clean guidance banner directing players to switch to **`DESIGN`** mode to capture their first structure.

### 20.2 Custom Blueprint Deletion & Elevated Confirmation Modal

- **Catalog Delete Action (`[✕]`)**: Every custom blueprint card renders a distinct red `[✕]` delete button on the right side of its slot card.
- **In-Screen Confirmation Dialog & Elevated Z-Plane Layering**:
  - Clicking `[✕]` prompts a confirmation dialog (`ConfirmationType.DELETE_BLUEPRINT`) displaying the target blueprint's name.
  - **Elevated Z-Plane Layering (`Z = 400.0F`)**: To eliminate DrawContext text batching bleed-through where background card labels or button text render in front of dark overlay rectangles, the confirmation modal is isolated within `context.getMatrices().push(); context.getMatrices().translate(0, 0, 400.0F); ... context.getMatrices().pop();`. This guarantees the modal backdrop, warning typography, and action buttons render strictly on top of all underlying GUI widgets.
  - The commander can click **Confirm Delete** to proceed or **Cancel** (or press **`ESC`**) to dismiss the modal without action.
- **Two-Way Server Synchronization**:
  - Clicking confirm sends `DeleteCustomBlueprintPayload` via client networking.
  - The server unregisters the blueprint from `BlueprintRegistry` and `CustomBlueprintPersistentState`, persists changes to `data/minion_custom_blueprints.dat`, and broadcasts `SyncCustomBlueprintsPayload` to all clients.

### 20.3 Minion Decommissioning Safeguards (Selected vs. All & Modal Layering)

- **Accident Prevention**: In previous iterations, clicking the Command Hub dismiss button immediately dismissed minions. Now, clicking **Dismiss / Destroy** opens a confirmation modal (`ConfirmationType.DISMISS_MINIONS`) rendered on the elevated `Z = 400.0F` matrix layer.
- **Contextual Scope Selection**:
  - **Minions Selected**: If 1 or more minions are highlighted, the modal offers **Destroy Selected** (only decommissions the highlighted units) and **Destroy All** (destroys all owned minions in range).
  - **No Minions Selected**: The modal offers **Destroy All** with an explicit warning and a **Cancel** button.
- **Minion Screen 2-Step Confirmation**: In `MinionScreen`, the **Destroy Minion** button requires a two-step confirmation (`confirmingDestroy` flag). The first click turns the button amber with text `Confirm Destroy?`; a second click within the same view executes the dismissal.
- **Networking Protocol Expansion**:
  - `DismissMinionPayload` supports `TARGET_SELECTED = -2` and `TARGET_ALL = -1`.
  - When `TARGET_SELECTED` is received, `ModNetworking.handleDismissMinion` filters owned alive minions by `isUnitSelected()`, ensuring unselected units remain active and unaffected.

### 20.4 Responsive Mode Description Banner & Auto-Fitting Box Bounds

- **Adaptive Text Layout & Box Bounds**: In `CommandScepterScreen`, the mode description banner renders within a bounded 144px tray ($startX + 14$ to $startX + 158$). In modes with bottom controls (`BUILD` and `DESIGN`), the single-line banner (`§fMode §8| §7Description`) calculates raw text width and applies proportional dynamic scaling (`fittedScale`) whenever text exceeds the 136px interior limit, ensuring description strings never clip or overflow outside the border.
- **Concise DESIGN Mode Formatting**: Features tailored, compact banner text (`§dDesign §8| §7Capture spatial volume.`) and accurate sub-header instructions (`§8[L-Click: Set Pos1/Pos2 | R-Click: Capture]`), eliminating line wrapping artifacts and maintaining clean visual separation from active catalog cards and corner management buttons.

---

## 21. In-World Spatial Blueprint Capture ('DESIGN' Mode)

The **In-World Spatial Blueprint Capture** system (`CommandMode.DESIGN`, `BlueprintCaptureModalScreen`, `CaptureSpatialBlueprintPayload`, `ClientDesignCaptureTracker`) enables commanders to turn any existing player-built house, fortification, watchtower, or decorative monument directly into an autonomous minion construction blueprint without leaving the Minecraft world or recreating voxels manually in a separate editor.

```
                              [In-World Target Structure]
                                           │
                                  [First Left-Click]
                                           ▼
                              [Set Corner Pos1 (p1)]
                              • Vibrant Magenta Anchor Cube
                              • Chime SFX + Sparkle Particle Burst
                              • Actionbar: §d✦ Design Pos1: [X, Y, Z]
                                           │
                                           ▼
                         [Aiming & Raycasting Candidate Target]
                         • Live Ghost Bounding Box from Pos1 to Raycast Hit
                         • Real-Time Holographic Ghost Grid Block Outlines
                                           │
                                 [Second Left-Click]
                                           ▼
                              [Set Corner Pos2 (p2)]
                              • Completes Spatial Volume
                              • Chime SFX + Sparkle Particle Burst
                              • Actionbar: §d✦ Design Pos2: [X, Y, Z]
                                           │
                                           ▼
                 [3D Real-Time Holographic Ghost Grid & Bounding Box]
                 • Translucent Magenta Pulsing Wireframe Bounding Prism
                 • Semantic Color-Coded In-World Ghost Grid Block Outlines:
                   - 🚪 Doors: Bright Emerald Green (2-block portal box)
                   - 🏮 Lighting: Warm Amber Gold (torches, lanterns)
                   - 📦 Utilities/Containers: Arcane Purple (beds, chests, tables)
                   - 🏠 Roofing/Stairs: Soft Ice Blue (stairs, trim)
                   - 🧱 Structural Walls/Ground: Vibrant Cyan-Magenta Grid
                 • Camera-Facing Dimension Badge (W x H x D | Voxel Count)
                 • Corner Marker Cubes at Vertices
                                           │
                                           ▼
                  [Right-Click / Sneak + Right-Click: Capture Modal]
                  • Opens BlueprintCaptureModalScreen GUI
                  • Blueprint Name & Description Fields
                  • Real-Time Solid Block Counter & Height Steppers
                                           │
                                           ▼
                 [Server-Side Non-Destructive Ingestion Engine]
                 • Samples BlockView without destroying terrain
                 • Filters out air/void voxels
                 • Normalizes coordinates: Min Corner (minX, minY, minZ) -> (0, 0, 0)
                 • Deterministic Bottom-Up Topological Sorting
                 • Volume Limits Safeguard: Max 64x96x64 & 393,216 blocks
                                           │
                                           ▼
                 [Global Sync & Native World Save Persistence]
                 • Saves to data/minion_custom_blueprints.dat
                 • Broadcasts SyncCustomBlueprintsPayload to all clients
                 • Immediately selectable in BUILD mode & Command Hub!
```

### 21.1 Sequential Left-Click Corner Selection & Invariance

Commanders select the 3D spatial boundary volume using streamlined, single-button sequential left-clicks in **`DESIGN`** mode:

- **Streamlined Left-Click Corner Progression & Unified Authoritative Click Interception**:
  - **Single Authoritative Left-Click Registration**: Left-click events in `DESIGN` mode are intercepted via `AttackBlockCallback` (for targeted blocks), `AttackEntityCallback` (for targeted entities, preserving Left-Click selection on owned minions even when Tactical Camera is active), and `MinecraftClientMixin.onPreDoAttack` -> `ExampleModClient.handlePreDoAttack` (for extended Tactical Camera reach up to 96 blocks and clean empty-sky click consumption without draining `attackKey.wasPressed()` in `START_CLIENT_TICK`). All triggers funnel through `CommandScepterItem.handleDesignClick` and keep `CommandScepterItem.recordDesignClick()` synchronized.
  - **Double-Stepping Elimination & Debounce Sync (`DESIGN_CLICK_CONSUMER`)**:
    - _Prior Flaw_: Previously, left-clicking block $B$ to set `Pos2` fired `AttackBlockCallback` (which completed selection $A \to B$) followed by a client tick `attackKey.wasPressed()` check in the same frame, or consumed `attackKey.wasPressed()` in `START_CLIENT_TICK` before vanilla mob punching ran.
    - _Unified Fix_: `MinecraftClientMixin.onPreDoAttack` -> `ExampleModClient.handlePreDoAttack` runs strictly at the head of `doAttack()`, while `AttackBlockCallback` calls `CommandScepterItem.DESIGN_CLICK_CONSUMER.run()`, synchronizing `lastDesignClickTick`, `lastDesignClickTime` (350ms), and `CommandScepterItem.recordDesignClick()` so exactly **one** `stepCorner()` invocation occurs per physical click while leaving vanilla mob/entity punching untouched.
  - **1st Left-Click (Corner 1 / `Pos1`) & Ground Offset Protection**: Left-clicking any block sets `Pos1`. When clicking the top face of a ground block, `Pos1` is automatically anchored on top of the clicked block (`pos.offset(direction)` / `pos.up()`). This ensures the bounding box begins directly at floor level, cleanly excluding the dirt/grass terrain beneath the structure. A vibrant magenta anchor box (`0xFFFF20D8`) marks the coordinate, sparkle particles (`ParticleTypes.END_ROD`) erupt, a note block chime sounds (`SoundEvents.BLOCK_NOTE_BLOCK_CHIME` at 1.2F pitch), and the action bar confirms: `§d✦ Design Pos1: §f[X, Y, Z]`.
  - **Aiming Candidate Volume Preview**: As the player aims their crosshair around the world with `Pos1` set, the engine dynamically renders a candidate bounding box and live holographic ghost grid blocks spanning from `Pos1` to the targeted block (offset by hit face).
  - **2nd Left-Click (Corner 2 / `Pos2`)**: A second left-click on the opposite diagonal block automatically sets `Pos2`, completing the horizontal footprint and spatial volume. Sparkle particles erupt, a resonant note block chime sounds (`1.4F` pitch), and the action bar confirms: `§d✦ Design Pos2: §f[X, Y, Z]`.
  - **Subsequent Left-Clicks (Cycle / Reset)**: If both `Pos1` and `Pos2` are already defined, the next left-click automatically starts a new selection cycle: it sets `Pos1` to the clicked block and clears `Pos2`, enabling rapid re-selection without needing a separate reset action.
- **Corner Selection Controls (`DESIGN`)**:
  - **Direct Right-Click Capture Trigger**: Once corners (`Pos1` and `Pos2`) are established, a standard **Right-Click** on the ground or in open air immediately launches `BlueprintCaptureModalScreen` to name, describe, remap, and save the blueprint (while **Sneak + Right-Click** opens the Command Hub uniformly).
  - **Arrow Keys / `Cmd/Ctrl + ↑/↓`**: Moves the complete `Pos1`/`Pos2` box horizontally relative to facing (`↑↓←→`) or vertically (`Cmd/Ctrl + ↑/↓`).
- **Corner Invariance & Diagonal Independence**:
  - The bounding region is calculated analytically via $X \in [\min(x_1, x_2), \max(x_1, x_2)]$, $Y \in [\min(y_1, y_2), \max(y_1, y_2)]$, and $Z \in [\min(z_1, z_2), \max(z_1, z_2)]$.
  - Setting `Pos1` and `Pos2` in any diagonal permutation (e.g. top-north-west to bottom-south-east, or bottom-north-east to top-south-west) produces an identical normalized bounding volume.
- **Bidirectional Corner Clearance & Pos1 Reset Guarantee**:
  - **`Cmd/Ctrl` + Left-Click**: Clicking anywhere with `Cmd/Ctrl` held in `DESIGN` mode (even in open air, bypassing macOS `Ctrl+Click` -> Right-Click remapping via `MouseMixin`) executes `CommandScepterItem.handleDesignReset()`, wiping both `Pos1` and `Pos2` with `BLOCK_NOTE_BLOCK_BASS` and actionbar confirmation.
  - **GUI Reset Actions**: Clicking **`⌫ Reset`** in `CommandScepterScreen` or **Discard** in `BlueprintCaptureModalScreen` synchronizes the reset across both `ClientDesignCaptureTracker` and the held scepter item stack data components (`ModDataComponents.DESIGN_POS1` and `DESIGN_POS2`).
  - **Clean Cycle Guarantee**: Clearing corners resets the stepper state so that the very next left-click is mathematically guaranteed to register as `Pos1` (Step 1) rather than skipping or retaining previous corner coordinates.

### 21.2 Real-Time 3D Holographic Volume Preview & Ghost Grid Rendering (`BlueprintHologramRenderer`)

Whenever one or both corners are defined and the player holds the Command Scepter in `DESIGN` mode, the client rendering engine projects an in-world preview with full ghost grid structure rendering:

- **In-World Ghost Grid Structure Rendering (`renderDesignGhostGrid`)**:
  - Scans all non-air blocks within the spatial volume in real time and projects semantic color-coded 3D ghost grid block boxes around the targeted structure and ground:
    - **🚪 Doors & Entrances**: Bright Emerald Green (`0.0F, 1.0F, 0.53F`) full 2-block tall portal boxes.
    - **🏮 Lighting & Illumination**: Warm Amber Gold (`1.0F, 0.80F, 0.0F`) around lanterns, torches, wall torches, campfires, glowstone, sea lanterns, froglights, redstone lamps, and end rods.
    - **📦 Containers, Beds & Workstations**: Arcane Purple (`0.70F, 0.25F, 1.0F`) around chests, trapped chests, barrels, furnaces, blast furnaces, smokers, crafting tables, anvils, smithing tables, enchanting tables, brewing stands, ender chests, hoppers, dispensers, droppers, shulker boxes, and beds.
    - **🏠 Roofing, Stairs & Slabs**: Soft Ice Blue (`0.45F, 0.75F, 1.0F`) around stair blocks and slab trim.
    - **🛡 Defenses, Walls, Fences & Gates**: Arcane Orange-Gold (`1.0F, 0.60F, 0.15F`) around stone walls, fences, fence gates, and iron bars.
    - **🪟 Windows & Glass**: Crystal Cyan (`0.30F, 0.95F, 0.90F`) around glass blocks, stained glass, glass panes, and tinted glass.
    - **🧱 General Walls, Ground & Foundation**: Vibrant Arcane Cyan-Magenta Grid (`0.85F, 0.35F, 1.0F`) around all structural masonry, solid blocks, and terrain foundation blocks.
  - Ghost grid outlines render both during live candidate aiming (semi-transparent preview with vertex accent boxes stretching from `Pos1` to crosshair block) and when the completed volume (`Pos1` + `Pos2`) is confirmed.
- **Dynamic Candidate Bounding Box & Aiming Guides**:
  - While aiming with `Pos1` set, the engine renders an expanding 3D candidate bounding box with 8 gold vertex corner accent cubes (`0xFFFFD700`), a cyan crosshair target box (`0x33E6FF`), and live candidate ghost grid outlines scaled with 65% opacity.
- **Active Corner Highlight Markers**:
  - Selected `Pos1` (Magenta `0xFFFF20D8`) and `Pos2` (Cyan `0x33E6FF`) corner blocks are enclosed in vibrant, glowing wireframe anchor boxes with 8 gold vertex corner accent cubes.
- **Translucent Pulsing Bounding Box**:
  - When both corners are established, the engine renders a full 3D wireframe prism enclosing the entire volume with a pulsing magenta/purple arcane tint (`0xFFD044D0`).
- **In-World Dimension & Voxel Count Badge**:
  - Renders a camera-facing billboarding text badge above the center of the bounding volume displaying:
    $$\text{Dimension: } W \times H \times D \quad | \quad \text{Volume: } V \text{ voxels}$$
  - Turns warning yellow if dimensions approach limits, and red if bounds exceed the maximum spatial threshold.

### 21.3 In-World Real-Time Height Adjustment (No Blocks Required)

To eliminate the frustration of having to pillar up with temporary dirt or scaffolding blocks just to click an air block at the roof level, `DESIGN` mode features real-time in-world height adjustment:

- **Mouse Scroll Interceptor (`MouseMixin`)**:
  - Injected directly into `net.minecraft.client.Mouse.onMouseScroll`.
  - When holding the Command Scepter in `DESIGN` mode with **`Cmd/Ctrl`** held:
    - Scrolling **Up** raises the top boundary ($Y$-max) by +1 block.
    - Scrolling **Down** lowers the top boundary ($Y$-max) by -1 block.
    - Holding **`Shift` + `Cmd/Ctrl` + Scroll** fast-steps the height by $\pm 5$ blocks.
    - Consumes the scroll event (`ci.cancel()`), preventing hotbar item cycling so the player remains holding the Scepter.
- **Dynamic Clamping & Feedback**:
  - Clamped safely between minimum 1 block and maximum 96 blocks (`ClientDesignCaptureTracker.MAX_HEIGHT`).
  - Actionbar HUD displays live height updates: `§d✦ Design Box Height: §fX blocks §8(Y: minY → maxY) §8| §7Dimensions: WxHxD (Vb)`.
  - Emits crisp note block chime audio feedback (`SoundEvents.BLOCK_NOTE_BLOCK_HAT`).
- **Keyboard Fallback for Trackpad Users**:
  - Handled in `ClientTickEvents.END_CLIENT_TICK`:
  - Pressing **`]`** (Right Bracket) or **`Page Up`**: Raises height by +1 block (+5 with `Cmd/Ctrl`).
  - Pressing **`[`** (Left Bracket) or **`Page Down`**: Lowers height by -1 block (-5 with `Cmd/Ctrl`).
- **Modal Stepper Fine-Tuning**:
  - Inside `BlueprintCaptureModalScreen`, interactive **`[ -5 ]`**, **`[ -1 ]`**, **`[ +1 ]`**, and **`[ +5 ]`** stepper buttons allow commanders to fine-tune the structure height directly inside the capture dialog before saving.

### 21.4 In-World Blueprint Capture Modal (`BlueprintCaptureModalScreen`)

Performing **Right-Click** (or **Sneak + Right-Click**) on the ground or in the air with the Scepter in `DESIGN` mode when corners are set opens the **Capture Custom Blueprint** modal interface:

- **Modal Controls**:
  - **Blueprint Name Field**: Interactive text input for the user-facing blueprint title (defaults to `Custom Blueprint`).
  - **Description Field**: Optional text field (empty by default; no pre-filled boilerplate text to delete; leaving empty never drops blocks or affects compilation).
  - **Real-Time Solid Block Counter**: Dynamic detection displaying the exact count of solid, non-air blocks within the selection, with instant alerts if all selected voxels are air.
  - **Dedicated Height Stepper Row**: Interactive `[ -5 ]`, `[ -1 ]`, `[ +1 ]`, `[ +5 ]` stepper buttons placed in a dedicated row cleanly isolated from modal title, coordinates, and volume descriptions, preventing any visual overlap.
  - **Capture & Save Button**: Compiles the bounding volume, validates spatial limits, and dispatches `CaptureSpatialBlueprintPayload` to the server.
  - **Clear Corners Button**: Clears active corner coordinates without leaving the screen.

### 21.5 Coordinate Normalization & Air Block Exclusion Engine

When compiling captured blocks into a `StructureBlueprint`, the engine applies rigorous coordinate transformations:

1. **Origin Shifting (Coordinate Normalization)**:
   - Evaluates the minimum corner coordinate $\mathbf{p}_{\min} = (\min X, \min Y, \min Z)$.
   - Translates every captured block position $\mathbf{p} = (x, y, z)$ into local blueprint space:
     $$\mathbf{p}_{\text{offset}} = (x - \min X, \ y - \min Y, \ z - \min Z)$$
   - The lowest foundation block is guaranteed to align precisely with local origin $(0, 0, 0)$, enabling flawless placement across any world location, altitude, or negative coordinate space ($Y < 0$ in the deepslate layer).
2. **Air & Void Block Filtering**:
   - Iterates through the 3D volume and queries `BlockState.isAir()`.
   - All air, cave air, and void spaces are filtered out entirely, preventing minions from spending time attempting to place air blocks during construction.

### 21.6 Deterministic Bottom-Up & Reverse Top-Down Topological Sorting

Captured structures are topologically sorted via `BlueprintBlock.compareTo` to guarantee structural buildability and dismantling safety:

1. **Bottom-Up Construction Sorting (`SessionMode.BUILD`)**:
   - **Effective Vertical Layer ($Y$)**: Lower foundation blocks ($Y = 0$) are placed before walls ($Y = 1, 2$), which are placed before ceiling and roof structures ($Y = 3, 4$).
   - **Hanging Block Dependencies**: Blocks with hanging states (lanterns, chains, weeping vines) have their effective sorting layer shifted upward ($Y_{\text{eff}} = Y + 1$), guaranteeing their supporting ceiling blocks are constructed before the hanging fixtures are placed.
   - **Radial Manhattan Distance Core Ordering**: For blocks on the same vertical layer, blocks closest to the structural center ($|X| + |Z|$) are placed before outer walls and exterior buttresses, ensuring strong structural core stabilization.
2. **Top-Down Reverse Demolition Sorting (`SessionMode.DISMANTLE`)**:
   - In dismantling mode, task queues are reversed topologically ($Y_{\text{apex}}$ first, foundations last).
   - Hanging fixtures and upper roofs are dismantled before supporting walls or foundation pillars are broken, preventing floating block collapses.

### 21.7 Spatial Safeguards & Limits

- **Maximum Dimension Clamp (`MAX_SPATIAL_DIMENSION = 64`, `MAX_SPATIAL_HEIGHT = 96`)**:
  - Horizontal footprint length and width ($X$ and $Z$) cannot exceed 64 blocks ($64 \times 64$).
  - Vertical structural height ($Y$) can reach up to **96 blocks tall**, enabling capture of towering cathedrals, grand watchtowers, and mega structures without clipping.
- **Maximum Voxel Volume Limit (`MAX_SPATIAL_VOLUME = 393,216`)**:
  - Total bounding volume $(sizeX \times sizeY \times sizeZ)$ accommodates up to 393,216 voxels (supporting a full $64 \times 96 \times 64$ mega build), safeguarding server tick performance and network packet buffers.
- **Safe Out-of-Bounds Rejection**: Attempts to capture regions exceeding these thresholds display informative warning alerts on the client action bar without server desynchronization.

### 21.8 Server Synchronization & World Save Persistence

- **Networking Protocol**:
  - Dispatches `CaptureSpatialBlueprintPayload` (or `CreateCustomBlueprintPayload`) over Fabric C2S networking, transmitting corners `Pos1`/`Pos2`, title, description, and the optional `Map<Identifier, Identifier> blockReplacements` map.
  - Server verifies ownership, enforces placeable block validation, samples world blocks non-destructively with substituted states, registers the blueprint into `CustomBlueprintManager`, and saves it to `data/minion_custom_blueprints.dat`.
- **Global Broadcast**:
  - Synchronizes the new blueprint to all connected players via `SyncCustomBlueprintsPayload`.
  - The captured blueprint instantly appears in the Command Hub's **Blueprint Catalog** and is ready for immediate deployment in `BUILD` mode!

### 21.9 Granular Blueprint Palette Remapping & Material Replacement (Design Save GUI)

To bridge the gap between in-world capture and survival mode practical construction, commanders can selectively remap block types or erase unwanted blocks directly within the save modal before compilation:

- **Integrated Modal Entrypoint (`BlueprintCaptureModalScreen`)**:
  - Adjacent to the height adjustment stepper, the save dialog presents the **`[ 🎨 Remap ]`** button.
  - Dynamically badges active replacements: `§d🎨 Remap §e(N)` whenever substitutions are configured.
  - Preserves configured mappings across height adjustments and selection changes.
- **Dedicated Palette Remapping Modal (`BlueprintPaletteRemapModalScreen`)**:
  - **Live Block Palette Extraction**: Scans the enclosed selection volume (or precompiled blueprint blocks) and extracts unique non-air blocks into a sorted tally table (ordered descending by block quantity).
  - **Interactive Granular Row Controls**:
    - **Source Block**: Renders the item icon, block display name, and voxel count badge (e.g. `[Moss Block] Moss Block (x42)`).
    - **Target Block Indicator**: Renders `§8Original` (unchanged), `§c✕ Erased` (mapped to Air), or `[Icon] §a<Target Block>` (substituted).
    - **`[ 🔍 Change ]`**: Launches the dedicated `BlockPickerModalScreen` to select a replacement block.
    - **`[ ✕ Erase ]`**: Maps the target block to `minecraft:air`, omitting that block type completely from the compiled blueprint so minions never build or require it.
    - **`[ ↺ Reset ]`**: Reverts that specific block type back to its original captured block.
  - **Batch Controls**: `[ ↺ Reset All ]` wipes all active replacements; `[ ✔ Apply ]` stores configurations and returns to the save dialog.
- **Strict Placeable Block Guardrail & Recent Picked Sidebar (`BlockPickerModalScreen`)**:
  - **Recent Picked Blocks Panel**: Dedicated sidebar panel displaying up to 10 recently chosen replacement blocks with 1-click selection, avoiding the need to repeatedly search for common blocks.
  - **Placeable-Only Filter**: The block selector candidate pool strictly indexes items where `item instanceof BlockItem && !blockItem.getBlock().getDefaultState().isAir()`.
  - Non-block items (swords, tools, armor, food, diamonds, sticks, music discs) are completely excluded from selection.
  - **Instant Real-Time Search**: Pre-caches candidate block items on load for `< 1ms` keystroke filtering across block display names and registry identifiers (`minecraft:stone`).
  - **Server-Side Security Enforcement**: `ModNetworking.handleCaptureSpatialBlueprint` independently validates every target identifier in the payload, verifying it resolves to a registered `BlockItem` or `minecraft:air` before allowing compilation.
- **Directional BlockState Property Preservation (`transferBlockStateProperties`)**:
  - When substituting blocks, compatible state properties are transferred cleanly:
    - **Stairs**: Retains `facing`, `half`, and `shape` (e.g. `oak_stairs` ➔ `stone_brick_stairs`).
    - **Logs & Pillars**: Retains `axis` orientation (`axis=x/y/z`).
    - **Slabs**: Retains `type` (`top`, `bottom`, `double`) and `waterlogged`.
    - **Walls & Fences**: Retains connection states.
  - Incompatible properties safely fallback to the target block's `getDefaultState()`.
- **Dynamic Survival Bill of Materials (BOM) Recalculation**:
  - Blueprints compiled with substituted blocks automatically update `requiredItems`, immediately requiring the new materials in survival mode and updating the **Material Bill of Materials (BOM)** in `BlueprintResourceEstimatorModalScreen`.

---

## 22. Unified Surface Anchoring Contract & Hollow Grid Mechanics

A fundamental design principle of **Sovereign AI Simulator: Arcane Strategy & Engineering** is the **Unified Surface Anchoring Contract** governing how hollow grid borders, wireframe holograms, spatial corner markers, and tactical beacons interact with terrain and block surfaces across all operational modes (`BUILD`, `MINE`, `DESIGN`, `PATHWAY`, and RTS Waypoint Pings).

### 22.1 The Core Surface Anchoring Formula

Across all client raycasting, tactical camera targeting, item interactions, and server-side packet handlers, target coordinates are computed using the canonical surface anchoring formula:

```java
BlockState state = world.getBlockState(hitPos);
BlockPos anchorPos = state.isReplaceable() ? hitPos : hitPos.offset(hitSide);
```

```
                                  [Raycast Hit on Target]
                                             │
                                  (Inspect BlockState)
                                             │
                       ┌─────────────────────┴─────────────────────┐
                       ▼                                           ▼
             [state.isReplaceable()]                     [!state.isReplaceable()]
             • Air / Cave Air                            • Solid Terrain (Stone/Dirt)
             • Short / Tall Grass, Flowers               • Architectural Masonry & Bricks
             • Snow Layers, Ferns, Vines                 • Wooden Planks, Logs & Pillars
             • Water, Lava & Fluids                      • Slabs, Stairs, Glass & Walls
                       │                                           │
                       ▼                                           ▼
             [anchorPos = hitPos]                     [anchorPos = hitPos.offset(hitSide)]
             • Occupies target voxel                  • Sits cleanly on target surface
             • Replaces vegetation/fluids             • Never embeds inside solid block
             • Zero skyward floating                  • Starts precisely at floor plane
```

### 22.2 Mode-by-Mode Architectural Invariants

| Operating Mode / Feature             | Solid Block Surface (`!isReplaceable()`)                                                                                                                        | Replaceable Block (`isReplaceable()`)                                                                                                        | Visual & Kinematic Invariant                                                                                                         |
| :----------------------------------- | :-------------------------------------------------------------------------------------------------------------------------------------------------------------- | :------------------------------------------------------------------------------------------------------------------------------------------- | :----------------------------------------------------------------------------------------------------------------------------------- |
| **`BUILD` Mode Placement & Preview** | Offsets along targeted face normal (`pos.offset(side)`). Blueprint foundation sits cleanly atop the floor surface.                                              | Anchors directly at `pos`. Foundation replaces grass, snow layers, or water directly without floating 1 block in the air.                    | Neon cyan wireframe hologram and ghost blocks align 100% with the cursor and terrain surface.                                        |
| **`MINE` Mode Area Clearance**       | **DIRECT**: Anchors directly at `clickedPos` volume. **AREA**: Corner selections `Pos1`/`Pos2` anchor on target face normal (`pos.offset(side)`).               | **DIRECT**: Anchors at `clickedPos`. **AREA**: Corner anchors at `pos` replacing surface vegetation.                                         | Fiery orange/amber wireframe encloses the actual structure or 3D bounding volume to excavate downward cleanly without floating gaps. |
| **`DESIGN` Mode Spatial Capture**    | `Pos1` / `Pos2` corner selections and candidate aiming offset by hit face (`pos.offset(direction)` or `pos.up()`), starting directly at the bottom floor level. | Anchors directly at `pos`, replacing surface foliage without jumping upward.                                                                 | Ground terrain (dirt, stone) beneath floorboards is cleanly excluded from the captured custom blueprint bounding box.                |
| **`PATHWAY` Patrol Waypoints**       | Waypoint box rests on top of the surface (`pos.offset(side)` or `y + 0.15D`), billboarding badge hovers above, and vector lasers connect at surface level.      | Anchors at `pos`. Replaceable vegetation (tall grass, flowers, water) does not push waypoint wireframe or laser an extra block into the sky. | Luminous 3D laser tether lines float directly on top of walkable surfaces without clipping or burying.                               |
| **RTS Waypoint Pings**               | Marker beacon (`END_ROD` + `GLOW`) drops on top of solid surface; minions station upright at surface elevation.                                                 | Marker beacon drops at `hitPos`; minions step cleanly onto ground level.                                                                     | Units auto-deselect upon arrival and hold station in the unified Stationed position (`holdingPosition == true`).                     |

### 22.3 Cross-Cutting Integrity & Quality Invariants

- **Zero Parallax Drift**: Raycasting initiates from the player's true eye coordinates along the camera look vector through the center-screen crosshair, matching server-side hit results up to 96 blocks away.
- **Fluid & Vegetation Transparency**: Non-solid replaceable blocks (water, lava, tall grass, large ferns, peonies, snow layers) never cause hollow grid bounding boxes or tactical waypoints to lift into the air.
- **Zero Embedding**: Solid surfaces never cause blueprints, waypoints, or spatial corners to embed inside solid stone, ensuring all multiblock structures and tactical routes maintain crisp surface-level fidelity.

---

## 23. Survival Crafting Recipes & Progression

Sovereign AI Simulator provides full native progression in vanilla Survival mode without requiring cheats or `/give` commands:

### 23.1 Data-Driven Crafting Recipes

All recipe definitions are registered under both `data/modid-mmcli-agent-modding/recipe/` (Minecraft 1.21+ standard) and `data/modid-mmcli-agent-modding/recipes/` (legacy format):

1. **Sovereign Command Scepter (`command_scepter`)**:
   - **Type**: `minecraft:crafting_shaped`
   - **Pattern**:
     ```
     [ Gold Ingot ] [ Amethyst Shard ] [ Gold Ingot ]
     [   (empty)  ] [ Blaze / Stick  ] [   (empty)  ]
     [   (empty)  ] [ Blaze / Stick  ] [   (empty)  ]
     ```
   - **Ingredients**: Gold Ingots, Amethyst Shard, and Blaze Rod (or Stick).
2. **Minion Spawn Egg (`minion_spawn_egg`)**:
   - **Type**: `minecraft:crafting_shapeless`
   - **Ingredients**: `1x Egg`, `1x Amethyst Shard`, `1x Emerald`, `1x Gold Ingot`.
   - **Behavior**: Auto-tames and binds the spawned minion directly to the summoner upon use.
3. **TNT Stick (`tnt_stick`)**:
   - **Type**: `minecraft:crafting_shaped`
   - **Pattern**: `1x TNT` directly above `1x Stick`.
4. **Frost Grenade Stick (`frost_grenade_stick`)**:
   - **Type**: `minecraft:crafting_shaped`
   - **Pattern**: `1x Packed Ice / Blue Ice / Ice / Snowball` directly above `1x Stick`.

### 23.2 Mob Enthrallment (Alternative Survival Acquisition)

Players can also obtain minions without crafting spawn eggs by using the scepter's **`RECRUIT`** mode:

- Right-clicking any living non-minion vanilla mob (villagers, zombies, skeletons, animals) transfigures the mob into an obedient `MinionEntity` thrall.
- Retains coordinates, head yaw, custom name, and equipment.

---

## 24. Cross-Version Compatibility Architecture (Minecraft 1.21.x Family)

To ensure seamless operation across 1.21.x release cycles (1.21.0, 1.21.1, 1.21.2, 1.21.4, etc.), the mod incorporates dedicated runtime version shims:

1. **`Item.Settings` RegistryKey Compatibility**:
   - Uses `ModItems.createSettings(name)` with reflection fallback.
   - Detects Yarn (`registryKey`), Mojmap (`setId`), and Intermediary (`method_63686`, `field_54117`, `registryKey`, `id`).
   - Strictly ignores unrelated single-argument methods such as `jukeboxPlayable` on 1.21.0/1.21.1, preventing `ClassCastException` in tooltip rendering.
2. **Final Method JVM VerifyError Prevention**:
   - Replaced `@Override public boolean isTeammate` with `public boolean isAlliedTeammate(Entity other)` in `MinionEntity.java`, preventing JVM class verification failures on Minecraft versions where `Entity.isTeammate` became `final`.
3. **Multi-Format Resource Packs & Item Models**:
   - Bundles `pack.mcmeta` with supported format range (`34` to `48`).
   - Supplies both legacy item models (`models/item/`) and modern 1.21.2+ item definitions (`items/`).
4. **Fabric Loader 1.21.x Version Pinning**:
   - Declares `depends.minecraft: "~1.21"` in `fabric.mod.json`, ensuring the mod cleanly and exclusively targets the Minecraft 1.21.x family.

---

## 25. Smart Builder Transformations, Workstation Tool Blocks & Multi-Tier Supply Chains

Builder minions feature autonomous material synthesis, multi-tier supply chain resolution, and world workstation utilization (`MinionHarvestingHelper`):

### 25.1 Block-to-Block Transformations & Masonry Variants

Builders synthesize architectural blocks on demand from raw harvested materials:

- **Sandstone & Red Sandstone Variants**: Converts Sand or Red Sand ($4 \to 1$) into Sandstone, Cut Sandstone, Chiseled Sandstone, Smooth Sandstone, Stairs, Slabs, and Walls.
- **Cobblestone $\to$ Stone $\to$ Smooth Stone**: Multi-stage smelting turning Cobblestone into Stone, and Stone into Smooth Stone. Crafts Stone Bricks, Cracked Stone Bricks, Chiseled Stone Bricks, Stone Brick Stairs, Slabs, and Walls.
- **Cobbled Deepslate $\to$ Deepslate Derivatives**: Converts Cobbled Deepslate into Smelted Deepslate, Polished Deepslate, Deepslate Bricks, Deepslate Tiles, Stairs, Slabs, and Walls.
- **Bricks & Terracotta**: Smelts clay balls into Bricks ($4 \to 1\text{ Brick Block}$), crafts Brick Stairs/Slabs/Walls, and smelts clay blocks into Terracotta.
- **Nether & Quartz Architecture**: Smelts Netherrack into Nether Brick items $\to$ Nether Bricks blocks, stairs, and fences. Converts Nether Quartz into Quartz Blocks $\to$ Smooth Quartz.
- **Basalt Masonry**: Converts Basalt into Polished Basalt, and smelts into Smooth Basalt.
- **Metal Structural Components**: Smelts Raw Iron / Iron Ore into Iron Ingots $\to$ crafts Iron Bars, Chains, and Iron Blocks. Smelts Raw Copper into Copper Ingots $\to$ crafts Copper Blocks $\to$ stonecuts or crafts Cut Copper, Cut Copper Stairs, and Cut Copper Slabs. Smelts Raw Gold into Gold Ingots $\to$ crafts Gold Blocks.
- **Wooden Architectural Derivatives & Proportional Crafting**:
  - **Full Species Fidelity**: Preserves wood species across transformations (e.g., Birch Log $\to$ Birch Planks $\to$ Birch Stairs/Slabs/Doors/Fences/Gates/Buttons/Signs).
  - **Proportional Crafting**: If a minion holds fewer planks than a standard crafting recipe requires (e.g., 1–5 planks instead of 6 for stairs), it crafts blocks proportionally ($1 \text{ plank} \to 1 \text{ stair/slab/button}$) so survival construction never deadlocks on partial stacks.
  - **Automatic Stick Generation (`ensureSticks`)**: Autonomously crafts Sticks from available Planks or Logs whenever crafting Fences, Gates, Signs, Ladders, or Tools.
  - **In-Inventory Log Conversion**: Converts raw logs into matching planks directly from inventory before attempting to fell trees or perform agro-forestry.
- **Blackstone Architecture**: Converts Blackstone $\to$ Polished Blackstone $\to$ Polished Blackstone Bricks $\to$ Stairs, Slabs, Walls, Pressure Plates, and Buttons (utilizing stonecutters for 1:1 efficiency).
- **Tuff Masonry**: Converts Tuff $\to$ Polished Tuff $\to$ Tuff Bricks $\to$ Chiseled Tuff Bricks $\to$ Stairs, Slabs, and Walls.
- **End Stone Architecture**: Converts End Stone $\to$ End Stone Bricks $\to$ Stairs, Slabs, and Walls.
- **Purpur Synthetics**: Smelts Chorus Fruit $\to$ Popped Chorus Fruit $\to$ Purpur Block $\to$ Stairs, Slabs, and Pillars.
- **Prismarine Architecture**: Combines Prismarine Shards $\to$ Prismarine / Dark Prismarine / Prismarine Bricks $\to$ Stairs, Slabs, and Walls.
- **Agro-Forestry Spaced-Out Sapling Planting & Species Matching (`hasNearbySaplingOrTrunk`, `findPlantingPosition`, `getSaplingFromLog`, `getLogFromSapling`)**: When planting saplings for sustainable forestry, builders intelligently space out saplings to form orderly groves and orchards. Employs a multi-pass strategy (prioritizing 4-block orchard spacing before falling back to 3-block standard tree spacing), scanning a 16-block radius to ensure planting sites have no adjacent saplings or tree trunks, valid soil (`BlockTags.DIRT`, moss, farmland, mud, nylium, netherrack), and at least 6 blocks of clear vertical sky/air for tree canopies. Bone meal application loops up to 3 times to ensure full tree generation, felling wild trees replenishes matching saplings, and fallback timber yields preserve exact species fidelity (oak, birch, spruce, jungle, acacia, dark oak, mangrove, cherry, warped/crimson stem).
- **Smart Autonomous Supply Depot Deployment & Container Chest Scavenging (`findChestInNearbyContainers`, `withdrawChestItemFromContainer`, `deployAutonomousChest`)**:
  - When offloading surplus materials from a full inventory, builders scan nearby containers within 32 blocks (chests, barrels, trapped chests) for open slot capacity.
  - If existing containers are full, before spending planks or logs to craft a new chest, the builder searches inside those containers for stored chest items (`Items.CHEST`, `Items.BARREL`, `Items.TRAPPED_CHEST`).
  - If a chest item is found in another container, the builder withdraws it, verifies clear headroom above the placement site (`!isSolidBlock` at `pos.up()`), places it down (merging into a Double Chest if adjacent to an existing single chest), and deposits excess materials into it. Accurately handles Trapped Chest placement.
  - Only if no chest items are stored in nearby containers and none are held in inventory will the builder craft a new chest from 8 planks or 2 logs.
- **Mining Storage Auto-Offload & Ground Drop Safety (`offloadMinedItemsToStorages`, `findNearbyStorageBlocks`, `getContainerInventory`)**:
  - When mining minions' 9-slot backpacks become full during excavation or quarrying, minions automatically seek out nearby storage blocks (chests, double chests, barrels, trapped chests, shulker boxes, hoppers) up to 128 blocks away across the entire world height and deposit all mined materials (cobblestone, deepslate, stone, dirt, ores, raw metals, gravel, etc.) into storage!
  - Strictly preserves tools, weapons, armor, food rations, torches, lanterns, buckets, and command scepters.
  - Seamlessly handles vanilla Double Chests via `ChestBlock.getInventory`, utilizing the full 54-slot container capacity.
  - **No Autonomous Chest Placement for Miners / Ground Drop Safety**: If no storage blocks exist within range or all nearby storage blocks are 100% full, mining minions do NOT craft or place down unwanted chests. Instead, excess mined items drop safely onto the ground as loose items, allowing miners to keep clearing their tasks without getting stuck.
- **Natural Tree Log Validation, Edge Case Hardening & Blueprint Build Log Protection (`isNaturalTreeLog`, `fellLog`, `isPositionInAnyActiveSession`, `containsBlockPos`)**:
  - Builders strictly differentiate between genuine natural wild trees and placed structural building logs.
  - Logs are validated as part of a real living tree only if contiguous to a trunk rooted in natural soil (`BlockTags.DIRT`, moss, mud, mangrove roots, nylium, netherrack), having canopy foliage (`BlockTags.LEAVES`, wart blocks, shroomlight) nearby or above the column, and with no attached processed building blocks or player fixtures (planks, bricks, stairs, slabs, glass, terracotta, iron bars, chains, pressure plates, buttons, levers, signs, banners).
  - **Base-First Whole-Trunk Contiguous Felling (`fellLog`)**: When felling verified natural trees, builders trace downwards to the bottom-most log of the trunk before felling upward (up to 24 blocks), completely eliminating floating logs, half-felled trees, or leftover stumps.
  - **Full-Inventory Item Overflow Protection (`giveOrDropItem`)**: Surplus items harvested or quarried when backpack slots are completely full safely spawn at the minion's feet rather than being voided.
  - Coordinates belonging to any active blueprint session tasks or bounding box across the server are strictly protected from harvesting.
  - When no natural trees exist in range, builders exclusively use agro-forestry (saplings + bone meal) rather than harvesting logs from builds.
- **Container Ingredient Scavenging Fallback**: When nearby storage containers (chests, barrels, shulkers within 32m) lack the finished target block, minions scan for base ingredients (`getCraftingIngredients`), withdraw raw materials into their inventory, craft the required block on-demand, and consume it to place the block.
- **Peer-to-Peer Cooperative Allied Crafting**: Allied minions within sharing range can craft requested blocks on-demand from their own inventory or share base crafting ingredients with requesting minions to assemble required blocks cooperatively.

### 25.2 Block-to-Non-Block Items & Sifting Mechanics

Builders transform rough natural terrain into essential functional items:

- **Gravel $\to$ Flint Sifting**: When flint is required, builders sift 3 gravel blocks into 1 flint, accompanied by sand/gravel sifting sounds (`BLOCK_GRAVEL_BREAK`) and cloud particle bursts.
- **Wood Logs $\to$ Charcoal Smelting**: Smelts raw logs in a furnace into Charcoal for fuel and crafting.
- **Torches & Illumination**: Synthesizes 4 Torches from Coal or Charcoal combined with Sticks.
- **Wool $\to$ Carpet**: Converts Wool into Carpet ($2 \to 3$).

### 25.3 Autonomous World Workstation Tool Block Utilization

When complex transformations require specialized workstations, builders actively seek out and utilize nearby tool blocks in the surrounding world (scanning placed furnaces across the full `128×64` village radius via `MinionFurnaceWorkstationHelper`, and nearby stonecutters/crafting tables within the local work area):

- **Furnace, Blast Furnace & Smoker (`Blocks.FURNACE`, `BLAST_FURNACE`, `SMOKER`)**:
  - Utilized for all smelting tasks (sand $\to$ glass, cobble $\to$ stone $\to$ smooth stone, clay $\to$ bricks, logs $\to$ charcoal, raw iron $\to$ ingots).
  - Emits real-time furnace crackle sound (`BLOCK_FURNACE_FIRE_CRACKLE`) and fiery flame/smoke particles (`FLAME`, `SMOKE`) from the workstation face.
  - **Fuel Management**: Autonomously manages smelting fuel from minion inventory, consuming sticks, planks, logs, coal, charcoal, or lava buckets.
  - **Shared Village Furnace Reuse & Safe Fallback Crafting (`MinionFurnaceWorkstationHelper`)**: Scans loaded chunks' `BlockEntity` maps across the full village radius (`128` X/Z, `64` Y — cached via `MinionLogisticsPerfCache`, skipping foreign sealed Sovereign Barriers, never full-volume block iteration) around both the minion and session anchor for any `AbstractFurnaceBlockEntity` (`Furnace`, `Blast Furnace`, `Smoker`, or modded subclasses). Reuses existing furnaces in strict priority: **placed world furnace → own backpack → accessible nearby chest → nearby allied builder minion → last-resort craft 1** using only non-reserved cobblestone (`getRemainingDirectCountForItem`), protecting carried furnaces from excess auto-offload while builds require smelting and using `giveOrDropItem` so full backpacks never silently lose crafting materials.
- **Stonecutter (`Blocks.STONECUTTER`)**:
  - Discovered within 24m to execute 1:1 resource-efficient stone cutting for stairs, slabs, walls, chiseled, and cut variants.
  - Emits stonecutter take-result audio (`UI_STONECUTTER_TAKE_RESULT`) and stone dust particles.
- **Crafting Table (`Blocks.CRAFTING_TABLE`)**:
  - Utilized for complex multi-ingredient items and wooden derivatives.
  - Emits crafting tool audio cues and particle effects.

### 25.4 Multi-Tier Supply Chain & Targeted Quarrying

- **Recursive Supply Chain Resolution**: If a builder requires Smooth Stone but possesses neither smooth stone nor stone, it automatically identifies the root raw material (Cobblestone), quarries it, smelts Cobblestone to Stone in a furnace, and smelts Stone to Smooth Stone.
- **Target-Specific Quarrying (`matchesQuarryTarget`)**: Instead of mining indiscriminate stone, `quarryNaturalStone` targets specific natural blocks matching the required supply chain:
  - Sand / Red Sand for sandstone and glass.
  - Gravel for flint.
  - Clay for bricks and terracotta.
  - Coal Ore & Iron Ore for metals and torches.
  - Netherrack, Basalt, and Nether Quartz for Nether architecture.
- **Specialized Tool Selection**: Builders craft and equip Shovels (`craftShovel`) when harvesting sand, gravel, dirt, and clay; and Pickaxes (`craftPickaxe`) when quarrying stone, deepslate, and ores.

---

## 26. Material Bill of Materials (BOM) & Resource Estimator GUI

Before anchoring an architectural blueprint in survival mode, the **Material Bill of Materials (BOM) & Resource Estimator GUI** renders a live inventory delta—calculating required raw materials (stone, timber, glass, organic) against the player's personal inventory and nearby minion backpacks within 64 meters.

```
                              [Material BOM & Resource Estimator]
                                               │
               ┌───────────────────────────────┼───────────────────────────────┐
               ▼                               ▼                               ▼
       [Player Inventory]             [Minion Backpacks]            [Builder Harvestability]
     Direct personal slots         Scanned within 64 meters        Tagging: Quarry, Smelting,
     (Main, offhand, hotbar)       (All owned allied minions)      Forestry & Mob Synthesis
               │                               │                               │
               └───────────────────────────────┼───────────────────────────────┘
                                               ▼
                              [Live Delta & Readiness Calculation]
                              • Clamped per-item contribution
                              • Category Pills: 🪨 Stone | 🪵 Timber | 🪟 Glass | 🌿 Organic
                              • Badges: ✔ Ready (+X) | ⚒ Auto (-X) | ✕ Need (-X)
```

### 26.1 Live Multi-Source Inventory Delta

- **Commander Inventory Aggregation**: Scans all 36 player inventory slots plus off-hand to compute exact carried quantities of every item type required by the active blueprint.
- **Nearby Minion Backpack Aggregation**: Queries all alive, owned allied minions within 64 meters (`MINION_COMMAND_RADIUS`) and scans their 9-slot backpacks (`minion.getInventory()`, alongside 6 equipment slots = 15 total slots), combining thrall resources with player resources.
- **Capped Contribution Math**: Readiness percentage uses clamped individual item contributions (`totalAvailableBlocks += Math.min(requiredCount, availableForItem)`) so that an excess of one material (e.g. 500 Cobblestone) cannot artificially mask deficits in other critical components (e.g. 0 Oak Planks or Glass).

### 26.2 Server-Authoritative C2S/S2C Networking & Zero-Latency Client Fallback

- **C2S Request Packet (`RequestResourceEstimationPayload`)**: Dispatched when opening the Command Hub, selecting a blueprint from the catalog, clicking the `[ 📋 BOM ]` button, or pressing `[ ↻ Rescan Live ]`. Passes `blueprintId`.
- **S2C Sync Packet (`SyncResourceEstimationPayload`)**: Server gathers live player inventory and minion backpacks, evaluates builder harvestability, and streams back `blueprintId`, `totalBlocks`, `totalAvailable`, `nearbyMinionsCount`, and the list of `ResourceEstimateEntry` records.
- **Zero-Latency Client Tracker Fallback (`ClientResourceEstimatorTracker`)**: Computes instant client-side estimates from local player inventory and visible minions so the GUI renders with zero lag while awaiting packet response.

### 26.3 Smart Builder Harvestability & Supply Chain Tagging

Deficient items (`delta < 0`) are dynamically tagged using `MinionHarvestingHelper.isHarvestable`:

- **`§6⚒ Auto (-X)` (Harvestable by Minions)**: Resources that builder minions can autonomously quarry (stone, deepslate, sandstone), smelt in furnaces (glass, smooth stone, bricks, terracotta, iron/copper), harvest via bone-meal agro-forestry (logs, planks, wooden derivatives), or synthesize from mob contracts (wool, bone meal, leather).
- **`§c✕ Need (-X)` (Manual Procurement Required)**: Rare, uncraftable, or non-harvestable resources (e.g. Nether Stars, End crystals, obsidian, special decorative blocks) that require commander acquisition.
- **`§a✔ Ready (+X)` (Satisfied)**: Available carried inventory satisfies or exceeds blueprint requirements.

### 26.4 Interactive Modal Screen (`BlueprintResourceEstimatorModalScreen`)

- **Dimensions & Layout**: 340x246 framed modal plate with gold borders (`#E2B007`) and dark arcane styling (`#111822`).
- **Dynamic Readiness Meter**: Real-time progress bar displaying `X% Ready (avail/req blocks) | N Minions nearby`, color-coded dynamically (Green $\ge 100\%$, Amber $\ge 50\%$, Red $< 50\%$) in Survival mode, or a full cyan **`Creative Mode: ✔ Unlimited Materials`** bar with **`∞ Creative`** row status badges and tooltips in Creative mode.
- **Category Pill Badges**: At-a-glance status indicators showing required vs. available blocks across 4 functional categories:
  - 🪨 **Stone & Masonry**: Stone, Cobblestone, Deepslate, Stone Bricks, Sandstone, Basalt, Quartz.
  - 🪵 **Timber & Wood**: Logs, Planks, Wooden Stairs, Slabs, Doors, Fences.
  - 🪟 **Glass & Details**: Glass blocks, Glass Panes, Lanterns, Torches.
  - 🌿 **Organic & Misc**: Wool, Bone Meal, Mob materials, Furnishings.
- **Paginated Breakdown Table**: Displays 4 material entries per page with interactive hover tooltips, rendered item stack icons, exact requirement counts, player inventory counts (vanilla inventories + Fabric Transfer API modded storage), minion backpack tallies, delta badges, and a centered `Page X/Y` indicator cleanly aligned between `◀` and `▶`.
- **Action Controls**:
  - `[ 🏗 Select & Ready ]`: Sets the blueprint on the Command Scepter and returns to the battlefield.
  - `[ ↻ Rescan Live ]`: Dispatches an instant server-side rescan with sound feedback.
  - `[ ✕ Close ]`: Returns to the previous screen.

### 26.5 Tactical Battlefield Situational Awareness & Survival Actionbar Delta

- **Background Blur Suppression**: Overrides `applyBlur` in `BlueprintResourceEstimatorModalScreen` and `CommandScepterScreen`, disabling the world blur post-processing shader. Players maintain full peripheral vision of surrounding minions, moving hostile mobs, and base defenses.
- **Survival Placement Actionbar Delta**: When right-clicking to anchor a blueprint in Survival mode, the server calculates real-time availability across bags and minions, sending an instant actionbar update (`§6📋 BOM Delta: §a✔ 100% Ready` or `§eX% Ready (Y/Z blocks in bags & N minions)`).
- **Catalog Live Readiness Badges**: Blueprint catalog buttons in the Command Hub display live Survival readiness percentages (`§a✔100%`, `§6X%`, `§c0%`) or **`§b∞ Creative`** in Creative mode, with rich tooltips detailing block counts, readiness status (or unlimited Creative materials), and nearby minion contributions.

---

## 27. 3D Architectural Blueprint Explorer & Clarity Viewport Engine

```
                         [Command Scepter: BUILD Mode]
                                      │
                       [ 🔍 3D View / Explorer Button ]
                                      ▼
                        ┌───────────────────────────┐
                        │ BlueprintExplorerScreen   │
                        │ (424 x 262px Centered)    │
                        └─────────────┬─────────────┘
                                      │
          ┌───────────────────────────┴───────────────────────────┐
          ▼                                                       ▼
[Left Pane: Live Search & Cards]                   [Right Pane: Interactive 3D Viewport]
• Substring Search: ID, Name, Description          • True 3D Rotated Quad Projection (Tessellated)
• 5 Paginated Cards per page with [C]/[B] badges   • 6-Directional Interior Occlusion Culling
• Subtitle: Dimensions & Non-Air Block Counts      • Directional Sunlight Shading (N · L)
• Zero Text Cut-off Trimming & Tooltips            • Mouse Drag Orbit (Left) & 2D Move (Cmd/Ctrl+Left)
• [◀] / [▶] Page Controls                          • Mouse Scroll Zoom (0.25x to 8.0x)
                                                   • Auto-Spin Toggle [⏸/▶] & [↻] Angle Reset
                                                   • Maximize Mode [⛶/🗗] (404x194 Viewport Canvas)
                                                   • Architectural Floor Slicer [▲] / [▼]
                                                   • Ground Foundation Pedestal & Compass HUD
                                                   • Specs Card (with [✏ Rename] for custom blueprints)
                                                   • Spacious Bottom Bar: [✔ Select] | [🎨 Remap] | [📋 BOM] | [🗑 Del] | [Close]
```

### 27.1 Dedicated 3D Blueprint Explorer Screen (`BlueprintExplorerScreen`)

- **Centered Modal Architecture**: 424x262 modal frame with golden trim (`#E2B007`) and dark arcane styling (`#111822`). World blur is suppressed via `applyBlur` override to keep UI text and rendered 3D voxel geometry razor-sharp.
- **Real-Time Live Search Engine**: An integrated `TextFieldWidget` allows instant filtering across blueprint display names, unique IDs, and descriptions. Catalog cards update in real time as characters are typed.
- **Hardware-Accelerated 3D Voxel Engine**:
  - **Dynamic Isometric Projection**: Transforms all non-air blocks into 3D voxel coordinates, rotating across yaw and pitch angles.
  - **Auto-Spin & Manual Orbital Controls**: Gently auto-spins when idle; clicking and dragging inside the viewport provides fluid manual orbital camera rotation with pitch clamping.
  - **Smooth Scroll Zoom**: Mouse scroll wheel dynamically adjusts zoom scale from 0.25x to 8.0x.
  - **Scissor Clipping**: Hardware scissor clipping (`context.enableScissor`) ensures complex or large structures never bleed outside the viewport frame.
- **Zero Text Cut-Off Architecture**:
  - Blueprint card titles are cleanly trimmed with ellipsis (`textRenderer.trimToWidth`) with full titles displayed on hover tooltips.
  - Multi-line descriptions are dynamically wrapped (`textRenderer.wrapLines`) ensuring zero text clipping across any Minecraft GUI scale (Normal, Large, Auto).
- **Direct Lifecycle Actions & Uncluttered Ergonomics**:
  - `[ ✔ Select ]` / `[ ✖ Unselect ]`: Immediately selects or unselects the active blueprint on the held Command Scepter, updates server state, and closes the explorer.
  - `[ ✏ Rename ]`: Directly renames custom blueprints without recapturing. In split-pane mode, neatly docked in the Specifications Card header beside the title; in maximized mode, integrated into the expanded bottom toolbar. Also triggers via keyboard shortcut **`[R]`**.
  - `[ 📋 BOM ]`: Directly launches the Material Bill of Materials modal screen for the active blueprint.
  - `[ 🎨 Remap ]`: Directly opens the Palette Remap modal (`BlueprintPaletteRemapModalScreen`) from the 3D viewer. Commanders can replace any block type with another placeable block or erase with `minecraft:air`, then choose to **[ 💾 Overwrite ]** the existing blueprint or **[ 📋 Save as Copy ]** via `BlueprintSaveChoiceModalScreen`.
  - `[ 🗑 Del ]`: Deletes custom player-captured blueprints permanently with a safety confirmation modal.
  - `[ Close ]`: Exits the explorer smoothly to the parent screen.

### 27.2 3D Blueprint Clarity Overhaul & Architectural Viewport Engine

- **True 3D Rotated Quad Projection**:
  - Replaces flat 2D voxel stamps with authentic 3D rotated quads.
  - For each visible block face, all 4 spatial corners are projected onto the screen based on camera yaw and pitch, rendering foreshortened, perspective-accurate 3D quads via hardware vertex buffer shaders (`RenderLayer.getGui()`).
- **Seamless Slab/Stair Geometry, Baked Non-Full Models, Modded `FabricBakedModel` / Shape Support, Atlas Textures & 6-Directional Occlusion Culling (`VoxelPreviewRenderHelper`, `BlueprintExplorerScreen`, `Blueprint3DPreviewWidget`)**:
  - Replaces legacy cube-only/inset stubs across all three 3D viewers (`BlueprintExplorerScreen`, `Blueprint3DPreviewWidget`, and `Area3DEditorWidget`) with exact `[-0.50, +0.50]` flush geometry for `BOTTOM` / `TOP` / `DOUBLE` slabs and straight, inner, and outer stair corners (`resolveNonFullSubBoxes`) alongside **direct `BakedQuad` + Fabric Rendering API (`FabricBakedModel.emitBlockQuads` / `SpriteFinder` / `QuadTransform` / `BlendMode`) extraction** (`extractNonFullPreviewQuads`, `sampleModelFace`, `usesBakedNonFullMesh`, `resolveConnectedPreviewState`, `resolveBuiltinFallbackBoxes`) for vanilla and modded blocks alike—evaluating `isFullCubeOutline` (`VoxelShape`) and `RenderLayers.getBlockLayer` (detecting modded `.nonOpaque()` omissions, `RenderLayer.getTranslucent()`, non-water fluids via `FluidTags.WATER`, and double-sided foliage subclasses) cleanly before falling back to `1×1×1` occlusion or `BlockEntityRenderer` / particle-sprite sub-box silhouettes (`Chest`, `Bed`, `Sign`, `Banner`, `Skull`, `Bell`, `DecoratedPot`, `Conduit`, `ShulkerBox`, fluids).
  - Culls matching adjacent half-slab contact faces (`shouldCullSlabFace`) alongside opaque solid-to-solid neighbor faces (`isFullOpaqueBlock`), eliminating hairline slab gaps and thousands of hidden interior faces before projection.
  - Bakes Minecraft `BLOCK_ATLAS_TEXTURE` UV sampling (`resolveFaceVisual`, using neutral Overworld biome tinting in `Blueprint3DPreviewWidget` and `BlueprintExplorerScreen` so Nether/End dimensions never distort foliage/grass colors, plus a neutral white fallback UV), smooth **4-corner Ambient Occlusion (`computeFaceCornerAo`)**, emissive block lighting (`isEmissiveBlock`), double-sided continuous-normal shading (`doubleSided` + `RenderSystem.disableCull()`), and directional sunlight shading ($N \cdot L$) into a **single batched draw call** (`drawTexturedBlockQuadBatch`), paired with **idle-frame camera/projection/sort caching** (`cachedProjMesh`) for near-zero CPU cost whenever the viewport is idle.
- **Fullscreen / Maximize Viewport Mode (`[ ⛶ ]` / `[ 🗗 ]`)**:
  - Toggled via UI button or hotkeys (`Tab` or `F`).
  - Expands viewing canvas from $238 \times 138$ to $404 \times 194$ px (nearly $3\times$ viewing area) for panoramic inspection of grand castles and mega-structures, while maintaining a non-intrusive floating HUD overlay.
  - Pressing `Escape` while maximized exits back to split-pane view before closing the screen.
- **Architectural Floor Slicer / Cutaway Stepper (`[ ▾ ]`, `[ 🏢 All / L: X/Y ]`, `[ ▴ ]`)**:
  - Step through floors vertically layer-by-layer to peel back roofs and inspect interior room layouts, furniture, and stairs (`stepLayer`, `resetLayerSlice`).
  - Automatically resets to full building view when switching blueprint selections to prevent out-of-bounds cutaways.
- **2D Camera Panning & Expanded Zoom**:
  - **`Cmd/Ctrl + Left-Click` drag** (and Right-Click fallback) moves/pans the 3D camera (`panX`, `panY`), expanded mouse-wheel zoom range ($0.25\times$ to $8.0\times$), middle-click / `[ ↻ ]` view reset, and auto-spin toggle `[ ⏸ / ▶ ]` (or `Space` bar).
- **Ground Pedestal Grid & Real-Time Cardinal Compass**:
  - Isometric ground grid pedestal for spatial scale grounding, alongside a floating HUD featuring a real-time rotating cardinal compass (`🧭 North / South / East / West`).
  - Angle normalization ensures `yaw` remains strictly bounded within $[0, 2\pi]$ across long viewing sessions, preventing compass jitter or float precision degradation.
- **Mouse Click Priority & Widget Event Delegation**:
  - `BlueprintExplorerScreen.mouseClicked()` invokes `if (super.mouseClicked(mouseX, mouseY, button)) return true;` before checking 3D viewport drag/pan coordinates.
  - Ensures all toolbar buttons (`[ ⛶ / 🗗 ]` Maximize, `[ ⏸ / ▶ ]` Spin, `[ ↻ ]` Reset, `[ ▾ ]` Slice Down, `[ 🏢 All ]` Slice Reset, `[ ▴ ]` Slice Up) cleanly receive and process direct mouse clicks, matching the functionality of their keyboard shortcuts.
- **Botanical & Architectural Geometry Bounds (`getBlockBounds`)**:
  - Replaces uniform $1 \times 1 \times 1$ cubes with custom bounding boxes for slender flora and thin architectural blocks:
    - Flowers, saplings, mushrooms, and crops: Slender center profile (`[-0.28, 0.28]` width/depth, `[-0.5, 0.35]` height).
    - Torches, candles, and end rods: Slender vertical column (`[-0.15, 0.15]` width/depth, `[-0.5, 0.4]` height).
    - Slabs: Bottom half-block (`[-0.5, 0.0]` Y).
    - Carpets: Thin floor layer (`[-0.5, -0.375]` Y).
    - Glass Panes: Thin vertical pane (`[-0.1, 0.1]` depth).
- **Multi-Face Palette & Authentic Botanical Textures (`getBlockColor(state, face)`)**:
  - Distinctive face-specific coloring eliminates flat stone gray fallbacks across the palette:
    - **Botanical Flora**: Poppy scarlet (`#E52521`), Dandelion gold (`#FFD600`), Blue Orchid cyan (`#29B6F6`), Allium magenta (`#BA68C8`), Oxeye Daisy / Azure Bluet white (`#FFFFFF`), Tulips (orange `#FF6D00`, pink `#F48FB1`), Cornflower blue (`#3D5AFE`), Wither Rose obsidian (`#2B2B2B`), and Lilac petals (`#CE93D8`) on top, with lush stem greens on side and bottom faces.
    - **Agricultural Crops & Botanicals**: Golden wheat (`#D4AF37`), Carrot orange (`#FF6F00`), Potato gold (`#E0A93B`), Beetroot crimson (`#880E4F`), Melon green stripes, Carved Pumpkin glowing amber front face (`#FF8F00`), Cactus thorny green (`#2E7D32`), and Sugar Cane reeds (`#7CB342`).
    - **Tree Species & Multi-Face Bark/Rings**: Cut annual rings on top/bottom faces vs. authentic species bark on side faces for Oak, Birch (white bark `#EBEBEB`), Spruce, Jungle, Acacia, Dark Oak, Mangrove, Cherry, Bamboo, Crimson, and Warped stems.
    - **Crafting & Utility Workstations**: Bookshelves with colorful book spines on sides, Crafting Table grid top, Furnaces with glowing fire grates, and TNT with red dynamite casing and white primer top/bottom.
    - **Full 16-Color Dye Palette**: Authentic dye colors for wool, concrete, terracotta, carpets, beds, shulker boxes, and candles.
    - **Non-Opaque Culling Safety**: Slender botanical voxels and partial blocks never cull adjacent solid blocks in `isOpaque(BlockState)`.
- **Input Ungrabbing & Typographic Routing**:
  - Clicking inside the 3D viewport automatically unfocuses the search text box, ensuring orbital hotkeys (`Space`, `Tab`, `F`) execute immediately without accidental character input.
  - Explicit `charTyped` handler forwards typing directly to the search field for seamless text filtering.

### 27.3 Newest-First Custom Blueprint Ordering (Slide 1 Slot 1 Default)

- **Immediate Slide 1 Access**: When a player saves a custom blueprint via `DESIGN` mode or the capture modal, it is placed at index 0 (Slot 1 on Slide 1 / Page 0) in `BlueprintRegistry`, `CustomBlueprintManager`, and world persistent state (`CustomBlueprintPersistentState`).
- **Elimination of Paging Friction**: Commanders immediately see their freshly captured creation on Slot 1 without clicking through multiple slides of existing blueprints.
- **Server-Client Handshake Sync**: When `SyncCustomBlueprintsPayload` is sent to clients, newest-first order is preserved across client catalogs, and held scepter stacks are automatically armed with the new blueprint ID on both client and server upon saving.

### 27.4 Minion Waypoint Navigation Anti-Teleport & Pathing Jitter Resolution

- **Slab, Stair, Carpet, Snow & Path Block Exemption**: Refined `unstuckIfInSolidWall()` in `MinionEntity` to evaluate torso (`getY() + 0.6D`) and head (`getEyeY()`) blocks using `shouldSuffocate()` and `isFullCube()`. Minions traversing uneven walkable floors (slabs, stairs, carpets, snow layers, path blocks) are never falsely flagged as embedded in solid walls.
- **20-Tick Unstuck Safety Cooldown**: Emergency extractions impose a 20-tick cooldown (`unstuckCooldownTicks`), permanently eliminating stutter, teleport particles, and velocity zeroing while moving towards tactical waypoints.
- **Arcane Levitation Traversal Landing Stability**: Obstacle-climbing maneuvers maintain at least 4 ticks of lift before touchdown can occur, eliminating flutter and chatter on ground surfaces.

### 27.5 Architectural 3D Palette Remapping & Save Choice Engine

- **In-Viewer Palette Customization**: Commanders can inspect any blueprint in the 3D explorer and click the **`[ 🎨 Remap ]`** toolbar button (available in both standard split and maximized viewports) to launch the `BlueprintPaletteRemapModalScreen`.
- **Selective Block Replacement & Air Erasure**:
  - The modal analyzes all non-air blocks present in the blueprint and lists unique block types with quantities and visual swatches.
  - Clicking any entry opens the searchable `BlockPickerModalScreen` to choose a new target block, or erase blocks completely into `minecraft:air`.
  - Directional properties (stairs, slabs, logs, pillars, fences) are transferred cleanly between compatible block types via `transferBlockStateProperties`.
  - Air-erased blocks are omitted from the resulting blueprint data, automatically re-normalizing the bounding box and dimensions.
- **Save Choice Modal (`BlueprintSaveChoiceModalScreen`)**:
  - **`[ 💾 Overwrite ]`**: Updates the selected blueprint file on disk and in memory in-place, synchronizing the changes to server and clients immediately.
  - **`[ 📋 Save as Copy ]`**: Prompts the player to enter a new name for a derivative blueprint. Upon saving, the copy is saved as a new file at index 0 (Slot 1 on Page 1) and armed on the held Command Scepter stack.
  - **Clean Screen Transitions**: Dismissing or cancelling returns directly to the 3D explorer with camera angles and pan coordinates preserved.

### 27.6 Zero-Lag Large Structure 3D Mesh Rendering Engine (`BlueprintMeshCache`)

- **High-Performance Mesh Pre-Caching**:
  - Large captured structures (such as entire villages, fortresses, or cathedral complexes with 10k–50k+ blocks) previously suffered frame rate drops due to per-frame occlusion scanning and thousands of per-frame heap allocations.
  - The 3D viewer now compiles an immutable pre-culled mesh (`BlueprintMeshCache`) once upon blueprint selection, discarding internal solid-to-solid faces upfront.
- **Zero-Allocation Primitive Depth Sorting**:
  - Replaces per-frame boxed collections and `ProjectedFace` heap allocations with a reusable primitive `long[] sortBuffer` sorted via native `Arrays.sort(...)`.
  - Distance values and face indices are packed into 64-bit primitive integers, eliminating garbage collection pressure and providing smooth 60+ FPS navigation even on massive mega-structures.
- **Card Title & Dimensions Separation (`CardSlotButton`)**:
  - Fixed vertical text overlap where card titles collided with dimension and block count subtitles.
  - `CardSlotButton` suppresses vanilla button text centering, cleanly rendering the blueprint title at `cardY + 5` and block dimensions/counts at `cardY + 18`.

### 27.7 Long-Range Container Logistics & Sub-Millisecond Chunk Querying

- **Expanded Village-Wide Storage Radius (`128×64`)**: Builder minions search nearby chests, barrels, shulkers, and compatible modded storage across an expanded `128`-block horizontal and `64`-block vertical radius (`VILLAGE_CONTAINER_SEARCH_RADIUS = 128`, `VILLAGE_CONTAINER_VERTICAL_RADIUS = 64`) to acquire required building blocks or deposit excess inventory.
- **Sub-Millisecond Chunk-Level Block Entity Scanning**: Instead of iterating through over 130,000 individual `BlockPos` coords, queries chunk block entities directly via `world.getWorldChunk(...).getBlockEntities()`, maintaining sub-millisecond execution times and zero server tick lag.

### 27.8 Autonomous Minion Roaming on Patrol Route Deletion

- **Decoupled Patrol Dismantle**: When a patrol route is deleted (`deleteRoute` in `PatrolRouteManager`), assigned minions are cleanly unbound (`setPatrolRouteId(-1)`), have sitting and guard anchors cleared (`setSitting(false)`, `setGuardAnchorPos(null)`), and have active navigation halted.
- **Immediate Free Roaming**: Minions immediately switch to autonomous ambient wandering (`WanderAroundFarGoal`) instead of freezing or remaining locked in a stationary holding position.

### 27.9 Custom Blueprint Direct Renaming & Uncluttered Action Bar Architecture

- **Direct In-Viewer Blueprint Renaming (`[ ✏ Rename ]` / `[R]`)**:
  - Commanders can rename any custom-captured or derivative blueprint directly from within `BlueprintExplorerScreen` without re-capturing the structure in the world.
  - Clicking the **`[ ✏ Rename ]`** button or pressing **`[R]`** while browsing custom blueprints opens a centered glassmorphic rename dialog (`240x104`) at `z=400` with dark styling (`#141E2B`), cyan glowing border (`#00E5FF`), and prefilled `TextFieldWidget` (up to 64 characters).
  - Validation blocks empty or blank names, providing warning note block bass audio cues, while successful saves play an amethyst chime (`BLOCK_AMETHYST_BLOCK_CHIME`), dispatch `CreateCustomBlueprintPayload`, update `BlueprintRegistry`, synchronize the held Command Scepter, and refresh the catalog.
- **Catalog Browsing Order Preservation**:
  - Unlike brand-new captures that prepend to Slot 1, renaming an existing blueprint retains its exact slot index in `customBlueprints` and `BlueprintRegistry`, preventing the catalog from shifting under the player while browsing.
- **Ergonomic, Uncluttered Button Architecture**:
  - Resolves UI crowding in the 238px split-pane right column by elevating **`[ ✏ Rename ]`** into the Specifications Card header (`vpX + vpW - 58, specY + 3, 52, 14`) directly beside the title it modifies.
  - Leaves the bottom toolbar strictly dedicated to 5 spacious, full-word action buttons with 2px margins:
    - **`[ ✔ Select ]`** / **`[ ✖ Unselect ]`** (62px)
    - **`[ 🎨 Remap ]`** (52px)
    - **`[ 📋 BOM ]`** (42px)
    - **`[ 🗑 Del ]`** (38px)
    - **`[ Close ]`** (36px)
  - In maximized / fullscreen mode, seamlessly integrates **`[ ✏ Rename ]`** into the wide 376px bottom action bar alongside Select/Unselect (64px), Remap, BOM, Del, and Close with generous spacing.

---

## 28. Minion Tactical Sneaking & Overhead Stealth

```
                                [Commander Sneaking (Shift)]
                                             │
                       ┌─────────────────────┴─────────────────────┐
                       ▼                                           ▼
             [Selected Minions]                           [Unselected Minions]
             • Automatically Crouch                       • Maintain Normal Posture
             • EntityPose.CROUCHING                       • Standard Pacing
             • Stealth Speed (0.65D)                      • Standard Badges Visible
             • Suppress Name Tags
             • Suppress Overhead Badges
             • Escorts Crouch with Leader
```

### 28.1 Synchronized Commander Sneaking & Squad Posture

- **Selection-Coupled Stealth**: When a commander crouches (`Shift`), all currently selected minions (`isSelected() == true`) immediately mirror the posture by entering sneaking pose (`setSneaking(true)` and `setPose(EntityPose.CROUCHING)`).
- **Squad Escort Inheritance**: Squad members escorting a designated Squad Leader actively observe their leader's posture: when the leader sneaks, all subordinate escorts synchronize into sneaking pose.
- **Client Prediction with Authoritative Server Sync**: Evaluated in `MinionEntity.tick()` on both sides—the commander's client immediately triggers crouching animations with zero network latency, while server ticks authoritatively synchronize tracked entity flags (`FLAGS` and `POSE`) to all observing players across multiplayer.
- **Posture Conflict Exemptions**: Sitting minions (`isSitting()`), actively building workers (`isActivelyBuilding()`), and builders flying in 3D Arcane Levitation are strictly exempted from crouching to maintain building kinematics and sitting postures.

### 28.2 Complete Name Tag & Overhead Badge Stealth Suppression

- **Name Tag Occlusion**: Overrides `hasLabel` and `renderLabelIfPresent` in `MinionEntityRenderer` to return `false` and abort rendering while an entity is sneaking or in crouching pose (`isInSneakingPose()`). Both default and custom nametags are completely invisible.
- **Overhead Crest Badge Suppression**: `MinionOverheadBadgeFeatureRenderer.render()` immediately aborts if `entity.isSneaking() || entity.isInSneakingPose()`. Squad channel banners, tactical role crests, status text (such as `[HOLD]` or `[Stationed]`), and real-time health heart bars are suppressed completely, providing tactical stealth when sneaking through hostile territory or around enemy players.

### 28.3 Stealth Creep Pacing

- **Matching Crouch Speed**: `MinionFormationFollowGoal` and `MinionFollowLeaderGoal` reduce cruising speed to `0.65D` (stealth creep) when sneaking, perfectly matching the commander's crouching pace without jostling or overrunning the leader.
- **Dynamic Catch-Up March**: If sneaking minions fall farther than 8 blocks behind their station (`distToOwnerSq > 64.0D`), they temporarily march at `1.15D` to close the gap while remaining crouched, seamlessly dropping back to `0.65D` upon rejoining formation.

---

## 29. Sovereign Barrier Mode & Protective Defense Perimeters

The **Sovereign Barrier Mode** (`BuildingMode.BARRIER`) is a defensive territory governance system allowing commanders to establish polygonal boundaries (`BarrierZone`) around villages, bases, farmlands, and player-constructed architecture. Sealed barrier zones protect interior terrain and flora from autonomous minion harvesting while preserving full tactical mobility:

```
                                            [BUILD (BARRIER) Mode]
                                                      │
                    ┌─────────────────────────────────┴─────────────────────────────────┐
                    ▼                                                                   ▼
       [Left-Click: Primary Action]                                        [Right-Click: Secondary Action]
 • Ground / Blocks: Place Point 1..N                                 • Targeted Waypoint: Remove clicked node
 • Confirmed Waypoint: Extend barrier                                • Non-Waypoint / Air: Open Seal Modal
 • Snap to Point 1: Close loop & Seal                                  (Strictly requires ≥ 2 waypoints)
 • Cmd/Ctrl + Left-Click: Reset Draft                                • Shift + Right-Click: Open Command Hub
```

### 29.1 Defensive Purpose & Autonomous Harvesting Immunity

- **Zero Accidental Harvesting**:
  - Builder minions in Survival mode will **never** fell trees, quarry natural stone, scoop water, or break blocks inside any protected barrier zone during autonomous resource gathering.
  - Prior to selecting candidate blocks for felling or mining, `MinionHarvestingHelper` checks `BarrierManager.isProtectedBlock(world, pos)`. If the target position falls within any confirmed barrier perimeter, it is rejected immediately.
- **Automated Agro-Forestry Plants Outside Barriers**:
  - When builder minions require timber for blueprint construction, `findPlantingPosition` filters candidate spots through `isProtectedBlock`.
  - Builder minions strictly plant saplings and fell trees **outside** sealed barrier perimeters in the wild, leaving village grounds, decorative trees, and public parks inside the perimeter untouched.
  - **Whole-Tree 3D BFS Felling & Planted Canopy Cleanup (`MinionWorldGatheringHelper.fellLog`, `MinionTreeFellingHelper`)**: When builder minions automatically harvest wild trees or bonemealed saplings during blueprint construction (never during quarry/area mining), `fellLog()` performs a bounded **26-neighbor 3D BFS flood-fill** (up to `160` logs, `±7` horizontal blocks from the trunk base, `±40` vertical span) matching only the starting tree's wood family (vanilla, Nether stems/hyphae, stripped, and modded logs). Clears entire **2×2 trunks**, **diagonal/branching canopies**, and **tall trees > 24 blocks** with zero floating logs left behind, while passing the active `ConstructionSession` into `isProtectedBlock` and skipping lava-adjacent logs on every node so barriers, active/completed blueprints, and neighboring different-species trees remain untouched. For **trees planted & bonemealed by minions** in agro-forestry, `MinionTreeFellingHelper.clearPlantedTreeLeaves()` also runs a bounded 6-neighbor BFS (depth `<= 6`, matching vanilla leaf-decay reach, cap `320` blocks) seeded from the removed logs to clear non-persistent leaves (`#leaves`, `#wart_blocks`, `shroomlight`), collecting drops without spending axe durability while skipping player-placed persistent hedges, barriers, blueprints, and lava-adjacent blocks.
- **Unrestricted Tactical Mobility & Combat**:
  - **Follow Mode**: Minions walk, run, and cross barrier perimeters freely alongside their commander without physical obstruction.
  - **Hold Mode**: Minions hold positions normally anywhere inside or outside the barrier.
  - **Patrol (Pathway) Mode**: Minions patrol routes, guard gates, and follow waypoints inside, along, or across barrier borders without restriction.
  - **Combat / Defense**: Minions engage hostiles, fire arrows, and heal allies across barrier zones seamlessly.
- **Explicit Task Exceptions**: Minions can only modify blocks inside barrier perimeters if explicitly commanded by the player via **Mining Mode** (`MINE`), **Blueprint Construction**, or **Area Fill Mode** (`AREA`).

### 29.2 Polygonal Multi-Node Boundaries & Point-in-Polygon Raycasting

- **Arbitrary $N$-Point Polygons**:
  - Unlike rigid 2-point rectangular boxes, Barrier mode supports an arbitrary sequence of $N$ boundary points (`Point 1, 2, 3... N`) to hug organic village borders, hills, rivers, and walls.
- **Point-in-Polygon (Jordan Curve) Containment (`BarrierZone.containsBlockPos`)**:
  - Interior containment is evaluated using horizontal ray-casting on the X/Z plane:
    - Counts ray-edge intersections along the positive X direction from the query point.
    - An odd intersection count indicates an interior point.
    - Includes a 1-block perimeter edge tolerance so boundary walls are fully protected.
- **Generous 256-Block Vertical Coverage**:
  - Perimeters automatically span from deep underground/bedrock (`minY = clickedY - 64`) up to 256 blocks above (`maxY = clickedY + 256`), providing comprehensive vertical protection by default.

### 29.3 Unified Barrier Mode Controls

- **Left-Click (Primary Action: Place / Extend / Seal)**:
  - **Set Sequential Waypoints**: Left-clicking solid ground/blocks adds a perimeter waypoint (`Point 1, 2, 3... N`) to the active draft. Nodes are anchored directly on top of the clicked block face (`world.getBlockState(clickedPos).isReplaceable() ? clickedPos : clickedPos.offset(side)`).
  - **Dynamic Crosshair Ghost Tether**: A golden vector line tethers dynamically from the last placed node to your crosshair, previewing the next perimeter wall before clicking.
  - **3-Option Barrier UI Mode & 3-Mode Storage Access (`Off` / `Take-Only` / `Lock`)**: Opening `BUILD -> BARRIER` renders **Green** wireframes on nearby open containers (`OPEN`, `32m`), **Amber** wireframes + `[📥 Take Only]` badges on `TAKE_ONLY` containers, and **Red** wireframes + `[🔒 Locked]` badges on `LOCKED` containers (`ProtectedStorageManager`). The Barrier UI (`CommandScepterScreen` and `BarrierOverviewModalScreen`) provides **3 explicit mode option buttons** (`[ 🔓 Off ]` to place, move, remove, and seal Barrier waypoints normally on non-container blocks while Left-Clicking a storage container directly turns it **`OPEN` (Green)** via `ToggleProtectedStoragePayload(pos, 0)` without placing a waypoint on top of the chest, **`[ 📥 Take-Only ]`** to pause barrier edits and Left-Click containers between `TAKE_ONLY ↔ OPEN`, and **`[ 🔒 Lock ]`** to pause barrier edits and Left-Click containers between `LOCKED ↔ OPEN` via `ClientProtectedStorageTracker.ChestInteractMode` + `ToggleProtectedStoragePayload(pos, targetModeOrdinal)`), while **Right-Click** keeps opening chests normally (per-row quick-cycle buttons inside `BarrierOverviewModalScreen` still step `Open -> Take-Only -> Locked -> Open`). Double chests auto-pair across both halves, autonomous chest deployment (`deployAutonomousChest`) never fuses onto `TAKE_ONLY`, `LOCKED`, or item-filtered single chests (`isRestrictedForAutoMerge`), legacy NBT locks load safely as `LOCKED`, and `MinionInventoryStorageHelper` enforces `isAccessibleStorage` (withdraw) vs `canStoreInStorage` / `canStoreItemInStorage` (deposit across Builders & Miners) everywhere while strictly excluding Furnaces, Hoppers, Dispensers, and Droppers.
  - **In-World Per-Chest Item Filtering & Custom Saved Presets (`Cmd/Ctrl + Left-Click`, `ChestItemFilterModalScreen`, `ClientChestPresetManager`, `ChestPresetTitleModalScreen`, `SetStorageFilterPayload`)**: While in `BUILD -> BARRIER` (regardless of whether `Off`, `Take-Only`, or `Lock` is active), **`Cmd/Ctrl + Left-Click`** on any vanilla storage container (Chest, Trapped Chest, Barrel, Shulker Box) or Fabric Transfer API modded storage block (up to `96m` camera raycast, validated within `128m` command range) opens the crisp unblurred **`ChestItemFilterModalScreen`** (`408×284`) without breaking the chest or resetting barrier nodes (meanwhile, `Cmd/Ctrl + Left-Click` away from containers resets barrier draft nodes only when `Off` is active, remaining disabled in `Take-Only` / `Lock` modes). Players can browse all registered items grouped into **World Sections** (`🌍 Overworld`, `🔥 The Nether`, `✦ The End`, `◈ Modded / Other` — reusing `MinionTargetFilterModalScreen.WorldSection`, with a pinned **`✔ Selected`** group at the top when no search query is active), search across all registered items, toggle `[✔ Allowed (N)]`, apply 5 strictly curated category presets (**`Ores`**, **`Stone`**, **`Wood`**, **`Tools`**, **`Food`** — with `Drops` removed, toxic foods like `Rotten Flesh`/`Spider Eye`/`Poisonous Potato`/`Pufferfish` & seeds excluded from `Food`, soil/gravel/infested/creative-only `reinforced_deepslate`/single `nether_brick` excluded from `Stone`, armor/skulls/heads/swords/shields excluded from `Tools`, `petrified_oak_slab` excluded from `Wood` while including all bamboo blocks/mosaic, crimson/warped stems & hyphae, trapdoors, gates, signs, and boats, and mineral/raw storage blocks included in `Ores`), create and reuse **up to 64 custom titled presets** via **`[ 💾 Save ]`** (`ChestPresetTitleModalScreen` — whitespace-normalized `<= 28`-char titles, reserved built-in protection, case-insensitive overwrite/update promotion, paginated `◀`/`▶` `[ ★ Name ]` pills, searchable by title or included item name/ID in **`[ 🔍 Presets ]`** / `ChestPresetSearchModalScreen` with live **`✔ Applied`** status indicators (`ClientChestPresetManager.isPresetApplied`), confirmation dialog or `Shift+Click [✕]` delete, safe skipping of uninstalled mod IDs, persisted locally to `config/sovereign-chest-presets.json` across worlds & servers), click server-authoritative **`[📦 Match Chest]`** (reads both halves of unopened double chests and modded storage even on `Locked` containers via `getRawVanillaContainerInventory` / `ModStorageCompat.countItemsInStorage` and populates your checkbox preview without saving until **`[✔ Apply]`**), clear filters back to allow-any, or save up to `256` unique allowed items per container (`ProtectedStorageManager.setContainerItemFilter`, persisted under `"Filters"` in `sovereign_protected_storage.dat` with full backwards compatibility). Applying a non-empty item filter (`Apply`) automatically transitions your `LOCKED` or `TAKE_ONLY` access mode on that container (and paired double-chest half) to `OPEN` (Green) so minions can immediately store the allowed items, while clearing a filter back to allow-any preserves existing lock/take-only states and toggling `TAKE_ONLY` / `LOCKED` afterward preserves saved filters; filters restrict **deposits only** (withdrawals work normally on `OPEN` and `TAKE_ONLY` chests). Every minion deposit path (`checkAndDepositExcessMaterials`, `depositStackIntoNearbyContainer`, `offloadMinedItemsToStorages`, `maintainInventoryHygiene`, and `findNearbyChestWithSpace`) uses **2-pass prioritized routing** (`tryDepositStackIntoPrioritizedStorages`): Pass 0 deposits into matching filtered `OPEN` chests first, and Pass 1 falls back to unfiltered `OPEN` chests only when no matching filtered chest has space. Filtered containers render a **Cyan** outer wireframe halo and `⚙ N` badge suffix in `BarrierHologramRenderer`, and sync live (`SyncProtectedStoragePayload`) into `CommandScepterScreen`, `BuildModeControlsHudRenderer`, and `BarrierOverviewModalScreen` (`onStorageSyncUpdated`, per-row `[ ⚙ ]` edit button, and item-name search).
  - **Direct Floating Box Raycasting & Move/Merge**: Left-clicking and Right-clicking raycast directly against 3D waypoint `Box` volumes (`ClientBarrierTracker.raycastBestNode`), allowing floating sky waypoints to be moved, extended, merged, or removed cleanly even without solid terrain behind them.
  - **Close & Seal Perimeter**: Left-clicking Point 1 or any waypoint while drafting snaps the circuit closed with a vibrant pulsing emerald beacon (`§a✦ [ Left-Click to Close & Seal ] ✦`) and immediately opens the `BarrierConfirmModalScreen`.
  - **`Cmd/Ctrl` + Left-Click on Non-Container (`[ ✔ Off ]` Only)**: Clears all unsealed draft waypoints (works in open air via `MouseMixin`; disabled when `[ 📥 Take-Only ]` or `[ 🔒 Lock ]` is active).
- **Right-Click (Removal & Modal Trigger)**:
  - **Remove Specific Node**: Right-clicking any targeted barrier waypoint (pending or confirmed) deletes **only that specific clicked node**, preserving all other connected waypoints.
  - **Open Seal Modal**: Right-clicking on **anything else** (regular ground terrain, interior land, solid blocks, or open air) opens the **Confirm Sovereign Barrier Modal** **strictly when at least 2 waypoints have been placed down**. If 0 or 1 waypoints exist, right-clicking non-waypoints does nothing until the second waypoint is placed down.
  - **Shift + Right-Click**: Opens the Command Hub GUI.

### 29.4 100% Uncluttered Clean Interior (Zero Center Monuments/Pillars)

- **Pure Outer Perimeter Visualization (`BarrierHologramRenderer`)**:
  - Sealed barriers visualize exclusively along their outer perimeter wireframe (`RenderLayer.getLines()`) and hovering billboard tags above boundary waypoints (`[ Barrier 1 #1 ]`, `[ Barrier 1 #2 ]`, etc.).
  - Two strict sequential rendering passes: Pass 1 renders all lines and wireframes in a continuous buffer; Pass 2 renders waypoint billboard badges and text via `TextRenderer`.
- **Mode-Specific Visual Isolation**:
  - Barrier visuals (perimeter wireframes, laser columns, ghost lines, and waypoint billboard tags) are rendered **exclusively while actively in `BUILD (BARRIER)` mode** with the Command Scepter held.
  - Switching to any other mode (`MINE`, `PATROL`, `ASSAULT`, `RALLY`, `DESIGN`, or `BUILD` with `BLUEPRINT` / `AREA` sub-modes) or unequipping the scepter immediately suppresses 100% of barrier rendering, keeping the world completely clear of barrier visuals unless specifically managing barriers.
- **Zero Middle Obstructions**:
  - Completely free of central pillars, laser lines, center ground boxes, center titles, or sky crests.
  - Village squares, streets, and courtyards remain completely open, unobstructed, and aesthetically pristine.

### 29.5 Barrier Dashboard, Dynamic Naming & Defunct Barrier Purging

- **Naming Input Field (`BarrierConfirmModalScreen`)**:
  - The confirmation dialog includes an interactive text field to name each barrier upon sealing (e.g. `Main Citadel`, `Oak Orchard`, `Castle Courtyard`).
- **Barrier Dashboard in Command Hub (`CommandScepterScreen`)**:
  - In `BUILD (BARRIER)` mode, the GUI displays a paginated list of all confirmed barriers with their names, waypoint counts, and coverage specs.
  - **One-Click Deletion (`[ ✕ ]`)**: Permanently removes the entire barrier and all its nodes in one click.
  - **Rename, Seal & Manage Overview Modals (`BarrierEditModalScreen`, `BarrierConfirmModalScreen`, `BarrierOverviewModalScreen`)**: Crisp unblurred (`renderBackground` override) modals with visible-glyph-trimmed/wrapped text (`trimStyledText`) strictly inside card margins; **`[ ✎ ]`** opens `BarrierEditModalScreen` to rename or delete any existing barrier and inspect its bounds, while **`[ ⚙ Manage ]`** opens `BarrierOverviewModalScreen` (`448×256`, titled **`Barriers & Storage Manage`**) with a live search bar (`name`, container type, filtered item names/IDs, `drain`, or either half's `x y z` coordinates) and `All | Zones | Locked | Take-Only | Open | Draft` tabs to inspect and manage sealed barriers, pending nodes, deduplicated locked/take-only/filtered/drain containers (showing `Protected Storage (Unloaded)` / `Filtered Storage (Unloaded)` when outside client chunk radius), nearby open chests (`Within 32m`), per-row **`[ ⚙ ]`** Chest Filter buttons (where the **`[ 🪣 Drain ]`** toggle, **`[ 💾 Save ]`**, and **`[ 🔍 Presets ]`** saved-preset search modal `ChestPresetSearchModalScreen` live in `ChestItemFilterModalScreen`), and the dedicated **`[ ✦ Organize ]`** footer button synced live from server state.
  - **Chest Drain & Builder/Auto Storage Organization (`StorageOrganizeManager`, `MinionOrganizeGoal`, `ToggleDrainStoragePayload`, `OrganizeStoragePayload`, `SyncOrganizeStatusPayload`)**:
    - **Per-Chest Drain Toggle (Chest Filter Modal Only)**: Eligible `OPEN` (unfiltered or item-filtered) and `TAKE_ONLY` containers—including **Shulker Boxes**—(excluding `LOCKED` containers) can be marked **Drain** via the **`[ 🪣 Drain ]`** button inside `ChestItemFilterModalScreen` (`ProtectedStorageManager.toggleContainerDrain`, persisted under `"Drains"` in `sovereign_protected_storage.dat`, displaying a **`• 🪣 Drain`** tag, **`Edit Filter / Drain`** / **`Filter / Edit Drain`** hover hint, and a subtle downward animated 3D wireframe funnel icon centered on top of the chest in `BarrierHologramRenderer`). Marking a chest `LOCKED` automatically clears Drain, while applying or editing an item filter preserves Drain. In multiplayer, `Drain` and item-filter routing are scoped per owner (`StorageOrganizeManager` skips chests filtered by another player, `canStoreItem` / `tryDepositStackIntoPrioritizedStorages` / `findNearbyChestWithSpace` never dump foreign items into another player's filtered chest or sealed barrier, and `ModNetworking` blocks foreign lock/filter/match-contents/drain actions inside another player's sealed barrier while keeping `LOCKED`/`TAKE_ONLY` enforced globally).
    - **Dedicated Organize Button & Routing Matrix**: Clicking **`[ ✦ Organize ]`** inside `BarrierOverviewModalScreen` dispatches idle `BUILDER` and non-patrolling/non-combat `AUTO` minions within `96m` (cleanly waking sitting/anchored/escort idle units, promoting `AUTO` units immediately to `BUILDER`, and enabling **3D Arcane Levitation + `noClip` wall-phasing** via `steerThroughAirAndWalls`, `isPhasingBlocks()`, fall/drowning/`IN_WALL` immunity, `ensureClearOfSolidWall` safety, and smooth `tickGentleDescent` landing just like Build/Mine mode) to first offload all food items (`DataComponentTypes.FOOD`), torches/lanterns (`TORCH`, `SOUL_TORCH`, `LANTERN`, `SOUL_LANTERN`), and non-gear resources from their own 9-slot backpacks (`MinionInventoryStorageHelper.isOrganizeOffloadableBackpackItem`, strictly preserving weapons, armor, tools, shields, ammo, buckets, and scepter/grenades) and then sort nearby containers (`32m` horizontal / `32m` vertical, including **Shulker Boxes** as both sources and destinations while preventing Shulker-Box items from nesting inside another Shulker Box, and excluding `LOCKED` containers):
      1. **Drain containers** (including filtered `OPEN` Drain chests) empty all items into matching non-Drain filtered `OPEN` chests first, falling back to non-Drain unfiltered `OPEN` chests (and never acting as an Organize destination).
      2. **Filtered non-Drain `OPEN` containers** retain allowed items and eject any disallowed items into matching non-Drain filtered `OPEN` chests or non-Drain unfiltered `OPEN` chests.
      3. **Unfiltered non-Drain `OPEN` containers** export items matching a non-Drain filtered `OPEN` chest whenever that destination has room.
      4. **Full-Destination, Unreachable-Chest & No-Chest-Spawn Safety**: Destination capacity (including concurrent multi-minion slot reservations) is verified before moving; if a filtered chest is full, builders skip it and continue sorting items that do have room, leaving unplaceable items in place without deploying or crafting new chests, and excluding containers after navigation stalls (`StorageOrganizeManager.markSourceUnreachable`).
    - **Strict Build/Mine Gate, Immediate Post-Finish Unlock, `Cmd/Ctrl + R` Cancellation & Instant Preemption**: **`[ ✦ Organize ]`** is disabled while any active build or mining session is actively running (`ConstructionManager.hasNonStalledActiveSessionForOwner`, treating completed sessions as non-blocking immediately), unlocks live as soon as mining or blueprint builds complete (`completeSession` calls `StorageOrganizeManager.syncBlockedStatusToOwner`), refreshes server status automatically on `[ ⚙ Manage ]` open and `[ ↻ Scan ]` (`QueryOrganizeStatusPayload`), and remains usable if placed blueprints are parked in `awaitingResources` with builders roaming. Containers inside the player's own Sovereign Barrier remain fully organizable (`BarrierManager.isPositionProtectedByOtherOwner`), while foreign players' barriers stay protected. If a build or mining session starts (or wakes up) mid-Organize—or if the player triggers **`Cmd/Ctrl + R` Emergency Citadel Call**—`StorageOrganizeManager.cancelForConstructionStart` / `cancelForRetreat` immediately cancels the Organize pass, clears wall-phasing/levitation safely (`ensureClearOfSolidWall`), and returns carried mid-trip items cleanly back to unlocked source containers, nearby Open storage, minion backpack, or world drop (`dropStack`) fallback if full, requiring the player to click **Organize** again later.
- **Defunct Barrier Automatic Cleanup**:
  - If a barrier's waypoint count drops below 2 after removing nodes, it is automatically purged from `BarrierManager` and `ClientBarrierTracker`, preventing ghost 1-node barriers from persisting in the world or GUI.

### 29.6 World Save Persistence & Network Synchronization

- **Persistent State (`BarrierPersistentState`)**:
  - Barrier zones persist across world restarts and dimension transfers via `data/sovereign_barrier_zones.dat`.
  - Automatically loads and synchronizes with clients on player connection.
- **Fabric Networking API Synchronization**:
  - `SyncBarrierZonesPayload`: S2C packet streaming all confirmed barrier zones to connecting clients.
  - `ModifyBarrierZonePayload`: C2S packet handling zone creation, removal, and renaming (`RENAME_ZONE`, `REMOVE_ZONE`).

---

## 30. Sequential Job Queueing, Overlapping Task Gating & Multiblock Sanitation

### 30.1 Non-Blocking Sequential FIFO Job Execution & 30-Second Stall Roaming

- **Non-Blocking FIFO Dispatcher (`ConstructionManager.findNearestSessionForMinion`)**:
  - Across all modes (`BLUEPRINT` construction, `AREA` volumetric fill, and `AREA` quarry mining), builders prioritize active non-overlapping sessions in earliest-created FIFO order whenever work is possible.
  - **Missing-Material Fallback**: If an older Survival blueprint runs out of required materials (all remaining ready tasks hit `deficiencyCooldown`), builders automatically advance to the next oldest **non-overlapping** blueprint/job that *does* have workable blocks instead of deadlocking the queue.
  - **30-Second Wait-Then-Roam & Automatic Wake-Up (`ConstructionSession.RESOURCE_WAIT_BEFORE_ROAM_TICKS = 600L`)**: When no other blueprint has workable blocks, builders wait up to **30 seconds** at the stalled site for materials; if none arrive, the session enters `awaitingResources` (preserving its red missing-resource wireframe and HUD card) while builders gently descend to solid ground and roam freely. Every `40` ticks (`2s`), `ConstructionManager.tickStalledBuildSessions` checks nearby chests (`48m`) and minion backpacks (`64m`) and automatically wakes builders back up as soon as required blocks (or newly arrived crafting ingredients) appear.
- **Unfinished Blueprint Modal (`UnfinishedBlueprintModalScreen`, `ManageConstructionSessionPayload`, `SyncConstructionSessionDetailPayload`)**:
  - In `BUILD -> BLUEPRINT` with **`[ ✖ Unselect ]`** (no blueprint armed), or anytime in **`BUILD -> AREA`** when aiming directly at an active unfinished blueprint or area build's red missing-resource cell or bounding box (clicking anywhere else in `AREA` submits your selected `Pos1`/`Pos2` area as normal, and vanilla chests/doors pass through when unselected), right-clicking opens the unblurred **`UnfinishedBlueprintModalScreen`** (`348×232`) showing live progress, stall countdown, and per-item chest availability alongside **`[ ▶ Continue ]`** (resumes immediately), **`[ ✕ Cancel Build ]`** (removes the hologram while preserving all already-placed blocks), and **`[ Back (Esc) ]`** (leaves everything untouched). Starting an area build clears `Pos1`/`Pos2` on both client and server scepters so stale corners cannot resync.
- **3D Bounding Box Proximity (`getSquaredDistanceToSession`)**:
  - Proximity is computed against the full 3D bounding box rather than just the anchor point, ensuring subterranean mining quarries extending deep underground ($\le 128$ blocks from surface) remain cleanly accessible.

### 30.2 Overlapping Job Gating & Whole-Job Completion Guarantees

- **Spatial Intersect Blocking (`isBlockedByOverlappingOlderSession`)**:
  - When a commander stages a new job that geometrically intersects (`thisBox.intersects(olderBox)`) with an older active job belonging to the same owner, the newer session is strictly locked.
  - `ConstructionManager.findNearestSessionForMinion()` skips blocked sessions during candidate discovery, and `ConstructionSession.claimNextTask()` rejects task claims if blocked.
  - **Whole-Job Guarantee**: Minions are strictly barred from touching the newer overlapping job until the older job reaches 100% completion as a whole. This eliminates partial build/mine interleaving, preventing scenarios where minions build inside an unmined quarry or mine blocks placed by an active blueprint.
- **Quarry Exclusion from Historical Buildings**:
  - `ConstructionManager.completeSession()` inspects `!session.isDismantle()`, ensuring cleared mining quarries are not recorded in `constructedStructureBounds`.

### 30.3 Zero-Hitch Mid-Air Transition Between Blueprint & Mining

- **Same-Tick Seamless Chaining (`tryClaimTaskOrChainNextSession`)**:
  - Upon placing or mining the final block of a session, minions evaluate `tryClaimTaskOrChainNextSession()`. If the current session completed or became inactive, it immediately clears the session reference and searches for the next queued session within the exact same server tick.
  - Minions transition directly from blueprint placement to quarry excavation (or vice versa) in mid-air with zero 1-tick downward glide, zero premature weapon-swapping stutter, and zero velocity drops.
  - Tools and held items dynamically swap (e.g. from blueprint blocks to pickaxes) while Arcane Levitation smoothly redirects flight paths to the new task coordinates.

### 30.4 Multiblock Bed Sanitation & Paired Completion

- **Root Cause of "Bed is Occupied" Bug**:
  - In vanilla Minecraft, `BedBlock.OCCUPIED` is a `BooleanProperty`. When blueprints captured beds from worlds where villagers or players had slept, `OCCUPIED=true` was captured into the blueprint data.
  - When minions constructed the bed, it was placed with `occupied=true`. Right-clicking the bed caused vanilla's `BedBlock.onUse` to see `occupied=true` and immediately reject the player with `"This bed is occupied"`.
- **4-Point Automatic Sanitization**:
  1. `BlueprintBlock` compact record constructor forces `BedBlock.OCCUPIED = false`.
  2. `StructureBlueprint.captureBlocks()` forces `BedBlock.OCCUPIED = false`.
  3. `StructureBlueprint.transferBlockStateProperties()` sanitizes `BedBlock.OCCUPIED = false`.
  4. `MinionBuildGoal.placeBlueprintBlock()` forces `OCCUPIED = false` on both `HEAD` and `FOOT` states.
- **Paired Multiblock Auto-Completion**:
  - In `ConstructionSession.completeTask()`, completing either half of a bed block automatically completes its paired partner across both `BUILD` and `DISMANTLE` modes, preventing duplicate passes and desynchronized multi-block states.

---

## 31. Advanced Combat Queuing, Survival Logistics, Escort Continuity & Aquatic Engineering

### 31.1 Clustered Multi-Target Attack System & Non-Interrupting Target Chaining (`CommandScepterItem`, `MinionEntity`)

- **Area-Wide Assault Queuing**:
  - Right-clicking any hostile mob with the Command Scepter targets the clicked mob as primary focus and automatically queries all nearby clustered hostiles within a 16-block radius (`clusterBox.expand(16.0D, 8.0D, 16.0D)`).
  - Populates each attacking minion's assault queue (`setAssaultTargets(fullAssaultQueue)`) so minions eliminate the primary target and smoothly chain through every queued enemy in sequence.
- **Non-Interrupting Multi-Click Target Chaining (`addAssaultTargets`)**:
  - If the commander right-clicks additional hostile mobs while minions are already engaged in active combat, units do **not** abruptly drop their current target or reset their combat AI.
  - The newly clicked targets and their surrounding clusters are seamlessly appended to the ongoing queue (`minion.addAssaultTargets(fullAssaultQueue)`).
  - Combat minions finish eliminating their active target first, then immediately pivot to the newly targeted enemies in smooth sequence.
- **Visual Feedback & Action Bar Notification**:
  - Displays sweeping lock-on particles around the primary target, subtle linkage sparks on secondary targets, and an action bar confirmation: `Minions targeting cluster: N hostile(s) queued!`.

### 31.2 Auto Mode Survival Mining Inventory Retention & Unified Builder Logistics (`MinionHarvestingHelper`, `MinionBuildGoal`, `ConstructionManager`)

- **Unified Survival Resource Retention**:
  - Minions operating in `AUTO` mode that assist in survival mining or dismantling sessions now retain all harvested stone, ores, dirt, and timber in their 9-slot backpack inventory, matching dedicated `BUILDER` behavior.
  - `MinionHarvestingHelper.checkAndDepositExcessMaterials` verifies that `AUTO` minions do not prematurely dump or offload their inventory when dynamically evaluating roles.
  - Overspill drops during block breaks share into `AUTO` minion inventories as valid recipients.
  - Upon session completion in `ConstructionManager.completeSession()`, `AUTO` minions offload their inventory into nearby supply chests or deploy autonomous chests only when appropriate, preventing scattered ground items.

### 31.3 Post-Build & Post-Mine Follow State & Escort Preservation (`ConstructionManager`, `MinionFormationFollowGoal`)

- **Formation Escort Continuity**:
  - If a minion was selected and actively following the player before helping with a construction or quarry session, it retains `isSelected() == true` upon session completion.
  - As soon as the final block is placed or excavated, `MinionFormationFollowGoal` immediately resumes formation escort, keeping the commander's personal guard intact without requiring manual re-selection.
- **Unselected Helper Stationing**:
  - Minions that were unselected helpers are stationed at structure perimeter waypoints or safe fallbacks and roam freely to guard the completed build site.

### 31.4 Recent Picked Blocks Sidebar Panel in Design Block Picker (`BlockPickerModalScreen`)

- **Sidebar Panel Integration**:
  - `BlockPickerModalScreen` expanded to 380px wide to house a dedicated **✦ Recent Picked** sidebar panel.
  - Displays up to 10 recently selected placeable blocks using an LRU cache.
- **1-Click Material Substitution**:
  - Selecting any block pushes it to the front of the recent blocks cache.
  - Commanders can click any recent block directly from the sidebar to instantly select and remap without typing search queries.
  - Includes item renderers, slot borders, hover highlights, and item tooltips.

### 31.5 Unrestricted Marine Flight & Underwater Construction Protections (`CommandScepterItem`, `BuildFlightManager`, `MinionEntity`, `MinionBuildGoal`)

- **Unrestricted Water Flight**:
  - Removed previous 5-block water depth limits; commanders in `BUILD` mode can fly freely over oceans, deep lakes, rivers, and water bodies of any depth.
  - Full support for underwater flight to survey submerged foundations.
- **Submerged Minion Construction & Breathing Immunity**:
  - Minions engaged in construction or levitation dynamically yield `SwimGoal` so they do not bob to the surface while working.
  - Air supply is continuously replenished (`setAir(getMaxAir())`) while building underwater, granting full drowning immunity.
  - Water fluid blocks are recognized as valid operational hover stations in `MinionBuildGoal`.

---

## 32. Builder Minion Survival Never-Stall Engine, Virtual Transformations & Palette Fallbacks

To ensure that builder minions operating in Survival mode achieve 100% completion of any architectural blueprint or area fill without deadlocking or stalling, the builder AI and resource harvesting subsystems (`MinionBuildGoal`, `MinionHarvestingHelper`, `ConstructionSession`, `ConstructionTask`, `BlueprintBlock`) implement an end-to-end survival autonomy pipeline:

### 32.1 Non-Block to Block Multi-Tier Supply Chains & Crafting Pipelines

Builder minions resolve complex, multi-tiered dependency chains transitioning seamlessly from raw non-block ingredients to intermediary components and final multiblock structural blocks:

- **Scholastic & Enchanter Supply Chain**:
  - **Reeds to Repertoire**: Autonomous harvesting of wild Sugar Cane $\to$ crafting into Paper ($3 \text{ Cane} \to 3 \text{ Paper}$) $\to$ combining Paper with Leather or Rabbit Hide into Books $\to$ crafting Wood Planks + Books into Bookshelves ($6 \text{ Planks} + 3 \text{ Books} \to 1 \text{ Bookshelf}$) $\to$ crafting into Lecterns (Bookshelf + 4 Wooden Slabs) or Chiseled Bookshelves (6 Planks + 3 Slabs).
  - Handles leather procurement through warrior hunting contracts or container scavenging.
- **Hydrated Concrete Processing**:
  - Combines harvested Sand, Gravel, and Dye into Concrete Powder ($4 \text{ Sand} + 4 \text{ Gravel} + 1 \text{ Dye} \to 8 \text{ Powder}$).
  - Autonomously hydrates Concrete Powder with nearby water (or carries water buckets) to solidify it into solid Concrete blocks before placing into structures.
- **Mud, Packed Mud & Adobe Brick Architecture**:
  - Combines natural Dirt with Water (using water bottles or buckets) to create Mud.
  - Mixes Mud with harvested Wheat into Packed Mud ($1 \text{ Mud} + 1 \text{ Wheat} \to 1 \text{ Packed Mud}$).
  - Crafts Packed Mud into Mud Bricks ($4 \text{ Packed Mud} \to 4 \text{ Mud Bricks}$), Mud Brick Stairs, Slabs, and Walls.
- **Advanced Redstone Machinery & Mechanisms**:
  - Synthesizes mechanical utility blocks: Hoppers (5 Iron Ingots + Chest), Pistons (3 Planks + 4 Cobblestone + 1 Iron Ingot + 1 Redstone Dust), Sticky Pistons (Piston + Slimeball), Observers (6 Cobblestone + 2 Redstone Dust + 1 Nether Quartz), Dispensers (7 Cobblestone + Bow + Redstone Dust), Droppers (7 Cobblestone + Redstone Dust), Redstone Lamps (Glowstone + 4 Redstone Dust), Target Blocks (Hay Bale + 4 Redstone Dust), Daylight Detectors (3 Glass + 3 Nether Quartz + 3 Wooden Slabs), Repeaters, and Comparators.
- **Apiculture, Honeycomb Waxing & Candles**:
  - Combines Honeycomb and String into Candles ($1 \text{ Honeycomb} + 1 \text{ String} \to 1 \text{ Candle}$), with dynamic dye tinting across all 16 color variants.
  - Combines Honeycomb with Copper blocks to craft Waxed Copper variants, preventing oxidation.
- **Atmospheric Decor, Lighting & Furnishings**:
  - Crafts Campfires (3 Sticks + 1 Coal/Charcoal + 3 Logs) and Soul Campfires (Soul Sand/Soil base).
  - Crafts Chains (2 Iron Nuggets + 1 Iron Ingot), Flower Pots (3 Clay Bricks), Item Frames (8 Sticks + 1 Leather), Glow Item Frames (Item Frame + Glow Ink Sac), and Armor Stands (6 Sticks + 1 Smooth Stone Slab).
- **Autonomous Wild Flora Foraging**:
  - Scans up to 32 blocks in the wild to gather natural botanical resources: Sugar Cane, Bamboo, Pumpkins, Melons, Sweet Berries, Glow Berries, Cocoa Beans, Kelp, and Seeds.
  - Seeds obtained from grass or tilling are planted or repurposed for agricultural multi-tier synthesis.

### 32.2 Virtual Items & In-World Tool Transformations

Vanilla Minecraft contains numerous block states that do not possess a direct item form in survival mode (e.g., Farmland, Dirt Path, growing Crops, Redstone Wire, Tripwire). Previously, these resolved to `Items.AIR`, creating impossible material requirements that stalled builder minions:

- **Virtual Item Mapping (`BlueprintBlock.getRequiredItem`)**:
  - `Blocks.FARMLAND` & `Blocks.DIRT_PATH` $\to$ `Items.DIRT`.
  - Agricultural Crops (`Blocks.WHEAT` $\to$ `Items.WHEAT_SEEDS`, `Blocks.CARROTS` $\to$ `Items.CARROT`, `Blocks.POTATOES` $\to$ `Items.POTATO`, `Blocks.BEETROOTS` $\to$ `Items.BEETROOT_SEEDS`, `Blocks.PUMPKIN_STEM` $\to$ `Items.PUMPKIN_SEEDS`, `Blocks.MELON_STEM` $\to$ `Items.MELON_SEEDS`, `Blocks.NETHER_WART` $\to$ `Items.NETHER_WART`, `Blocks.SWEET_BERRY_BUSH` $\to$ `Items.SWEET_BERRIES`, `Blocks.COCOA` $\to$ `Items.COCOA_BEANS`).
  - Mechanics & Botanical Strands (`Blocks.TRIPWIRE` $\to$ `Items.STRING`, `Blocks.REDSTONE_WIRE` $\to$ `Items.REDSTONE`, `Blocks.KELP_PLANT` $\to$ `Items.KELP`, `Blocks.BAMBOO_SAPLING` $\to$ `Items.BAMBOO`, `Blocks.CAVE_VINES` $\to$ `Items.GLOW_BERRIES`).
  - Completely eliminates false `Items.AIR` material requests from blueprints and Bill of Materials.
- **In-World Tool Transformations (`ToolTransformationType` & `MinionToolTransformHelper`)**:
  - `HOE_TILL`: Dirt/Grass $\to$ Hoe tilling $\to$ Farmland, plus `COARSE_DIRT` / `ROOTED_DIRT` (backpack or unlocked chests) $\to$ `DIRT` (+`HANGING_ROOTS`).
  - `SHOVEL_FLATTEN`: Dirt/Grass $\to$ Shovel flattening $\to$ Dirt Path.
  - `AXE_STRIP`: Raw Logs/Wood/Stems/Hyphae/Bamboo (vanilla & modded `stripped_*`, restricted via `isLikelyStrippableWoodPath` / `#minecraft:logs` and pulled from backpack, single chests, **both halves of double chests** via `getContainerInventory`, barrels, shulker boxes, modded storage, allies, or chest-backed `*_log` / `*_stem` $\to$ `*_wood` / `*_hyphae` crafting around both minion and blueprint anchor up to 128 blocks, checking the required tool *before* pulling/crafting and sizing chest pulls to the exact needed count up to 16) $\to$ Axe stripping $\to$ Stripped variants (triggered inside `ModRecipeCraftHelper` strictly for direct recipe slots where every matching item requires a tool transformation—never for tag-based recipes like `#minecraft:logs`—and only after non-transformed slots and fuel are verified satisfiable, with tight-backpack room management).
  - **Copper Axe Scraping / De-Waxing & Honeycomb Waxing**: Scrapes oxidized copper stages down (`Oxidizable`, `ITEM_AXE_SCRAPE`), strips wax off waxed copper (`ITEM_AXE_WAX_OFF`), and waxes unwaxed copper with Honeycomb (`ITEM_HONEYCOMB_WAX_ON`).
  - `SHEAR_CARVE`: Pumpkin $\to$ Shear carving $\to$ Carved Pumpkin (+4 Pumpkin Seeds, also wired recursively for Jack o' Lanterns).
  - `SHOVEL_EXTINGUISH`: Lit Campfire $\to$ Shovel smothering $\to$ Unlit Campfire.
- **Autonomous Tool Crafting, Chest Procurement, Wielding & Durability Management**:
  - Builders evaluate required tools dynamically via `ensureTool(minion, world, toolClass, session)` (checking mainhand, backpack, and any matching vanilla/modded tool—Wooden, Stone, Iron, Golden, Diamond, Netherite, or tag/`ToolComponent`-compatible—in nearby unlocked containers across full 54-slot double chests within 128 blocks of both the minion and blueprint anchor via `pullToolFromNearbyContainers`, falling back to autonomous crafting via `craftHoe`, `craftShears`, `craftAxe`, `craftShovel`, `craftPickaxe`, `craftFlintAndSteel`) while preserving held tools across Survival placement tasks.
  - Validates remaining tool durability (`stack.getDamage() < stack.getMaxDamage()`) before use without double-damaging pre-stripped items, and plays realistic audio cues (`ITEM_HOE_TILL`, `ITEM_SHOVEL_FLATTEN`, `ITEM_AXE_STRIP`, `ITEM_AXE_SCRAPE`, `ITEM_AXE_WAX_OFF`, `ITEM_HONEYCOMB_WAX_ON`, `BLOCK_PUMPKIN_CARVE`).

### 32.3 Smart Task Queueing & Deficiency Cooldown

- **Non-Blocking Deficiency Queueing & Multi-Blueprint Fallback**:
  - When a builder minion evaluates a task for which required resources cannot be obtained immediately, that specific task is tagged with a 200-tick deficiency cooldown (`deficiencyCooldowns.put(minionUuid, tick + 200)`).
  - In `ConstructionSession.claimNextTask()`, candidate tasks with an active deficiency cooldown for the requesting minion are skipped.
  - The minion's failure cooldown is set to a brief 10 ticks, allowing the worker to immediately claim and construct other ready tasks in the queue rather than stalling the entire workforce or freezing the build session. If every ready task in an older Survival session is temporarily deficient, `ConstructionManager.findNearestSessionForMinion` automatically advances to the next oldest non-overlapping workable session, or—when no other session has workable blocks—waits up to `30` seconds (`600` ticks) before gently descending to roam while periodically re-checking nearby chests (`48m`) and minion backpacks (`64m`) every `40` ticks (`2s`).
- **Automatic Cooldown Clearing & Live Red-Wireframe Sync**:
  - `ConstructionSession` tracks deficient items via `recordMissingResource` (`MISSING_RESOURCE_EXPIRY_TICKS = 400L`), computes exact remaining unplaced quantities (accounting for double slabs and stackable counts), and clears each item via `clearMissingResource` the instant a block is placed—broadcasting `SyncConstructionMissingPayload` to keep the in-world pulsing red wireframes and `MissingResourceHudRenderer` look-at counts accurate in real time.

### 32.4 Automatic Backpack Hygiene & Surplus Item Offload

- **Preventing Inventory Deadlocks**:
  - During extended survival builds, minions accumulate harvesting byproducts (seeds, excess cobblestone, excess dirt, tree saplings) that can fill all 9 backpack slots and prevent picking up required materials.
  - `MinionHarvestingHelper.maintainInventoryHygiene()` checks backpack capacity before each build cycle.
  - If free inventory slots fall below 3, the builder scans for nearby chests or barrels within 32 blocks and offloads non-essential byproducts, preserving essential building supplies and tools.

### 32.5 Survival Block Filtering & Safe Palette Fallbacks

- **Creative-Only Block Purge (`BlueprintBlock.isSurvivalPlaceableBlock`)**:
  - Filters out creative-only, non-obtainable, and operator blocks (`Blocks.LIGHT` / "Light bulb", `Blocks.BARRIER`, `Blocks.COMMAND_BLOCK`, `Blocks.CHAIN_COMMAND_BLOCK`, `Blocks.REPEATING_COMMAND_BLOCK`, `Blocks.STRUCTURE_BLOCK`, `Blocks.STRUCTURE_VOID`, `Blocks.JIGSAW`, `Blocks.SPAWNER`, `Blocks.BEDROCK`, `Blocks.END_PORTAL`, `Blocks.END_PORTAL_FRAME`, `Blocks.NETHER_PORTAL`, `Blocks.DEBUG_STICK`, `Blocks.KNOWLEDGE_BOOK`).
  - Whitelists vital survival transformable blocks (`Blocks.FARMLAND`, `Blocks.DIRT_PATH`) so they can be selected in pickers and constructed via tool transformations.
  - Enforced across client block selection modals (`BlockPickerModalScreen`) and server network packet handlers (`ModNetworking`), guaranteeing players and minions never encounter uncraftable ghost items in Survival.
- **Harmonious Palette Fallback Substitution (`resolvePaletteFallback`)**:
  - If a required exotic block (such as Purpur, Nether Bricks, End Stone Bricks, or Deepslate Bricks) is unavailable in the current dimension/biome and cannot be crafted, builder minions query palette fallbacks.
  - Substitutes aesthetically compatible materials (Stone Bricks, Cobblestone, Wood Planks) rather than stalling the construction process indefinitely.

### 32.6 Physical Placement Safeguards

- **Falling Block Solid Foundation Guard**:
  - `ConstructionSession.isBuildTaskReady()` enforces that gravity-affected blocks (Sand, Red Sand, Gravel, Concrete Powder, Anvils) cannot be placed unless a solid block already exists directly beneath them (`world.getBlockState(pos.down()).isSolid()`). Prevents falling blocks from collapsing into voids or unbuilt basements.
- **Agricultural & Botanical Substrate Contracts**:
  - Enforces Farmland directly below wheat, carrots, potatoes, and beetroots.
  - Enforces Soul Sand directly below Nether Wart.
  - Enforces Jungle Logs adjacent to Cocoa Beans.
- **Decay & Fluid Physical Integrity**:
  - Placed tree leaves enforce `LeavesBlock.PERSISTENT = true`, permanently preventing leaf decay on minion-built structures.
  - Waterlogged blocks preserve water fluid states when `Properties.WATERLOGGED` is present.
  - Nether Water Safety Conversion: Any water bucket placement attempted in the Nether dimension (`world.getDimension().ultrawarm()`) is safely converted to Blue Stained Glass accompanied by cloud steam particles and extinguishing hiss sound effects, preventing illegal water placement while preserving aesthetic intent.

### 32.7 Autonomous Water Procurement & Barrier Bypass Safeguards

- **Autonomous Water Bucket Fetching (`MinionHarvestingHelper.gatherWaterBucket`)**:
  - When a blueprint placement task or survival crafting recipe (such as mud synthesis) requires a `WATER_BUCKET` and the worker possesses an empty `BUCKET`, the minion automatically navigates to water sources and scoops them into buckets.
  - **Two-Pass Geometric Search**:
    - _Pass 1 (Immediate Vicinity)_: Scans a 16-block cuboid around the worker.
    - _Pass 2 (Extended Exploration)_: Expands to a **64-block horizontal and 32-block vertical** radius to reach natural water bodies beyond the immediate build site.
- **Barrier Perimeter Bypass (`!isPositionProtected`)**:
  - Standard barrier defenses protect player bases from griefing and unwanted minion harvesting (`isPositionProtected(pos)`).
  - Water harvesting specifically targets water sources **outside** the barrier perimeter, allowing builder minions stationed inside a fortified citadel to journey outside the perimeter, fill buckets from surrounding rivers or oceans, and return safely.
- **Infinite Water & Cauldron Harvesting Inside Perimeters**:
  - Minions are permitted to scoop water from sources inside barrier waypoints if:
    1. The water source block has $\ge 2$ adjacent horizontal water source neighbors (`isInfiniteWaterSource`), guaranteeing the water immediately regenerates without leaving holes or currents.
    2. The source is a filled water cauldron (`Blocks.WATER_CAULDRON`).
  - Decorative single-source fountains, moats, and aquariums are strictly preserved.
- **Autonomous Village Chest Bucket Scavenging (`withdrawBucketFromNearbyContainers`)**:
  - If a minion needs a `WATER_BUCKET` but carries no bucket (and lacks iron ingots to craft one), the worker scans nearby chests and containers (`64` horizontal × `16` vertical blocks in `MinionWorldGatheringHelper.withdrawBucketFromNearbyContainers`, and `32` blocks horizontally in `MinionBuildGoal.withdrawBucketFromNearbyContainer`) for empty buckets (`Items.BUCKET`) or filled water buckets (`Items.WATER_BUCKET`), withdraws them into their backpack, and immediately proceeds with the task.

---

## 33. Neutral Standby Mode (DEFAULT) & Pass-Through Architecture

```
                                    [Command Scepter: DEFAULT Mode]
                                                   │
         ┌───────────────────┬─────────────────────┼─────────────────────┬───────────────────┐
         ▼                   ▼                     ▼                     ▼                   ▼
    [Right-Click Chest]  [Right-Click Door]    [Right-Click Mob]     [Channeled Attack]   [Sneak + Right-Click]
     Opens Container      Opens / Closes Door   Trades with Villager  Normal Melee Strike   Open Command Hub GUI
     (ActionResult.PASS)  (ActionResult.PASS)   or Breeds Animals     (UseAction.NONE)      (Or press [V] key)
```

### 33.1 Complete Vanilla Pass-Through Execution (`CommandScepterItem`, `ExampleMod`)

- **Zero Interaction Interception**:
  - In `DEFAULT` mode, `CommandScepterItem.useOnBlock()` returns `ActionResult.PASS` unless the player is actively sneaking. Right-clicking interactable blocks (chests, barrels, crafting tables, furnaces, anvils, enchanting tables, brewing stands, doors, trapdoors, fence gates, levers, and buttons) triggers 100% normal vanilla behavior.
  - `CommandScepterItem.useOnEntity()` returns `ActionResult.PASS`, allowing players to trade with villagers, shear sheep, breed farm animals, milk cows, and ride saddled horses/boats/minecarts without triggering scepter directives.
  - `CommandScepterItem.use()` returns `TypedActionResult.pass(stack)` and `getMaxUseTime()` returns `0` with `UseAction.NONE`. This completely prevents channeled blocking animations, banner charging, or raycasting when right-clicking open air.
  - Attack hooks (`AttackBlockCallback`, `AttackEntityCallback`) in `ExampleMod.java` pass through cleanly in `DEFAULT` mode, enabling standard melee hits and block breaking—while `MinecraftClientMixin` + `ExampleModClient.resolveMeleePassThroughTarget` let Left-Click swings and held block-breaking pass cleanly through your own minions (and dying corpses) onto enemies, rival players/minions, or blocks behind them.
  - Minion interaction (`MinionEntity.interactMob`): Minions treat right-clicks from a scepter in `DEFAULT` mode identically to empty-hand interactions, allowing quick follow/station toggles without scepter mode overrides.

### 33.2 Dual-Hand Off-Hand & Main-Hand Invariance

- **24/7 Scepter Carriage**:
  - Players can keep the Command Scepter permanently equipped in either the main hand or off-hand throughout daily survival gameplay without hindering routine activities.
  - Holding a food item, shield, or tool in the main hand while holding the Scepter in the off-hand allows seamless eating, blocking, and digging.
  - **Tactical Access**: Whenever tactical intervention is required, the player can instantly switch modes or open the Command Hub GUI by pressing **`V`** or by **Sneak + Right-Clicking into open air**.

### 33.3 Standby Hub GUI Integration & Symmetrical 8-Mode Grid (`CommandScepterScreen`)

- **8-Mode 2x4 Layout**:
  - The Command Hub GUI seamlessly incorporates `DEFAULT` as the 8th operational mode.
  - Grid Layout:
    - _Row 1_: `FOLLOW` (`#00FF66`), `STAY` (`#FFD700`), `MINE` (`#FF8800`), `BUILD` (`#00E5FF`).
    - _Row 2_: `DESIGN` (`#FF77FF`), `RECRUIT` (`#B300FF`), `PATHWAY` (`#00AACC`), `DEFAULT` (`#AAAAAA`).
- **Top-Bar Target Filter Placement**:
  - The `targetFilterBtn` (`§c⚔ Targets`) sits cleanly on the top squad strip (`startX + 348, squadY`, width `74`, height `20`) right beside the Squad channel tabs (`ALL` / `ALPHA` / `BRAVO` / `CHARLIE` / `DELTA`), keeping the mode workspace uncluttered across all 8 modes including `DEFAULT`.
- **Dedicated Standby Dashboard**:
  - Selecting `DEFAULT` displays a clean Neutral Standby Mode info card in the right pane with tactical tooltips and completely hides construction blueprint buttons, preventing visual clutter when in standby.

---

## 34. Survival Living Substrates, Compound Block Assembly & Organic Growth Biology

```
                    [Blueprint Demands Blocks.GRASS_BLOCK / MYCELIUM / NYLIUM]
                                              │
                   ┌──────────────────────────┴──────────────────────────┐
                   ▼                                                     ▼
     [Silk Touch Item in Chest/Pack?]                       [No Silk Touch Item Found]
                   │                                                     │
                   ▼ (YES)                                               ▼ (NO)
          [Place Silk Block Directly]                         [Consume Precursor Item]
          (100% exact survival fidelity)                      (Grass/Mycelium -> Items.DIRT)
                                                              (Nylium -> Items.NETHERRACK)
                                                                         │
                                              ┌──────────────────────────┴──────────────────────────┐
                                              ▼                                                     ▼
                                [Bone Meal in Pack & Adjacent?]                       [No Bone Meal or Isolated]
                                              │ (YES)                                               │ (NO)
                                              ▼                                                     ▼
                               [Consume 1 Bone Meal -> Instant]                       [Place DIRT / NETHERRACK]
                               (Vanilla Nylium/Grass Catalysis)                       (Session accepts as satisfied)
                                                                                      (Spreads naturally over time)
```

### 34.1 Living & Spreading Substrates (`GRASS_BLOCK`, `MYCELIUM`, `NYLIUM`)

- **The Survival Reality**:
  - In vanilla Minecraft, mining a grass block or mycelium without Silk Touch always yields `Items.DIRT`. Grass blocks cannot be crafted.
  - Naive construction systems stall indefinitely when blueprints contain grass blocks because they look for uncraftable `Items.GRASS_BLOCK`.
- **Precursor Auto-Mapping (`BlueprintBlock.getRequiredItem`)**:
  - `Blocks.GRASS_BLOCK` $\to$ `Items.DIRT`
  - `Blocks.MYCELIUM` $\to$ `Items.DIRT`
  - `Blocks.CRIMSON_NYLIUM` $\to$ `Items.NETHERRACK`
  - `Blocks.WARPED_NYLIUM` $\to$ `Items.NETHERRACK`
- **Silk Touch Auto-Preference (`MinionBuildGoal.executeBuildWork`)**:
  - Workers check their inventory and nearby village containers for true Silk Touch blocks (`Items.GRASS_BLOCK`, `Items.MYCELIUM`, etc.) first. If found, they consume the silk block and place it directly.
  - If no silk blocks exist, they seamlessly draw the precursor item (`Items.DIRT` or `Items.NETHERRACK`), eliminating missing-resource deadlocks.

### 34.2 Bone Meal Catalysis & Instant Transformation

- **Vanilla Agricultural Mechanics**:
  - In vanilla Minecraft, applying Bone Meal to Netherrack touching Crimson or Warped Nylium instantly converts the Netherrack into the respective Nylium block!
  - Similarly, bone mealing grass adjacent to dirt accelerates grass spreading.
- **Autonomous Minion Catalysis**:
  - If a builder places Netherrack adjacent to existing Nylium and holds Bone Meal, the worker consumes 1 Bone Meal and triggers instant Nylium conversion accompanied by villager happy green sparkles and bone meal audio.
  - If placing Dirt adjacent to existing Grass with Bone Meal, the minion accelerates the green lawn spread immediately.

### 34.3 Compound Items, Potted Plants & Double-Block Assembly

- **Potted Plants (`FlowerPotBlock`)**:
  - Potted blocks have no direct creative item (`block.asItem() == Items.AIR`).
  - Workers decompose potted plants into `1 Items.FLOWER_POT` + `1 Plant/Flower Item`. Minions consume the pot (and the flower from their backpack if held) and place the decorated potted block directly.
- **Zero-Cost Multi-Blocks (`DoubleBlockHalf.UPPER`, `BedPart.HEAD`, `PISTON_HEAD`)**:
  - In Minecraft, placing the lower door half, flower base, or bed foot automatically instantiates the upper/head block.
  - `BlueprintBlock.getRequiredItem()` sets `Items.AIR` for upper door halves, tall flower tops, bed heads, and extended piston heads so players and minions are never double-charged.
- **Double Slab Assembly (`SlabType.DOUBLE`)**:
  - Placing a double slab consumes a second slab item from the worker's backpack.

### 34.4 Dynamic BlockState Equality (`ConstructionSession.isSatisfiedBlockState`)

- **Runtime Property Tolerance**:
  - Strictly comparing block states with `.equals()` fails on blocks with dynamic properties.
  - `ConstructionSession.isSatisfiedBlockState()` accepts:
    1. _Organic Precursors_: `Blocks.DIRT` satisfies `Blocks.GRASS_BLOCK` and `Blocks.MYCELIUM`; `Blocks.NETHERRACK` satisfies `Blocks.CRIMSON_NYLIUM` and `Blocks.WARPED_NYLIUM`.
    2. _Leaf Distance_: Ignores fluctuating `DISTANCE=1..7` so placed leaves are not falsely tagged as defective.
    3. _Composter Fill_: Ignores dynamic organic compost fill levels (`LEVEL=0..8`).
    4. _Chest Linkage_: Matches orientation while tolerating `TYPE=LEFT/RIGHT` double-chest connections.
    5. _Redstone Wire_: Ignores dynamic power levels (`POWER=0..15`) and connection wire shapes.
    6. _Cauldrons_: Ignores fluid levels.

### 34.5 Survival Unobtainable Fallbacks

- If blueprints contain blocks that cannot be obtained in survival gameplay even with Silk Touch tools:
  - `Blocks.BUDDING_AMETHYST` $\to$ `Items.AMETHYST_BLOCK`
  - `Blocks.SUSPICIOUS_SAND` $\to$ `Items.SAND`
  - `Blocks.SUSPICIOUS_GRAVEL` $\to$ `Items.GRAVEL`
  - `Blocks.FROSTED_ICE` $\to$ `Items.ICE`
  - `Blocks.PETRIFIED_OAK_SLAB` $\to$ `Items.OAK_SLAB`
  - `Blocks.INFESTED_STONE` variants $\to$ standard stone counterparts.

---

## 35. Architect Design Flight & Airborne Minion Anti-Fall Ground-Tracking

```
                              [Player Airborne in Flight / High Sky]
                                                │
                                                ▼
                         [Check Elevation for Solid 2x2 Platform]
                                                │
                     ┌──────────────────────────┴──────────────────────────┐
                     ▼ (YES)                                               ▼ (NO)
       [Teleport Minion to 2x2 Platform]                       [Scan Downward to Ground (X, Z)]
       (|ΔY| <= 3, Zero Fall Damage)                                       │
                                                ┌──────────────────────────┴──────────────────────────┐
                                                ▼ (Solid Land Below)                                  ▼ (No Land / Ocean)
                                   [Teleport to Safe Ground (X, Z)]                      [Check for Water Landing]
                                   (Minion tracks flying player)                                       │
                                                                            ┌──────────────────────────┴──────────────────────────┐
                                                                            ▼ (Water Surface)                                     ▼ (Lava Ocean)
                                                               [Teleport to Water Surface]                              [Scan Shore <= 16 blocks]
                                                               (Buoyant swimming & breath)                                        │
                                                                                                        ┌─────────────────────────┴─────────────────────────┐
                                                                                                        ▼ (Shore Found)                                     ▼ (Pure Lava)
                                                                                           [Teleport to Safe Shore]                             [STAY IN PLACE / REFUSE]
                                                                                           (Avoids all burning)                                 (Never suicides in lava)
```

### 35.1 Architect Aerial Flight in Design Mode (`DESIGN`)

- **Free Flight Mechanics**:
  - Holding the Command Scepter in `DESIGN` mode activates Arcane Flight in both Creative and Survival modes.
  - Automatically elevates to an ideal framing height (`initialGroundY + 10.0D`), smoothly clamped below interior ceilings.
  - Controls: Ascend with **`Space`**, descend with **`Shift`**, and move in any direction with **`WASD`**.
  - Action bar displays: `§d✦ Architect Aerial Surveyor §8| §fFree Flight §8| §7[Space/Shift] Alt §8| §7[Pos1/Pos2] Capture`.
  - Server-side fall damage immunity and safe glide descent upon switching modes, stowing the scepter, or touching ground.

### 35.2 Minion Anti-Fall Teleportation, Airborne Ground-Tracking & Underground Awareness

- **The Problem**:
  - In vanilla Minecraft and older mod versions, when a player flies high into the air, following pets/minions teleport to the player's elevated Y altitude and plummet to their death, suffering fatal fall damage. Inside underground tunnels or across surface-to-cave vertical transitions, naive teleports and fixed wing formations could warp minions into neighboring isolated caves or grind followers into stone side walls.
- **The Solution: Ground-Locked & Underground-Aware Tracking**:
  - `MinionEntity.isPositionUnderground(world, pos)` classifies true underground/solid-covered enclosures using sky visibility + `MOTION_BLOCKING_NO_LEAVES` depth + solid cover thickness (ignoring surface leaf canopies).
  - `MinionEntity.findSafeTeleportDestination(ServerWorld, LivingEntity)` serves both commander catch-up (`MinionFormationFollowGoal`) and escort leader teleports (`MinionFollowLeaderGoal`): checks for a safe nearby $2\times 2$ platform first (`isInSameEnclosingSpace` preferred underground so followers stay in your actual chamber/tunnel), falls back to grounded $3\times 3$ and narrow underground tunnel footing (`Priority 2A` / `2A-bis` when solid ground lies within 4 blocks beneath a hopping miner in a `1x2` tunnel), projects downward safely when airborne (`Priority 2`, constraining initial underground downward/shore scans to the local cavern before deeper shafts), and safely falls back to water or $2\times 2$ shores while refusing pure lava voids.
  - Both `MinionFormationFollowGoal` and `MinionFollowLeaderGoal` detect `undergroundLayerMismatch` (`verticalGap >= 5` with differing underground states and stalled/unreachable pathing so surface followers catch up into caves and basement minions return up ladders/shafts cleanly), enforce 2-block non-hazardous headroom first in `resolveWalkableY`, and slide formation wing stations inward via `MinionEntity.adjustFormationTargetForEnvironment` so squads file cleanly down tight mine tunnels instead of walking into walls.
- **Water Landing Fallback**:
  - If the player is airborne over an ocean, river, or lake with no solid ground directly beneath, minions safely land on the water's surface, utilizing their natural water breathing protection and swimming buoyancy.
- **Lava Refusal Guard**:
  - If the space below is lava (such as flying across the Nether lava sea), minions search up to 16 blocks horizontally for safe land.
  - If the entire area is pure lava with no safe land or water, minions **refuse to teleport** into lava, remaining patiently stationed on the shore where they were last safe. Minions never jump into lava or commit suicide.

---

## 36. Modpack Compatibility Pack (Cross-Mod Support)

Sovereign AI Simulator includes a four-pillar **Modpack Compatibility Pack** so worlds containing third-party Fabric 1.21 mods work seamlessly across blueprint persistence, storage logistics, survival crafting, and minion equipment.

### 36.1 Mod-Safe Registry-ID Blueprint Persistence

- **Class**: `com.example.blueprint.CustomBlueprintPersistentState`
- **Registry-Safe Serialization**: `writeNbt` encodes every blueprint block using `NbtHelper.fromBlockState(BlockState)` into a `"blockState"` compound (`Name` registry identifier + `Properties` map) rather than fragile runtime numeric blockstate IDs.
- **Backwards-Compatible Legacy Migration**: `deserializeBlockState` reads `"blockState"` first and falls back to legacy integer `"state"` IDs (`Block.getStateFromRawId`) so pre-existing worlds migrate automatically on save.
- **Uninstalled-Mod Resilience**: Before invoking `NbtHelper.toBlockState`, `deserializeBlockState` verifies the block's `Identifier` exists in the active block registry lookup (`RegistryKeys.BLOCK`). Blocks from removed mods are cleanly skipped rather than scrambling into unrelated blocks or crashing world load.
- **Modded Indestructibles & Fluids (`BlueprintBlock`)**: `isSurvivalPlaceableBlock` rejects any block with negative hardness (`block.getHardness() < 0.0F`) to exclude modded unbreakable dungeon/progression blocks, while restricting `structure_*` and `light` path exclusions to the `"minecraft"` namespace so legitimate modded blocks remain selectable. `getRequiredItem` resolves modded liquid blocks (`state.isLiquid()`) via `FluidState.getFluid().getBucketItem()` without affecting waterlogged solid blocks.

### 36.2 Fabric Transfer API Modded Storage Integration

- **Class**: `com.example.entity.ai.logistics.ModStorageCompat`
- **Discovery & Probing**: Queries Fabric Transfer API `ItemStorage.SIDED.find(world, pos, null)` (unsided) with directional fallback across all 6 faces, allowing minions to interact with modded storage blocks (Storage Drawers, Sophisticated Storage, AE2/Tom's Simple Storage interfaces, etc.) that do not implement vanilla `Inventory`. Explicitly rejects stateless blocks with no `BlockEntity` (`be == null`, such as Composters) so client filter modals, lock controls, and barrier highlights match server storage validation.
- **Locked-Drawer Simulation & Stack Clamping**: `canAcceptStack` / `canAcceptAnyStack` run an aborted simulation `Transaction` before choosing a storage target in `findNearbyChestWithSpace`, preventing locked or filtered drawers from being selected for incompatible items. `extractItemFromStorage` clamps extraction counts to `targetItem.getMaxCount()` so unstackable or 16-stack items are never overstacked.
- **Full Logistics Coverage**:
  - **Resource Estimator Counting**: `MinionHarvestingHelper.countItemsInNearbyContainers` aggregates quantities from both vanilla containers and modded `Storage<ItemVariant>` blocks.
  - **Scavenging & Withdrawal**: `MinionBuildGoal.scavengeFromNearbyContainers`, `withdrawBucketFromNearbyContainer`, `findChestInNearbyContainers`, and `withdrawChestItemFromContainer` extract items safely inside committed `Transaction` blocks (supporting both plain `ItemVariant` and component-bearing modded stacks).
  - **Deposition & Mining Offload**: `findNearbyStorageBlocks`, `findNearbyChestWithSpace`, `checkAndDepositExcessMaterials`, `depositStackIntoNearbyContainer`, `offloadMinedItemsToStorages`, and `maintainInventoryHygiene` deposit surplus/mined items into modded storages while respecting Sovereign Barrier ownership rules.

### 36.3 Dynamic `RecipeManager` Modded Auto-Crafting

- **Class**: `com.example.entity.ai.logistics.ModRecipeCraftHelper`
- **O(1) Cached Recipe Index**: Builds a per-`RecipeManager` output-item `RecipeIndex` stored in a synchronized `WeakHashMap`, automatically invalidated via `ServerLifecycleEvents.END_DATA_PACK_RELOAD` (`/reload`) and `SERVER_STOPPING` to avoid linear scans across thousands of recipes in large modpacks.
- **Supported Recipe Types**: Falls back to `ServerWorld.getRecipeManager()` across `RecipeType.STONECUTTING`, `RecipeType.CRAFTING` (shaped and shapeless), `RecipeType.BLASTING` (`BlastingRecipe`), `RecipeType.SMELTING` (`SmeltingRecipe`), `RecipeType.SMOKING` (`SmokingRecipe`), and `RecipeType.SMITHING` (`SmithingTransformRecipe` via `SmithingTransformRecipeAccessor` / predicate matching), while intentionally excluding `RecipeType.CAMPFIRE_COOKING`.
- **Real Fuel Registry & Smelt-Charge Conservation**: Queries `AbstractFurnaceBlockEntity.createFuelTimeMap()` (supporting Coal, Charcoal, Coal Blocks, Blaze Rods, Dried Kelp Blocks, Lava Buckets, Sticks, Planks, Logs, Bamboo, etc.) and tracks per-minion `furnaceFuelTicks` (persisted via NBT `"FurnaceFuelTicks"`) across `ModRecipeCraftHelper` and `MinionBlockTransformHelper`, consuming `DEFAULT_SMELT_COST_TICKS = 200` (or recipe cooking time) per operation so 1 Coal yields 8 smelts and `LAVA_BUCKET` yields 100 smelts while returning `Items.BUCKET`.
- **5-Step Recipe Chaining, 64-Cap Logistics & Cycle Safety**: Supports recursive crafting up to `MAX_CRAFT_DEPTH = 5` (e.g., cobble $\to$ stone $\to$ smooth stone $\to$ smooth stone slab) with a visited-item set preventing infinite loops on reversible recipes (such as block $\leftrightarrow$ ingot). `MinionBuildGoal.scavengeNearbyContainers` and `MinionLogisticsHelper.requestItemFromAllies` transfer up to `stack.getMaxCount()` (`64` for standard items, bounded by backpack room) so 9-item and multi-ingredient recipes craft reliably from chest and ally supplies, while `MinionInventoryStorageHelper.isExcessItem` / `maintainInventoryHygiene` protect active crafting/smelting inputs mid-build.
- **Atomic Simulation & Gear Protection**: Simulates multi-slot ingredient availability before mutating inventory, preserves crafting and fuel remainders (`Item.getRecipeRemainder()`, such as empty buckets), and blocks damaged tools, enchanted gear, or command scepters from ever being consumed as recipe inputs or fuel.
- **World-Aware Ingredient Scavenging & Namespace Preservation**: `MinionHarvestingHelper.getCraftingIngredients(ServerWorld, Item)` merges dynamic `RecipeManager` ingredients (capped at `MAX_SCAVENGE_INGREDIENTS = 32`) for container scavenging and peer logistics. Concrete powder and waxed-block resolvers preserve the target item's mod namespace instead of assuming `"minecraft"`.

### 36.4 Tag- & Component-Based Modded Gear, Weapons & Tools

- **Class**: `com.example.entity.custom.ModEquipmentCompat`
- **Modded Melee Weapons**: Recognized via `ItemTags.SWORDS`, `ItemTags.AXES`, `ItemTags.WEAPON_ENCHANTABLE`, `ItemTags.SHARP_WEAPON_ENCHANTABLE`, Fabric conventional tags (`c:tools/melee_weapon`, `c:tools/melee_weapons`, `c:weapons/melee`, `c:swords`, `c:axes`), and positive `EntityAttributes.GENERIC_ATTACK_DAMAGE` entries in `DataComponentTypes.ATTRIBUTE_MODIFIERS` (excluding pure pickaxes/shovels/hoes/drills so Sentinels never equip pure mining tools as swords).
- **Modded Ranged Weapons**: Recognized via `ItemTags.BOW_ENCHANTABLE`, `ItemTags.CROSSBOW_ENCHANTABLE`, `ItemTags.TRIDENT_ENCHANTABLE`, and `c:tools/ranged_weapon*`, `c:tools/bow`, `c:tools/crossbow`.
- **Modded Shields & Wearable Armor**: Shields detected via `UseAction.BLOCK` and `c:tools/shield` / `c:shields` / `c:tools/shields` (wired into `MinionEntity.isShield`, `findUsableShieldHand`, `tickShieldBlocking`, and `tryShieldBlockDamage` so modded shields equip, raise, and block hits just like vanilla shields); wearable equipment detected via `Equipment.fromStack(stack)`.
- **Modded Mining & Work Tools**: Drills, paxels, hammers, and custom tools detected via `DataComponentTypes.TOOL` block-speed/drop checks (explicitly excluding vanilla swords' cobweb `ToolComponent`), `ItemTags.PICKAXES`/`AXES`/`SHOVELS`/`HOES`/`MINING_ENCHANTABLE`, and `c:tools/*` tags. Wired into `MinionEntity` auto-equip & attack audio, `MinionScreenHandler` equipment slots, `MinionHarvestingHelper.ensureTool`/`findToolSlot`/durability wear, and inventory protection (`isDiscardableCreativeItem`, `isExcessItem`, `isMinedMaterial`, `maintainInventoryHygiene`).
- **Boss Recruitment Protection (`CommandScepterItem`)**: `RECRUIT` mode and `transfigureEntityToMinion` block enthralling vanilla bosses (`EnderDragonEntity`, `WitherEntity`, `WardenEntity`, `ElderGuardianEntity`) as well as modded bosses tagged in Fabric's conventional `#c:bosses` entity tag.

---

## 37. Blueprint Marketplace (SBM) & Local Blueprint Sharing

Sovereign AI Simulator includes an integrated **Blueprint Marketplace (`MarketplaceScreen`)** paired with offline-first **`.blueprint.json` File Exchange (`BlueprintFileIO`)** so players can export, import, preview, verify BOM readiness, and share community builds directly inside Minecraft 1.21.x.

### 37.1 Marketplace Entry Points & 3D Preview Browser

- **Command Hub Integration (`CommandScepterScreen`) & Community Disclaimer (`MarketplaceDisclaimerModalScreen`)**: Click `[ 🛒 Market ]` in the Custom Blueprint catalog header to launch `MarketplaceScreen` at any time (in both Singleplayer and Multiplayer). First-time access via `[ 🛒 Market ]` or `[ 🚀 Share ]` presents a per-account persisted **Community Content & Safety Disclaimer** (`cache/marketplace/disclaimer_ack.json`, versioned via `MarketplaceConfig.DISCLAIMER_VERSION`) explaining that builds/bios/folders are user-generated, summarizing prohibited content and `⚑` reporting, warning about external links via `ConfirmLinkScreen`, and linking directly to `/terms-of-service` and `/privacy-policy`. When the player later authenticates for cloud features, acceptance automatically syncs to their creator account upon Mojang verification.
- **3D Explorer Integration (`BlueprintExplorerScreen`)**: Dedicated specifications-card buttons `[ 💾 Save Local ]` (writes a standalone `.blueprint.json` file to `<gameDir>/blueprints/`) and `[ 🚀 Share ]` (opens `MarketplacePublishModalScreen` with automatic vanilla/modded detection, `sbm_*` download re-upload prevention, and optional restricted-block cleanup).
- **Interactive 3D Preview (`Blueprint3DPreviewWidget`), Info Popup & Bundle Label**: Reusable isometric voxel viewport supporting Left-Drag orbit, `Cmd/Ctrl + Left-Drag` move/pan, scroll zoom, layer slicing (`▲` / `▼`), auto-spin toggle, front-to-back quad block hover tooltips (`pickHoveredBlockState` / `buildBlockHoverTooltip`, shared with `BlueprintExplorerScreen`), sequence-guarded async loading (`previewRequestSeqId`) to prevent stale overlap races, modded model & `getDefaultMapColor()` rendering, **`[ ℹ Info ]`** scrollable in-viewport popup (`renderInfoOverlay` / `buildBlueprintInfoEntries`, mutually exclusive with `BOM`, displaying the full unpruned title, multi-paragraph description, author/founder/official badges, folder, category, tags, dimensions, and required mods), and live **`[ 📋 BOM ]`** estimation before importing (`6` BOM rows by default, dynamically adjusting to `5` rows when a build shows its clickable **`📁 Bundle: <Name>`** badge that jumps straight to the creator's folder view on `CreatorProfileScreen`).
- **Required-Mod Gating & Collision-Safe World Import (`RequiredModsModalScreen`, `[ 📦 Mods ]`, `[ 📥 Add to My World ]`)**: Performs a zero-login, 2-step local check (`FabricLoader.isModLoaded` + exact `Registries.BLOCK.containsId` verification via `decodeBlueprintWithReport`). If any required mod or block is missing, `[ 📥 Add to My World ]` locks (`🔒 Missing Mods`) and `[ 📦 Mods ]` opens `RequiredModsModalScreen` with `Installed` / `Update Needed` / `Missing` badges and safe Modrinth/CurseForge links via `ConfirmLinkScreen`. When compatible, imports downloaded or local `.blueprint.json` builds into the active world catalog via `ModClientNetworking.sendCreateCustomBlueprint` using unique `sbm_`-prefixed IDs (`resolveUniqueImportId`), server-authoritative validation & scepter arming (with rejection reconciliation so SMP kill switches never leave ghost blueprints), and live download badge (`📥`) updates.

### 37.2 Curated Category Taxonomy, Feed Filters & Searchable Dropdown

- **Curated Category Taxonomy (`categories.json`, `MarketplaceCategoryRegistry`)**: Ships `51` bundled offline curated categories across 6 semantic groups (`Defense & Military`, `Towns & Housing`, `Marine & Travel`, `Survival & Farming`, `Redstone`, `Styles & Landmarks`) and syncs live to the full `69` active curated categories served by the web backend (`GET /api/v1/categories`), searchable live via the full-width `CategoryDropdownWidget` beside `FeedTabDropdownWidget`, paired with the **`Filter: All / Vanilla / Modded`** toggle directly below Search (defaulting to **`All`**, sequence-guarded and auto-selecting the first matching build on filter/feed/search changes).
- **Live Cloud Sync & Forward Compatibility**: Lazily refreshes active categories every hour (`MarketplaceConfig.FEED_CACHE_TTL_MS`) when an API URL is configured while gracefully formatting any unseen future slugs via `MarketplaceCategory.formatFallbackDisplayName`.
- **Single Primary Category + Secondary Tags**: Publishing (`MarketplacePublishModalScreen`) requires 1 primary curated category and supports up to `4` secondary tags (`MarketplaceConfig.MAX_SECONDARY_TAGS`). Players can suggest new categories from the Marketplace footer via `[ 💬 Give Feedback ]` opening the external form inside Minecraft's `ConfirmLinkScreen`.

### 37.3 Lossless Blueprint JSON Codec & Local `.blueprint.json` Exchange

- **Compact Palette-Indexed Encoding (`BlueprintJsonCodec`) & Safe Local File Deletion (`BlueprintFileIO`)**: Stores unique blockstates once in a `"palette"` array (plus `"paletteColors"` hex map colors for web 3D previews) and positions as compact `[x, y, z, stateIndex]` integer tuples, preserving stair/slab/log/door orientation properties while resetting `BedBlock.OCCUPIED` to `false`. Under `📂 Local` in `MarketplaceScreen`, players can delete `.blueprint.json` files from `<gameDir>/blueprints/` via the **`🗑`** button + confirmation modal (`BlueprintFileIO.deleteLocalBlueprint`, enforcing strict directory containment and `.blueprint.json` extension checks without removing copies already added to a world).
- **Resilient Decoding & Safety Bounds**: `decodeBlueprintWithReport` tracks missing/uninstalled block IDs and namespaces cleanly without crashing (including 100%-modded builds), computes deterministic SHA-256 `contentHash` digests for clone detection, enforces `15..25,000` in-game block publish rules (`MarketplaceConfig.MIN_PUBLISH_BLOCKS = 15`; the web API accepts `3..25,000`), `64×96×64` spatial bounds, top-`5` `paletteSummary`, and `<= 32` required mods, and pairs with hardened server validation in `ModNetworking.handleCreateCustomBlueprint`.
- **Automatic Mod Detection & Restricted-Block Cleanup**: `validateForPublish` automatically extracts `isModded`, `requiredMods` (excluding Sovereign Simulator's own namespace), and `moddedBlockCount` without stripping modded blocks, while still blocking creative/unbreakable/restricted blocks (`stripRestrictedBlocks`).

### 37.4 Text-Only Creator Profiles, Badges, Allowlisted Handles & Top 3 Pins

- **Clean Text-Only Identity (`CreatorProfileScreen`, `CreatorProfileEditScreen`, `CreatorPinBuildsModalScreen`)**: Displays read-only Mojang account usernames without skin/head texture fetching, distinct gold **`[♛ Mod Founder]`** (`is_founder`) and green **`[✔ Official]`** (`is_official`) creator badges, private per-world **`✔`** icons on Pinned Top Builds and All Builds rows indicating builds already in the viewer's current world catalog (with hover tooltips), own-profile live **Account Standing / Strike Tier (`Tier X/5`)** readout with expiry & clean-time decay tooltip, editable custom **Bio** (with `bioHiddenPendingReview` and dynamic profile-lock redaction support), **📌 Top 3 Pinned Blueprints** managed via a **3-slot strip** (showing `#1`–`#3` with `✕` unpin and `◀`/`▶` reordering while preserving unsaved bio/handle edits) plus the dedicated **`CreatorPinBuildsModalScreen`** picker (`🔍` live title/folder search, `BundleDropdownWidget` folder filter, `Installs`/`Newest`/`A-Z`/`Pinned` sorting, pagination + mouse-wheel paging across the entire active non-archived catalog instead of only the first 6 builds), **Follow** toggle, **`[ 📋 Copy Profile ID ]`** on your own profile, dedicated **Account Banned** card (showing ban reason, permanent-UUID tombstone notice if user data was purged, **`[ 📋 Copy Profile ID ]`**, and **`[ 🔗 Submit Appeal ]`**), **Account Deleted (7-Day Cooldown)** card with real-time 5s profile status polling, active self-service deletion countdown banner with **`[ ✖ Cancel Delete ]`**, and paginated builds with real-time `[ ✏ Edit ]` (`PATCH`), **`[ 📦 Archive ]` / `[ ♻ Unarchive ]`** (`CreatorBlueprintArchiveModalScreen`, sending `PATCH` `{ archived: true|false }` to hide/restore builds from public feeds and subtract archived builds from the public `blueprintCount` without losing download counts), and **`[ 🗑 Delete ]`** (`CreatorBlueprintDeleteModalScreen`, permanently deleting via `DELETE`) actions rendered crisply without blur for the signed-in creator. Opening your own profile triggers silent on-demand Mojang verification in the background to unlock personal notifications, disclaimer sync, and profile editing, while `MarketplaceScreen`'s top-bar profile pill reflects `⚠ Banned` / `🗑 Deleted` status live.
- **Creator Folders / Bundles (`BundleDropdownWidget`, `CreatorFoldersModalScreen`, `CreatorFolderDeleteModalScreen`)**: Creators can create flat profile folders (no per-creator folder cap, 1 folder per blueprint, no nested folders), filter folders with a live **`🔍 Search folders...`** bar inside `CreatorFoldersModalScreen`, assign or move blueprints into/out of folders from `MarketplacePublishModalScreen` (both on initial Publish and real-time `✏ Edit`), filter creator profiles by folder or `Ungrouped`, and inspect a clickable **`📁 Bundle: <Name>`** label inside `MarketplaceScreen` that jumps straight to the creator's folder view (while keeping single-blueprint viewing and `📥 Add to My World` downloads unchanged). Deleting a non-empty folder presents both safe **`[ 📂 Ungroup All & Delete Folder ]`** (keeping all blueprints published) and destructive **`[ 🗑 Delete Folder & N Blueprint(s) ]`** gated by exact phrase confirmation (`"I am deleting this folder and N blueprint(s)"`).
- **7 Strictly Allowlisted Social Platforms (`MarketplaceSocialPlatform`)**: Stores verified handles only (never raw URLs, link shorteners, or Discord invites) validated by per-platform regexes (`YouTube`, `Twitch`, `BuyMeACoffee`, `CurseForge`, `X`, `TikTok`, `Instagram`), reconstructing canonical HTTPS URLs before handing off to Minecraft's native `ConfirmLinkScreen` (legacy `modrinth` keys are ignored cleanly).
- **Downloads-Only Discovery, Moderation & Appeals**: Community feeds (`🔥 Trending`, `✨ Newest`, `🏆 Most DL`, `👥 Following`, `✦ Featured`) and `🏆 Creators` leaderboard rank strictly by downloads and followers (`📥` / `👥` counters, zero like buttons), paired with `MarketplaceReportModalScreen` for in-game blueprint/profile reporting, escalating timed restrictions with clean-time step-down recovery, non-destructive account bans and profile locks, persistent ban enforcement & 7-day post-deletion re-creation cooldowns, SHA-256 hash blocklisting for removed violating builds, and Profile ID-verified (`/feedback?type=APPEAL&profileId=...`) Moderation Appeals.

### 37.5 In-Game `🔔` Notifications, 2-Stage Account Deletion, Milestones & Deep Links

- **Top-Bar `🔔` Inbox & Relocated Search (`MarketplaceScreen`)**: Places a live-badged `🔔` notification button beside `👤 Profile` in the header while moving the Search box directly above the blueprint list (with the status banner beside it above the 3D preview and server-backed creator/Profile ID search support). Clicking `🔔` opens a 7-per-page paginated dropdown (`Filter: All ▾` dropdown defaulting to `All` with `All` / `Announcements` / `Personal`, `Read All`, **`↻` Refresh / Sign In**, and link indicators) rendered cleanly above the 3D preview with zero depth bleed-through. Clicking **`↻` Refresh** while unauthenticated triggers Mojang session sign-in cleanly (preserving global announcement fallback if offline), syncing unread badges, `👤 Profile` standing, and any open `Following` feed immediately—while once signed in, `↻` force-refreshes the combined inbox.
- **Full Detail Viewer, Personal Cleanup, 2-Stage 30-Day Deletion & Safe Links (`NotificationDetailScreen`)**: Displays sender badges (`[♛ Mod Founder]`, `[Admin]`, `[System]`), timestamps, scrollable message body, **`[ 🗑 Delete ]`** for informational personal notices (`NotificationItem.canDelete()`, blocking global announcements, pinned/moderation notices, and `sbm://account/*` prompts), clickable attached links (`https://` via `ConfirmLinkScreen`, `sbm://blueprint/<id>`, and `sbm://creator/<uuid>`), and interactive `sbm://account/delete-confirm` controls (**`⏳ Start 30-Day Timer`** for 3-day Stage 1 Notification #1, **`🗑 Final Deletion Page`** minting a 30-minute tokenized `/delete-account?token=...` link during 3-day Day-30+ Stage 2 Notification #2, and **`✔ Cancel Deletion`** clearing all timers safely). Ignoring either 3-day notification expires safely with zero deletion risk; confirming `/delete-account` erases creative data immediately, retains ban enforcement permanently if banned, or starts a 7-day re-creation cooldown for clean accounts. On moderation appeal notices, displays the player's **Profile ID** alongside dedicated **`[ 📋 Copy Profile ID ]`** and **`[ 🔗 Open Appeal ]`** buttons.
- **Pre-Auth Broadcasts, Milestones & Banned Read-Only Access**: Players who have not signed in yet receive only global admin announcements (tracked locally in `read_broadcasts.json`). Clicking **`↻` Refresh** inside `🔔`, switching to **`Personal`**, or opening your own **`👤 Profile`** (`CreatorProfileScreen`, which completes Mojang verification before querying creator profiles so new builders avoid transient 404s) silently runs Mojang session verification in the background to unlock personal notifications—including **Featured/Official** recognition, automatic **Download (`25 / 100 / 500 / 1,000`)** & **Follower (`10 / 50 / 100 / 500`)** milestone awards, direct admin messages, and automatic moderation warnings (capped at 50 FIFO per bucket with pinned moderation notices preserved). Even banned accounts retain read-only `🔔` access so they can read why they were suspended, copy their Profile ID, and open the pre-filled **Moderation Appeal** link on `/feedback`.

### 37.6 Bounded Hybrid Caching, Real-Time Writes & Privacy Compliance

- **Bounded Session RAM LRU, Lazy 1-Hour TTL, World Duplicate Locks & Disk Cache (`MarketplaceSessionCache`)**: Caches up to `100` feed pages, `20` creator leaderboard pages, `40` creator profiles, and `5` decoded 3D payloads in RAM (with a persistent 200-file / 50 MB disk cache in `cache/marketplace/`). Global feeds, Top Creators, creator profiles, and category sync use a lazy 1-hour TTL (`MarketplaceConfig.FEED_CACHE_TTL_MS`) with shared feed epochs for pagination consistency, transient offline `staleFeedPages` fallback (shifting items forward across cached pages when builds are deleted/archived), and in-flight `cacheGeneration` / `followingEpoch` / `ownMutationSeq` race guards, while real-time optimistic patchers evict underfilled/shifted `feedPages` (`>= page`) so deleting, archiving, publishing, or recategorizing from your profile always refills Marketplace back up to `5` cards per page (clamping empty higher pages and dropping deleted selections cleanly on return). `MarketplaceSessionCache.isBlueprintInWorld` and `ModNetworking` check both canonical `sbm_<id>` import IDs and `BlueprintRegistry` version-cached SHA-256 `contentHash` digests so self-published `custom_*` builds, local `.blueprint.json` imports, and previously downloaded builds show private `✔` badges and lock as `✔ In Your World` until deleted from the local world catalog. A heads-up banner informs players that Marketplace feeds refresh every hour.
- **Zero-Login On-Demand Session Auth & Unified Error Formatting (`MarketplaceAuthManager`, `MarketplaceApiClient`)**: Uses Minecraft's native `MinecraftSessionService.joinServer` challenge flow strictly on-demand when authenticated cloud actions are triggered, obtaining an in-RAM short-lived session token (`expiresAt`) without ever transmitting the player's Mojang `accessToken`. Upfront `getOnlineSessionIssue()` checks gate Publish/Report/Edit/Own-Profile actions before block checks, `MarketplaceAuthManager.statusException(...)` extracts server JSON `"error"` messages on authentication failures, and `MarketplaceApiClient.formatFetchErrorMessage(...)` distinguishes HTTP `429` rate limits, `502–504` wake-ups, `4xx` validation/ban responses, and network timeouts across all read/write/notification/profile screens.
- **Production API URL, Cold-Start Resilience & CurseForge / Modrinth Compliance**: `MarketplaceConfig.CLIENT_VERSION` (`2.0.0`) and `MarketplaceConfig.DEFAULT_API_BASE_URL` (`"https://sovereign-simulator.vercel.app"`) ship production-ready out of the box. When offline or unreachable, SBM operates gracefully in Local/Offline mode, and transient `502`/`503`/`504` responses use automatic jittered retries for temporary server wake-ups. Zero network or `SessionService` calls ever run during mod startup (`ExampleMod`, `ExampleModClient`) or world load.
- **Chunked GZIP C2S/S2C Networking & Server Admin Kill Switches (`ChunkedBlueprintUploadPayload`, `SyncCustomBlueprintsChunkPayload`, `MarketplaceServerConfig`)**: All Marketplace imports and blueprints `> 1,200` blocks stream C2S in `<= 20 KB` GZIP chunks (staying beneath Minecraft 1.21's `32,767`-byte C2S Netty limit with a `1 MB` zip-bomb cap), and world catalogs `> 30,000` total blocks stream S2C in `<= 200 KB` GZIP chunks (staying beneath the `1 MB` S2C limit). Server administrators can configure `allowCloudMarketplaceImports`, `maxServerImportBlocks`, and `importCooldownSeconds` in `config/sovereign-sim/marketplace_server.json`. For the full mod integration specification, see [`MARKETPLACE_ARCHITECTURE.md`](MARKETPLACE_ARCHITECTURE.md).

---

## 38. Server Administration, Permissions & Multiplayer Governance

All singleplayer defaults remain untouched out of the box, while multiplayer servers and modpacks receive full server-authoritative configuration, optional permissions integration, claim protection, and `/sovereign` remediation commands.

### 38.1 Server Config (`SovereignServerConfig`) & S2C Sync (`SyncServerConfigPayload`)

Persists to `config/sovereign-sim/server_config.json`, loads on server startup, and synchronizes to clients on join via `SyncServerConfigPayload` (`ClientServerConfigTracker`):

- **PvP & Rival Rules**: `allowPlayerAndMinionPvp`, `respectVanillaTeamAlliances`, `allowAttackingOfflinePlayerMinions`, `allowAttackingRivalBuilders`, and `notifyDefendingCommanderOnRaid`.
- **Performance & Entity Caps**: `maxMinionsPerPlayer` (`0..512`), `maxMinionsServerWide` (`0..4096`), `maxActiveSessionsPerPlayer` (`0..64`), `maxBarriersPerPlayer` (`0..64`), `maxAreaDimension` (`8..64`), `maxAreaHeight` (`8..96`), and `maxAreaVolume` (`64..393216`), enforced across recruitment, spawn eggs, mining/building/capture packets, barriers, client trackers, and confirmation modals (`AreaSelectionHeightHelper.isWithinConfiguredAreaLimits`), plus synced Marketplace import caps (`allowCloudMarketplaceImports`, `maxServerImportBlocks`) pre-validated in `MarketplaceScreen`.
- **Feature & Grief Toggles**: `allowBuildFlight`, `allowMineFlight`, `allowDesignFlight`, `allowAreaMining`, `allowAreaBuilding`, `allowMobRecruitment`, `allowTntProjectiles` (blocking both player-held `TntStickItem` and minion-thrown TNT, with `ExplosionBehavior` shielding Sovereign Barriers, spawn protection, and claimed chunks), `allowFrostGrenadeTerrainGrief` (with Sovereign Barrier & land-claim protection), `allowBarriers`, `allowCrossDimensionFollow`, and `respectLandClaimProtection`.
- **Minion Speed Controls (`Speed` category, `100%` singleplayer defaults)**: Live-synced percentages scaling minion work & movement across SMP without server restarts — `minionBuildSpeedPercent` (`25..400%` construction/area placement speed), `minionMineSpeedPercent` (`25..400%` quarry/dismantle breaking speed), `minionHarvestSpeedPercent` (`25..400%` Survival autonomous wood/resource gathering speed), `minionMoveSpeedPercent` (`25..300%` live-updated `GENERIC_MOVEMENT_SPEED` ground navigation + arcane flight velocity + scaled slow-path timeouts), and `minionCombatSpeedPercent` (`25..300%` melee swing cadence, bow/spear draw & ranged cooldown with normalized shot power, and Sentinel healing channel/cooldown speed).
- **Build Accuracy Toggle (`Building` category)**: `allowPaletteFallbackSubstitution` (`true/false`, default `false`) — when `false`, Survival builders preserve exact blueprint blocks and report missing items via the missing-resource HUD instead of silently substituting fallback palette blocks; when `true`, semantic substitutes apply with throttled owner notices (no blind Cobblestone catch-all).

### 38.2 Permissions (`SovereignPermissions`) & Land-Claim Protection (`MinionWorldProtectionHelper`)

- **Optional Fabric Permissions API (`me.lucko.fabric.api.permissions.v0.Permissions`)**: Resolved via reflection with zero extra dependencies so LuckPerms / FTB Ranks servers can configure per-group nodes (`sovereign.admin`, `sovereign.bypass.limits`, `sovereign.flight.*`, `sovereign.pvp`, `sovereign.area.*`, `sovereign.recruit`, `sovereign.tnt`, `sovereign.frost_terrain`, `sovereign.barriers`, `sovereign.cross_dimension`), gracefully falling back to OP level 2 and `SovereignServerConfig` when absent.
- **Land-Claim & Spawn Protection**: `MinionWorldProtectionHelper` honors dedicated server spawn protection (for both online and offline owners), `world.canPlayerModifyAt`, and Fabric `PlayerBlockBreakEvents.BEFORE` claim-mod hooks across autonomous mining/building (`MinionBuildGoal`), world gathering (`MinionWorldGatheringHelper`), `TntProjectileEntity`, and Frost Grenades.

### 38.3 Audit-Logged `/sovereign` Admin Command Suite (`SovereignAdminCommands`) & `README_SERVER_ADMIN.txt`

Available to OP level 2 or `sovereign.admin` with structured `[SovereignAdmin]` console audit logging, live `<value>` tab-completion hints, and a companion `config/sovereign-sim/README_SERVER_ADMIN.txt` guide generated automatically beside `server_config.json`:

- `/sovereign` | `/sovereign help` — categorized command, config-file, and permission cheat-sheet
- `/sovereign config show [category]` — grouped listing (optionally filtered by `pvp`, `caps`, `area`, `capabilities`, `protection`, `speed`, or `marketplace`)
- `/sovereign config get <key>` — inspect current value, valid range/default, and plain-English explanation
- `/sovereign config set <key> <value>` — edit any `server_config.json` or `marketplace_server.json` key live with context-sensitive value suggestions
- `/sovereign config reload | reset` — reload or reset both config files and sync connected clients
- `/sovereign status [player]`
- `/sovereign sessions clear <all|player>`
- `/sovereign barriers clear <all|player>`
- `/sovereign targets clear <all|player>`
- `/sovereign minions dismiss <player>`

---

## 39. Large-Area Performance, Internal `16×16` Sectors, Exact Builds & Exact Teleport Recall

- **Internal `16×16` Chunk-Aligned Sectors (Layered Across Sectors)**: `ConstructionSession` automatically partitions sessions larger than `1,024` tasks into internal `16×16` chunk-aligned sectors while remaining a single user-visible session. `DISMANTLE` progresses top-down and `BUILD` bottom-up across active sectors (preventing overhangs/fluid spills), applies a soft cap of `5` active minions per sector so large squads fan out naturally, skips unloaded chunk sectors, and retires finished sectors at zero ongoing cost.
- **$O(1)$ / Active-Frontier Indexing & Caching**: Replaces $O(N^2)$ task scanning with `tasksByWorldPos` neighbor checks, per-`(X, Z)` descending `dismantleColumns`, `uncompletedStructuralByLayer` counters, $O(M)$ `claimedTasks`, $O(1)$ `engagedMinionToSession`, live `remainingCountByItem` missing-resource tracking, owner-scoped missing-resource syncs, idle claim backoff via `taskStateVersion`, `BlockPos.Mutable` + empty `ChunkSection` skipping, and TTL-cached container/harvest checks (`MinionLogisticsPerfCache`, invalidated on block breaks and storage filter/mode edits).
- **Gathering Budget, Agro-Forestry Fast-Path, Multiplayer Fairness, Entity Tick & Client Hologram Throttling**: `MinionWorldGatheringHelper` and `MinionLogisticsPerfCache` use single bounding-box structure checks, chunk `BlockEntity` proximity scans, cached processed-block lookups, per-call inspection budgets (`3,500` harvest / `4,000` water / `1,500` planting-spot), **multiplayer global per-world-tick budgets** (`8,000` combined inspections/world/tick with `hitGlobalCap` cache protection and early-return accounting, plus `1` agro-forestry tree/world/tick with a `30`-tick per-session/owner fairness cooldown checked read-only before scanning), negative-result caching, and fast-pathed self-planted tree felling/leaf cleanup (`isSelfPlantedTree = true`, $O(1)$ barrier/claim/structure checks, `Block.NOTIFY_LISTENERS`, and thinned particles/sounds); `MinionEntity` gates `autoOpenNearbyDoors` on motion/pathing, staggers peaceful `evaluateAutoRole` checks, consolidates Sentinel healing scans into one `LivingEntity` query, and reduces break/trail particle & sound spam; `BlueprintHologramRenderer` caches surface-culled `16×16` mining & build hologram sectors (`MINING_SECTOR_CACHE` / `BUILD_SECTOR_CACHE`) with `80m` distance culling, `> 8,192`-block LOD capping, immediate disconnect/clear invalidation, and 3D ray-march missing-block inspection.
- **Unified Vanilla Craftability Solver & BOM/Modal Hints**: `VanillaCraftabilitySolver` (backed by `ModRecipeCraftHelper.getRecipeIndex`, leaving modded namespaces on `ModRecipeCraftHelper`) recursively solves all vanilla `Crafting`, `Stonecutting`, `Smelting`, `Blasting`, and `Smoking` recipes (depth `4`, cycle-safe, shared virtual pool preventing double-counting), counts `#minecraft:logs` as `4` Planks (`2` per bamboo block), tracks dedicated furnace fuel + carried `FurnaceFuelTicks` (without double-subtracting reserved fuel reserves, pulling dedicated fuel from chests when smelting exceeds carried ticks), exempts renewable raw blocks (`Cobblestone`, `Stone`, `#minecraft:planks`, `#minecraft:logs`, `Sand`, `Red Sand`, `Dirt`, `Gravel`, `Netherrack`, `Basalt`, `Clay`) from exact-stock reservation deadlocks while keeping finite items (`Redstone`, `Iron Ingot`, `Quartz`, `Bow`, `Slime Ball`, `Glass`, `Glowstone`, `Hay Block`, `Redstone Torch`) protected, and emits concise `missingHint` strings. Backwards-compatible `craftableCount` + `missingHint` fields on `ResourceEstimateEntry` and `SyncConstructionSessionDetailPayload.MissingDetailEntry` power `§e⚙ +N craft` / `need <item>` statuses and tooltips in both `BlueprintResourceEstimatorModalScreen` and `UnfinishedBlueprintModalScreen` (and placement readiness in `ScepterWorldInteractionHelper`), while `MinionBuildGoal.scavengeNearbyContainers` and both bucket-withdrawal helpers (`MinionBuildGoal.withdrawBucketFromNearbyContainer`, `MinionWorldGatheringHelper.withdrawBucketFromNearbyContainers`) use cached storage lookup + full 54-slot `DoubleInventory` chests via `MinionInventoryStorageHelper.getContainerInventory` (including `OPEN`, `TAKE_ONLY`, and `Drain`-marked double chests), `ConstructionSession.isDismantleCompleteOrOnlyRefilledFluids` finishes water-mining sessions cleanly instead of stalling miners over refilled fluid sources, auto-offloads excess stacks on full `9/9` backpacks, pulls `#minecraft:logs`/raw inputs for multi-step vanilla chains, and stops after the first failed `canTryWaterBucket` scoop so empty buckets are never drained across chests. Step `1.5` uses a dedicated `nextCraftAttemptTick` cooldown separate from `nextAutonomousHarvestTick` (preventing silent resource-stall livelocks), blocked redstone components skip waiting out harvest cooldowns, `MinionEntity.resetBuildCooldowns()` clears per-minion retry/craft/harvest/claim cooldowns immediately on **Continue** and auto-wakeup, and `ConstructionSession.hasAvailableMaterialForAnyReadyTask` scans the full `128×64` storage range using `VanillaCraftabilitySolver.solveSingleItem` for multi-step vanilla auto-wakeup.
- **Exact Teleport Recall (`MinionEntity.beginExactRecall` / `findExactRecallDestination`)**: Explicit manual **Teleport** recalls snap minions directly to the commander's exact `(X, Y, Z)` coordinates rather than searching distant random safe spots (never dropping minions downward into caves beneath you). When recalling multiple minions, distributes them on a small non-suffocating horizontal fan-out ring (`0.65D` radius for $\le 6$ units, `1.0D` for $> 6$ units), nudges strictly **upward** (`dy = 1..3`) only if the exact cell is solid/suffocating before falling back to `findSafeTeleportDestination`, and automatically enables gentle Arcane Levitation (`setArcaneLevitating(true)`, `setNoGravity(true)`, `fallDistance = 0.0F`) when the commander is airborne over open space.
