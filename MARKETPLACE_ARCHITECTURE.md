# Blueprint Marketplace (SBM) — Mod Integration & Architecture

> **Client/Server Integration Reference for `sovereign-sim` (`v2.0.0`, Minecraft 1.21 Fabric)**  
> **Scope**: In-game Marketplace client, lossless `.blueprint.json` wire format, Mojang session verification boundary, bounded caching, and server-authoritative chunked world import.

---

## Table of Contents

- [1. Overview & Core Invariants](#1-overview--core-invariants)
- [2. Mod Module Topology (`sovereign-sim`)](#2-mod-module-topology-sovereign-sim)
- [3. Blueprint Wire Format & Local `.blueprint.json` Exchange](#3-blueprint-wire-format--local-blueprintjson-exchange)
- [4. Zero-Login Mojang Session Verification & Transport Safety](#4-zero-login-mojang-session-verification--transport-safety)
- [5. Bounded Client Caching & Offline Resilience](#5-bounded-client-caching--offline-resilience)
- [6. Community Safety, Creator Profiles & Moderation Overview](#6-community-safety-creator-profiles--moderation-overview)
- [7. In-Game UI, Chunked Networking & Server Governance](#7-in-game-ui-chunked-networking--server-governance)
- [8. Verification](#8-verification)

---

## 1. Overview & Core Invariants

The **Blueprint Marketplace (SBM)** allows players in **Sovereign AI Simulator: Arcane Strategy & Engineering** to capture structures in Survival or Creative, save portable `.blueprint.json` files locally, browse and inspect community vanilla and modded structures in 3D inside Minecraft, review survival Bills of Materials (BOMs) and required mod dependencies, publish survival-safe builds, organize builds into folders, follow creators, and report abusive content.

To ensure zero credential leakage, CurseForge/Modrinth compliance, and smooth client frame times, SBM separates the **Minecraft client/server mod (`sovereign-sim`)** cleanly from the hosted **Marketplace cloud service**:

1. **Zero Startup Network Activity**: On Minecraft launch or world join, `MarketplaceApiClient` and `MarketplaceAuthManager` make **zero** HTTP or Mojang `SessionService` requests. Online requests run strictly on demand when the player explicitly opens the Marketplace, Notifications, or Creator UI (`[ 🛒 Market ]`, `[ 🚀 Share ]`, `[ 👤 Profile ]`).
2. **Zero-Login Mojang Session Proof**: Players never create marketplace passwords or separate accounts. Authenticated actions use Mojang's official `joinServer` / `hasJoined` proof flow on demand. Your Mojang `accessToken` is **never** sent to SBM.
3. **Survival-Safe Cloud Builds (Vanilla & Modded)**: Cloud blueprints support both `minecraft:` and survival-placeable modded blocks (`64×96×64` max bounds, `15–25,000` blocks enforced in-game by `MarketplaceConfig.MIN_PUBLISH_BLOCKS` while the cloud backend accepts `3–25,000`, `512 KB` JSON limit, `4,096` max palette entries, top-`5` `paletteSummary`, `<= 32` external mod namespaces, creative/unbreakable blocks blocked). `validateForPublish` populates `isModded`, `requiredMods`, `moddedBlockCount`, and `paletteColors` automatically without stripping modded blocks, while `[ 📥 Add to My World ]` runs a zero-login 2-step local compatibility check (`FabricLoader.isModLoaded` + `Registries.BLOCK.containsId`) and surfaces missing mods in `RequiredModsModalScreen` (`[ 📦 Mods ]`) with safe Modrinth/CurseForge links.
4. **Downloads-Only Discovery**: Community builds rank by time-decayed download velocity, total downloads, recency, and editorial curation (no like buttons or vote-brigading).
5. **Text-Only Safe Profiles**: Creator profiles support a short text `bio` (`240` chars), up to `3` pinned builds (`CreatorPinBuildsModalScreen`), unlimited flat folders, and handles for `7` allowlisted platforms (`YouTube`, `Twitch`, `BuyMeACoffee`, `CurseForge`, `X`, `TikTok`, `Instagram`). Arbitrary external URLs and Discord invites are rejected.
6. **Server-Authoritative World Mutation**: Importing any cloud or local blueprint into a world is validated server-side in `ModNetworking.handleVerifiedCustomBlueprint` before persisting to `CustomBlueprintManager`, honoring per-server admin limits in `config/sovereign-sim/marketplace_server.json`.

### System Boundary

```mermaid
flowchart TB
    subgraph MC["Minecraft 1.21 Client & Server (sovereign-sim)"]
        UI["In-Game GUI (Marketplace, Publish, Profile, Report, Explorer)"]
        NET_MC["MarketplaceApiClient & MarketplaceAuthManager (4-Thread Daemon Pool)"]
        CACHE["MarketplaceSessionCache (Bounded RAM LRU + 50 MB Disk Cache)"]
        CODEC["BlueprintJsonCodec & BlueprintFileIO (.blueprint.json)"]
        SRV["Fabric Server (ModNetworking → CustomBlueprintManager / Builders)"]
    end

    MOJANG["Mojang SessionService (joinServer / hasJoined)"]
    CLOUD["SBM Cloud Service & Web Portal (HTTPS API + /guide + /feedback)"]

    UI --> CACHE
    UI --> NET_MC
    UI --> CODEC
    UI -->|"Chunked GZIP C2S CustomPayload"| SRV
    NET_MC -->|"1. joinServer (accessToken stays with Mojang)"| MOJANG
    NET_MC -->|"2. On-Demand HTTPS + Short-Lived Session Token"| CLOUD
    CLOUD -->|"3. hasJoined Session Proof"| MOJANG
```

---

## 2. Mod Module Topology (`sovereign-sim`)

| Layer                              | Package / Path                                    | Key Responsibilities                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                             |
| :--------------------------------- | :------------------------------------------------ | :----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Shared Codec & Models**          | `src/main/java/com/example/marketplace/`          | `MarketplaceConfig` (`CLIENT_VERSION = "2.0.0"`, `MAX_REQUIRED_MODS = 32`, `MAX_HTTP_RESPONSE_BYTES = 2 MB`, folder name normalization & destructive folder-delete confirmation phrase matching), `MarketplaceServerConfig` (`config/sovereign-sim/marketplace_server.json` kill switches & caps), `MarketplaceModCompat` (Modrinth/CurseForge URL allowlist & lookup, custom-script guards), `BlueprintJsonCodec` (`paletteColors`, `validateForPublish`, `stripRestrictedBlocks`, deterministic SHA-256 `contentHash`), `BlueprintFileIO`, `MarketplaceCategory`, `MarketplaceCategoryRegistry`, `MarketplaceSocialPlatform`, `MarketplaceModels` (`CreatorBundle`, `BundleDeleteMode`, `CreatorStanding`, `NotificationItem`), plus bundled `marketplace/categories.json` (`51` offline categories; syncs live to `69` active cloud categories).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                        |
| **Server Networking & Validation** | `src/main/java/com/example/network/`              | `ChunkedBlueprintUploadPayload` (`<= 20 KB` GZIP C2S chunks beneath Minecraft 1.21's `32,767`-byte cap), `BlueprintChunkReassembler` (`<= 40` chunks, `<= 512 KB` compressed, `<= 1 MB` decompressed zip-bomb cap), `SyncCustomBlueprintsChunkPayload` (`<= 200 KB` GZIP S2C catalog chunks beneath the `1 MB` cap), `CustomBlueprintSyncReassembler`, and `ModNetworking.handleVerifiedCustomBlueprint` / `handleDeleteCustomBlueprint` (bounds `64×96×64`, survival safety, empty-payload guard, server kill switches, host/OP shared-catalog delete gating, non-admin upload throttling, and rejection sync).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                               |
| **Client Network & Cache**         | `src/client/java/com/example/client/marketplace/` | `MarketplaceApiClient` (on-demand async HTTP/2 client, `Redirect.NEVER`, strict origin/URL validation, `2 MB` bounded response reader, unified `formatFetchErrorMessage`, transient offline stale-feed fallback), `MarketplaceAuthManager` (in-RAM short-lived session token, Mojang `joinServer`, upfront `getOnlineSessionIssue()` checks, `statusException` error parsing, silent renewal only for players already verified in the current launch), `MarketplaceSessionCache` (bounded RAM LRU + lazy 1-hour TTL on feeds/creators/profiles/categories + `50 MB` disk payload cache + `BlueprintRegistry` version-cached `contentHash` world-catalog matching + `ModdedFilter`-keyed feeds + optimistic bundle/build/profile mutation patching).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                          |
| **Client Marketplace UI**          | `src/client/java/com/example/client/gui/`         | `MarketplaceDisclaimerModalScreen` (first-time UGC/safety/external-link acknowledgment persisted locally in `cache/marketplace/disclaimer_ack.json`), `MarketplaceScreen` (`🔔` notification inbox with `Filter: All ▾` dropdown and `↻` Refresh/Sign-In, live `Banned`/`Deleted`/`Profile` status pill, `All`/`Vanilla`/`Modded` filter, searchable categories, clickable `📁 Bundle: <Name>` jumps, private per-world `✔` badges & `✔ In Your World` import locks, `[ ℹ Info ]` popup, `[ 📋 BOM ]` check, `[ 📦 Mods ]` gating, and self-report hiding), `RequiredModsModalScreen`, `NotificationDetailScreen` (`https://` via `ConfirmLinkScreen`, `sbm://blueprint/<id>` & `sbm://creator/<uuid>` deep links, 2-stage 30-day self-service account deletion prompts, informational personal delete, appeal helper buttons), `Blueprint3DPreviewWidget` (`L-Drag` orbit + `Cmd/Ctrl + L-Drag` pan, backed by `VoxelPreviewRenderHelper` + front-to-back block hover tooltips), `CategoryDropdownWidget`, `FeedTabDropdownWidget`, `BundleDropdownWidget`, `MarketplacePublishModalScreen`, `MarketplaceReportModalScreen`, `CreatorProfileScreen` (folders, archive/unarchive, delete, live standing meter, suspended/deleted status cards), `CreatorBlueprintArchiveModalScreen`, `CreatorBlueprintDeleteModalScreen`, `CreatorFoldersModalScreen`, `CreatorFolderDeleteModalScreen`, `CreatorProfileEditScreen` (3-slot pinned strip + draft preservation), and `CreatorPinBuildsModalScreen` (searchable, folder-filterable, sortable full-catalog pin picker), wired from `CommandScepterScreen` and `BlueprintExplorerScreen`. |

---

## 3. Blueprint Wire Format & Local `.blueprint.json` Exchange

### Canonical Blockstate Encoding (`BlueprintJsonCodec.java`)

Every blueprint payload uses a palette-indexed sparse coordinate format (`formatVersion = 1`):

```json
{
	"formatVersion": 1,
	"palette": [
		"minecraft:stone_bricks",
		"minecraft:oak_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]"
	],
	"paletteColors": ["#9D9D97", "#8F7748"],
	"blocks": [
		[0, 0, 0, 0],
		[1, 0, 0, 1]
	]
}
```

- **Canonical Property Sorting**: Blockstate properties (`[k=v,...]`) are sorted lexicographically by property name so identical blocks always produce identical strings and deterministic hashes.
- **Map-Color Palette Hints (`paletteColors`)**: Encoded beside `"palette"` using each block's `getDefaultMapColor()` hex RGB so both in-game and web 3D previews tint vanilla and modded blocks accurately.
- **Bed Normalization**: `BedBlock.OCCUPIED` is normalized to `false` during encode and decode so occupied beds never cause placement or hash drift.
- **Collision-Safe Missing-Block Reporting**: During decode (`decodeBlueprintWithReport` / `decodeBlockState`), any block ID missing from `Registries.BLOCK` (such as an uninstalled mod block) is reported cleanly without crashing, allowing `MarketplaceScreen` / `RequiredModsModalScreen` to lock cloud imports (`🔒 Missing Mods`) while keeping local `.blueprint.json` files inspectable offline.
- **Deterministic SHA-256 Content Hash (`contentHash`)**: Coordinates are origin-normalized to `(0, 0, 0)`, sorted by `(y, x, z)` ascending, and hashed via SHA-256 over `"x,y,z=stateSpec\n"`. Published payloads are re-validated and measured authoritatively on the server to prevent spoofed dimensions, block counts, or duplicate submissions.

### Hard Structural Limits & Compatibility Tiers

| Constraint                         | Value                                                                                                                                                                                                                                                                                                              | Enforced In                                                   |
| :--------------------------------- | :----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | :------------------------------------------------------------ |
| Max Bounding Box (`X × Y × Z`)     | `64 × 96 × 64` blocks                                                                                                                                                                                                                                                                                              | `MarketplaceConfig`, `ModNetworking`, cloud publish validator |
| Block Count Window (Cloud Publish) | `15` min – `25,000` max non-air blocks in-game (`MarketplaceConfig.MIN_PUBLISH_BLOCKS = 15`; cloud backend accepts `3`–`25,000`) | `MarketplaceConfig`, `BlueprintJsonCodec`, cloud validator    |
| Max Payload Size                   | `512 KB` (`524,288` bytes UTF-8)                                                                                                                                                                                                                                                                                   | `MarketplaceConfig`, cloud publish validator                  |
| Max Distinct Palette States        | `4,096` states (`paletteSummary` top `5`; `paletteColors` emitted per palette entry)                                                                                                                                                                                                                               | `MarketplaceConfig`, `BlueprintJsonCodec`, cloud validator    |
| Max Required Mod Namespaces        | `32` external mods (excluding Sovereign Simulator's own namespace)                                                                                                                                                                                                                                                 | `MarketplaceConfig.MAX_REQUIRED_MODS`, `MarketplaceModCompat` |
| Forbidden Cloud Blocks             | Restricted/creative/unbreakable vanilla & modded blocks (e.g., `air`, `barrier`, `light`, `command_block` variants, `structure_*`, `jigsaw`, `spawner`, `trial_spawner`, `vault`, `bedrock`, `reinforced_deepslate`, portals, `budding_amethyst`, `hardness < 0`); survival-placeable modded blocks allowed intact | `BlueprintJsonCodec.validateForPublish` / `stripRestrictedBlocks` |
| Compatibility Tier Mapping         | `resolveCompatTier("1.21")` / `"1.21.1"` -> `12100`; `1.21.2` -> `12102`; feeds filter builds compatible with the viewer's game tier                                                                                                                                                                               | `MarketplaceConfig.resolveCompatTier`                         |

### Local `.blueprint.json` Workflow (`BlueprintFileIO.java`)

- **Save Locally (`[ 💾 Save Local ]`)**: Writes pretty-printed JSON (metadata + payload) into `<gameDir>/blueprints/<sanitized_name>.blueprint.json`, appending `_2`, `_3`, ... to avoid overwriting existing files.
- **Local Tab Scan & Safe Deletion**: Reads `<gameDir>/blueprints/*.blueprint.json` offline (ignoring malformed or oversized `> 1 MB` files) and supports confirmed file deletion via `MarketplaceScreen`'s `🗑` button (`BlueprintFileIO.deleteLocalBlueprint`, enforcing directory containment and `.blueprint.json` extension checks without removing copies already imported into worlds).
- **World Import IDs & Private Duplicate Protection**: Imported builds receive deterministic canonical `sbm_<slug>` IDs (`BlueprintJsonCodec.canonicalImportId`), while `MarketplaceSessionCache.isBlueprintInWorld` and `ModNetworking.handleVerifiedCustomBlueprint` match both `sbm_<slug>` IDs and local SHA-256 `contentHash` digests (`BlueprintJsonCodec.computeContentHashSafe`). This locks **`✔ In Your World`** / **`⏳ Importing...`** and renders private per-world **`✔`** badges locally in memory without uploading private builds—automatically unlocking if you remove that blueprint from your world catalog.

---

## 4. Zero-Login Mojang Session Verification & Transport Safety

Public read actions (browsing feeds, categories, leaderboards, public profiles, and downloading blueprints) work anonymously. Authenticated actions (`Following`, publishing, editing, archiving/deleting, profile/folder edits, following, reporting, and personal notifications) invoke `MarketplaceAuthManager.ensureSessionToken` strictly on demand:

```mermaid
sequenceDiagram
    autonumber
    participant Mod as Minecraft Client (MarketplaceAuthManager)
    participant API as SBM Cloud API
    participant Mojang as sessionserver.mojang.com

    Mod->>API: Request short-lived auth challenge for username
    API-->>Mod: Challenge serverId and signed challenge token
    Mod->>Mojang: joinServer(uuid, accessToken, serverId)
    Mojang-->>Mod: 204 No Content (session proof recorded)
    Mod->>API: Verify username, serverId, and challenge token
    API->>Mojang: hasJoined(username, serverId)
    Mojang-->>API: Verified Mojang UUID and username
    API-->>Mod: Short-lived session token and account standing flags
    Note over Mod: Token cached strictly in RAM (never written to disk), accessToken never leaves Mojang, 401 retries once, and foreign API origins are rejected
```

- **Offline / Cracked Accounts**: Missing `accessToken`, `"0"`, or `AccountType.LEGACY` is detected upfront via `MarketplaceAuthManager.getOnlineSessionIssue()` across Publish, Report, Edit Profile, and Own Profile screens, failing cleanly without crashing while keeping offline `.blueprint.json` browsing and importing fully available.
- **Hardened Mod HTTP Client (`MarketplaceApiClient` & `MarketplaceAuthManager`)**:
  - Uses `HttpClient.Redirect.NEVER` to block unexpected redirect chains.
  - Enforces a `2 MB` bounded response size cap (`MarketplaceConfig.MAX_HTTP_RESPONSE_BYTES` via `sendBounded` / `readBoundedUtf8`).
  - Validates every API path through `resolveApiUrl` (rejecting foreign origins, protocol-relative paths, embedded userinfo, or scheme/port mismatches) and validates final account-deletion links via `validateFinalDeletionUrl` before passing URLs to `ConfirmLinkScreen`.
  - Never sends unauthenticated `?viewerUuid=` or body `downloaderUuid` spoofing fields—viewer follow state and authenticated install attribution rely strictly on verified session tokens.
  - Suspended accounts retain read-only access to their personal notification inbox and standing status so they can inspect restriction reasons, copy their Profile ID, and open the pre-filled appeal form; retrying a write re-verifies live so mid-session unbans recover without restarting Minecraft.

---

## 5. Bounded Client Caching & Offline Resilience

```mermaid
flowchart LR
    MC["In-Game UI"] --> RAM["RAM LRU Cache (100 Feeds / 20 Creators / 40 Profiles / 5 Payloads)"]
    RAM -->|"Payload Miss"| DISK["Local Disk Cache (cache/marketplace, 200 files / 50 MB max)"]
    DISK -->|"Miss"| API["SBM Cloud API (HTTPS)"]
    API -.->|"Offline / Unreachable"| LOCAL["Offline Local Mode (blueprints/ + Stale Feed Fallback)"]
```

1. **Bounded RAM LRU (`MarketplaceSessionCache.java`)**: Caps per-launch RAM at `100` feed pages, `20` creator leaderboard pages, `40` creator profiles, and `5` decoded `StructureBlueprint` 3D payloads.
2. **Lazy 1-Hour Feed TTL (`MarketplaceConfig.FEED_CACHE_TTL_MS = 3,600,000 ms`)**: Global feeds, `Top Creators`, creator profiles, and category lists refresh lazily after 1 hour with zero background polling timers. Transient server/network failures fall back gracefully to cached stale feed/creator pages with a status notice (while `4xx` validation/auth errors surface directly). In-flight `cacheGeneration`, `followingEpoch`, and `ownMutationSeq` guards stop stale async responses from overwriting newer state.
3. **Bounded Disk Payload Cache**: Compact UTF-8 JSON payloads are stored in `<gameDir>/cache/marketplace/` up to `200` files / `50 MB` with oldest-first eviction (`pruneDiskCacheIfNeeded`).
4. **Optimistic Real-Time Write Patching & Page Refill**: Publishing, editing, archiving, deleting, folder changes, profile updates, follows, and installs immediately update fresh in-memory caches and evict underfilled/shifted feed pages (`pruneHiddenIdsFromFeedPagesLocked`) so Marketplace refills cleanly to `5` cards per page. Notifications use a `60s` TTL (`NOTIFICATION_CACHE_TTL_MS`); players who already verified earlier in the launch renew their session silently so personal notifications and read receipts continue smoothly.
5. **Offline & Cold-Start Resilience**: When offline or unreachable, `MarketplaceApiClient` degrades cleanly into Local Mode (`<gameDir>/blueprints/` + `51` bundled offline categories, syncing live to `69` cloud categories when online) and automatically retries transient `502`/`503`/`504` responses or temporary `IOException` errors with jittered backoff.

---

## 6. Community Safety, Creator Profiles & Moderation Overview

- **Community Content Disclaimer (`MarketplaceDisclaimerModalScreen`)**: First-time players acknowledge UGC warnings, moderation reporting (`⚑`), external link notices, and links to the live Terms of Service (`/terms-of-service`) and Privacy Policy (`/privacy-policy`) before entering `[ 🛒 Market ]` or `[ 🚀 Share ]`, persisted locally in `cache/marketplace/disclaimer_ack.json` and synced once authenticated.
- **Server-Side Validation & Content Safety**: Published titles, descriptions, bios, folder names, reports, and payloads are validated server-side against content safety, survival-block, structural-integrity, and rate-limit rules—with zero third-party AI/LLM providers receiving player content.
- **Standing Ladder, Non-Destructive Bans & Appeals**: Repeat violations escalate through timed restrictions and profile locks with clean-time step-down recovery, while bans remain non-destructive so successful appeals can restore profiles intact. Moderation notices arrive in-game under `🔔` with the player's **Profile ID** (`[ 📋 Copy Profile ID ]`) and a pre-filled **`[ 🔗 Open Appeal ]`** link to `/feedback`.
- **2-Stage 30-Day Self-Service Account Deletion**: Creators can request or cancel account deletion via `/feedback` and manage both timed confirmation stages directly from `NotificationDetailScreen` (`sbm://account/delete-confirm`) and `CreatorProfileScreen`. Ignoring a prompt expires safely with zero deletion risk; final confirmation requires a single-use tokenized web page (`/delete-account`).

---

## 7. In-Game UI, Chunked Networking & Server Governance

- **Zero Render-Thread Stalls**: `MarketplaceApiClient` executes network I/O on a dedicated 4-thread daemon pool (`SBM-Marketplace-Worker`), separate from `HttpClient`'s internal async callback executor, marshaling UI updates onto `MinecraftClient.execute(...)`.
- **Interactive 3D Previews (`Blueprint3DPreviewWidget.java`)**: Renders cloud and local blueprints in real time via `VoxelPreviewRenderHelper` (`[-0.5, +0.5]` slabs/stairs, `BakedQuad` / `FabricBakedModel` non-full shapes, neutral Overworld biome tinting, baked AO, `getDefaultMapColor()` modded fallback, and front-to-back block hover tooltips), alongside `[ ℹ Info ]`, `[ 📋 BOM ]`, and `[ 📦 Mods ]`.
- **No-Blur Modal Discipline**: Marketplace and creator modals suppress Gaussian background blur (`applyBlur` / `renderBackground`) so 3D previews and dialogs stay crisp across all UI scales.
- **Chunked GZIP C2S & S2C Transfer**:
  - **C2S Uploads**: Minecraft 1.21 caps serverbound (`C2S`) custom payloads at `32,767` bytes. All Marketplace imports (`marketplaceImport = true`) and custom blueprints over `1,200` blocks stream via `ChunkedBlueprintUploadPayload` (`<= 20,000`-byte GZIP chunks). Server-side `BlueprintChunkReassembler` enforces `<= 40` chunks, `<= 512 KB` compressed, `<= 1 MB` decompressed zip-bomb limit, `30s` timeout, and cleanup on disconnect/shutdown.
  - **S2C Catalog Sync**: Minecraft 1.21 caps clientbound (`S2C`) custom payloads at `1,048,576` bytes (`1 MB`). Catalogs exceeding `30,000` total blocks switch automatically to `SyncCustomBlueprintsChunkPayload` (`<= 200,000`-byte GZIP chunks, up to `16 MB` decompressed), reassembled client-side by `CustomBlueprintSyncReassembler`.
- **SMP Server Safety & Shared Catalog Governance**:
  - `ModNetworking.handleVerifiedCustomBlueprint` enforces survival-placeable blocks (`BlueprintBlock.isSurvivalPlaceableBlock`), `MAX_BLOCKS` (`25,000`), `MAX_DIM` / `MAX_HEIGHT` (`64×96×64`), non-admin custom upload throttling (`2s` cooldown / `500`-build catalog cap), and server admin kill switches from `config/sovereign-sim/marketplace_server.json` (`allowCloudMarketplaceImports`, `maxServerImportBlocks`, `importCooldownSeconds`).
  - `ModNetworking.handleDeleteCustomBlueprint` restricts deleting blueprints from a shared server catalog to the world host (`isHost`) or `SovereignPermissions.isAdmin` (`OP` level 2 / `sovereign.admin`), reconciling client state via `rejectCustomBlueprint` on denial (while local `.blueprint.json` deletion under `📂 Local` remains per-player).
- **Production Endpoints**: `MarketplaceConfig.DEFAULT_API_BASE_URL` points to `https://sovereign-simulator.vercel.app`, and `MarketplaceConfig.getQuickGuideUrl()` resolves `https://sovereign-simulator.vercel.app/guide/quick-start` for the Command Hub **`▶ Quick Guide`** button and Mod Menu links.

---

## 8. Verification

Run the mod's automated headless unit and contract test suite (covering `SovereignMarketplaceTest`, `MarketplaceScreenLayoutTest`, `BlueprintResourceEstimatorModalScreenTest`, `VoxelPreviewRenderHelperTest`, and all gameplay/networking suites) via:

```bash
./gradlew test --rerun-tasks
```
