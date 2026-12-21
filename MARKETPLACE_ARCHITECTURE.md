# Blueprint Marketplace (SBM) — System Architecture

> **Architectural Specification & Cross-Repository Technical Reference**  
> **Ecosystem**: Minecraft 1.21 Fabric Mod (`sovereign-sim` `v2.0.0`) -> Next.js 16 + Neon Serverless Postgres Backend (`sovereign-sim-web`)  
> **Updated**: December 2026

---

## 1. Executive Overview & Core Invariants

The **Blueprint Marketplace (SBM)** enables players in **Sovereign AI Simulator: Arcane Strategy & Engineering** to capture structures in Survival/Creative, export portable `.blueprint.json` files locally, browse and preview community vanilla and modded structures in 3D inside Minecraft, inspect survival Bills of Materials (BOMs) and required mod dependencies, publish survival-safe blueprints to the cloud, follow creators, and participate in self-regulating community moderation.

To guarantee zero credential leakage, CurseForge/Modrinth compliance, and smooth frame times inside Minecraft, SBM is split strictly across two repositories with an explicit boundary between the **game client/server** (`sovereign-sim`) and the **cloud API & moderation portal** (`sovereign-sim-web`).

### Architectural Invariants

1. **Zero Startup Network Activity**: On Minecraft launch or world join, `MarketplaceApiClient` and `MarketplaceAuthManager` make **zero** HTTP or Mojang `SessionService` requests. Network activity begins only when the player explicitly opens the Marketplace or Creator UI (`[ 🛒 Market ]`, `[ 🚀 Share ]`, `[ 👤 ]`).
2. **Zero-Login Silent Mojang Authentication**: Players never create passwords or accounts for the marketplace. Write operations authenticate silently using Mojang's official `joinServer` / `hasJoined` proof flow. The player's Mojang `accessToken` is **never** sent to Vercel or Neon.
3. **Survival-Safe Cloud Builds (Vanilla & Modded)**: Cloud blueprints support both `minecraft:` and survival-placeable modded blocks (`64×64×64` max bounds, `15–25,000` blocks, `512 KB` JSON limit, `4,096` max palette entries, `<= 32` distinct required mod namespaces, creative/unbreakable block IDs forbidden). `validateForPublish` automatically populates `isModded`, `requiredMods`, `moddedBlockCount`, and `paletteColors` without stripping modded blocks; `[ 📥 Add to My World ]` enforces a zero-login 2-step local check (`FabricLoader.isModLoaded` + `Registries.BLOCK.containsId`) and surfaces missing dependencies in `RequiredModsModalScreen` (`[ 📦 Mods ]`) with safe Modrinth/CurseForge links.
4. **Downloads-Only Meritocracy (No Likes/Ratings)**: Builds are ranked strictly by `downloads`, `newest`, `featured`, and time-decayed `trending` to eliminate vote-brigading and rating manipulation.
5. **Text-Only Safe Profiles**: Creator profiles support a short text `bio` (`240` chars), top `3` pinned builds (managed via a 3-slot strip and searchable, folder-filterable, sortable `CreatorPinBuildsModalScreen` picker over the full active non-archived catalog), and handles for `7` allowlisted platforms validated on both client and server (`YouTube`, `Twitch`, `BuyMeACoffee`, `CurseForge`, `X`, `TikTok`, `Instagram`). Arbitrary URLs and Discord invites are rejected everywhere.
6. **Two-Layer Deterministic Moderation**: Abuse prevention runs with zero third-party AI API keys—combining **Layer 1 live request gatekeeping** (homoglyph/leetspeak profanity, defanged link filtering, fresh-account Day-1 caps, escalating cooldowns, crowd auto-quarantine) with **Layer 2 admin Rule Triage** (grouped `0–100` risk scoring, 3D geometry & 2D billboard detection, Levenshtein category deduplication, and audit logging).
7. **Server-Authoritative World Mutation**: Importing a downloaded cloud or local blueprint into a Minecraft world is validated server-side in `ModNetworking.handleCreateCustomBlueprint` before persisting to `CustomBlueprintManager`.

### System Topology

```mermaid
flowchart TB
    subgraph MC["Minecraft 1.21 Client & Integrated/Dedicated Server (sovereign-sim)"]
        UI["In-Game GUI Screens (Marketplace, Publish, Profile, Report, Explorer)"]
        NET_MC["MarketplaceApiClient & MarketplaceAuthManager (4-Thread Daemon Worker)"]
        CACHE["MarketplaceSessionCache (Bounded LRU RAM + 50MB Disk Cache)"]
        CODEC["BlueprintJsonCodec & BlueprintFileIO (.blueprint.json)"]
        SRV["Fabric Server (ModNetworking -> CustomBlueprintManager / Builders)"]
    end

    MOJANG["Mojang SessionService (joinServer / hasJoined)"]

    subgraph CLOUD["SBM Web App & API (sovereign-sim-web / Vercel)"]
        API["/api/v1/* Mod REST API (Zod + Layer 1 Moderation)"]
        WEB["Web Portal (Landing /, /feedback, /creators/uuid, Legal Docs)"]
        ADMIN["Admin Console (/admin, /api/admin/*, 3D Canvas Preview, Layer 2 Triage)"]
    end

    DB[("Neon Serverless Postgres (15 Tables + pg_trgm + GIN Indexes)")]

    UI --> CACHE
    UI --> NET_MC
    UI --> CODEC
    UI -- "Import C2S CustomPayload" --> SRV
    NET_MC -- "1. joinServer (accessToken stays with Mojang)" --> MOJANG
    NET_MC -- "2. REST HTTPS + 30m HS256 JWT" --> API
    API -- "3. hasJoined Verification" --> MOJANG
    API --> DB
    WEB --> DB
    ADMIN --> DB
```

---

## 2. Codebase & Module Topology

### Minecraft Mod (`sovereign-sim`)

| Layer                              | Package / Path                                    | Key Responsibilities                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                          |
| :--------------------------------- | :------------------------------------------------ | :------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| **Shared Codec & Models**          | `src/main/java/com/example/marketplace/`          | `MarketplaceConfig` (`CLIENT_VERSION = "2.0.0"`, `MAX_REQUIRED_MODS = 32`, bundle name normalization & destructive folder-delete phrase matching), `MarketplaceServerConfig` (`config/sovereign-sim/marketplace_server.json` kill switches), `MarketplaceModCompat` (Modrinth/CurseForge URL allowlist & lookup, custom-script guards), `BlueprintJsonCodec` (incl. `paletteColors`, `validateForPublish` & `stripRestrictedBlocks`), `BlueprintFileIO`, `MarketplaceCategory`, `MarketplaceCategoryRegistry`, `MarketplaceSocialPlatform`, `MarketplaceModels` (incl. `CreatorBundle` & `BundleDeleteMode`), plus bundled `marketplace/categories.json` (`51` categories).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
| **Server Networking & Validation** | `src/main/java/com/example/network/`              | `ChunkedBlueprintUploadPayload` (`20 KB` GZIP C2S chunks beneath Minecraft 1.21's `32,767`-byte cap), `BlueprintChunkReassembler`, `SyncCustomBlueprintsChunkPayload` (`200 KB` GZIP S2C catalog chunks beneath the `1 MB` cap), `CustomBlueprintSyncReassembler`, and `ModNetworking.handleVerifiedCustomBlueprint` (bounds `64×64×64`, survival safety, empty-payload guard, server admin kill switches, and rejection sync).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                               |
| **Client Network & Cache**         | `src/client/java/com/example/client/marketplace/` | `MarketplaceApiClient` (lazy on-demand async HTTP/2 client + `createBundle`/`renameBundle`/`deleteBundle` + `formatFetchErrorMessage` unified HTTP/network formatting + transient offline stale-feed fallback), `MarketplaceAuthManager` (in-RAM 30m JWT, Mojang `joinServer`, `getOnlineSessionIssue()` pre-checks, `statusException` JSON error parsing, silent renewal only for players already verified this launch), `MarketplaceSessionCache` (bounded RAM LRU + lazy 1-hour TTL on feeds/creators/profiles/categories + disk payload cache + `BlueprintRegistry` version-cached `contentHash` world-catalog matching + `ModdedFilter`-keyed feeds + optimistic bundle/build/profile mutation patching).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                |
| **Client Marketplace UI**          | `src/client/java/com/example/client/gui/`         | `MarketplaceDisclaimerModalScreen` (first-time UGC/safety/external-link/Terms & Privacy acknowledgment persisted in `cache/marketplace/disclaimer_ack.json` before `MarketplaceScreen` / `MarketplacePublishModalScreen`), `MarketplaceScreen` (top header `🔔` notification badge + live `Banned`/`Deleted`/`Profile` status pill + 7/page paginated dropdown with non-overlapping `Filter: All ▾` dropdown defaulting to `All`, **`↻` Refresh** also triggering Mojang sign-in when unauthenticated via `handleNotifRefreshClicked` with offline global fallback and live Profile/`Following` sync, creator/UUID search pass-through, `All`/`Vanilla`/`Modded` filter placed below Search with sequence-guarded auto-select #1, clickable `📁 Bundle: <Name>` details label jumping to creator folder view, single-click `Close`/`✕` exit bypassing open dropdowns and parent-unwrapping against `CreatorProfileScreen` screen stacking, private per-world `✔` list badges + ID/hash `✔ In Your World` import locks, `[ ℹ Info ]` scrollable full title/description/metadata popup (mutually exclusive with `[ 📋 BOM ]`), `[ 📦 Mods ]` gating, and self-report hiding), `RequiredModsModalScreen` (`Installed` / `Update Needed` / `Missing` + safe Modrinth/CurseForge links), `NotificationDetailScreen` (external `https://` via `ConfirmLinkScreen`, in-game `sbm://blueprint/<id>` & `sbm://creator/<uuid>` deep links, `sbm://account/delete-confirm` 2-stage 30-day confirm/final-page/cancel footer, informational personal message `[ 🗑 Delete ]` gated via `canDelete()`, plus appeal footer with `Copy Profile ID` & `Open Appeal`), `Blueprint3DPreviewWidget` (`L-Drag` orbit + `Cmd/Ctrl + L-Drag` pan, backed by `VoxelPreviewRenderHelper`: `[-0.5, +0.5]` half-slabs & stairs, `BakedQuad` + `FabricBakedModel.emitBlockQuads` non-full geometry, `VoxelShape`-aware opacity & `RenderLayers` translucency, neutral Overworld biome block-atlas textures, `BlockEntityRenderer` & particle-sprite silhouettes, baked 4-corner AO, and `getDefaultMapColor()` modded fallback + front-to-back block hover tooltips), `CategoryDropdownWidget`, `FeedTabDropdownWidget`, `BundleDropdownWidget`, `MarketplacePublishModalScreen` (with optional `Folder:` assignment & `sbm_*` download re-upload blocking), `MarketplaceReportModalScreen` (with self-report blocking), `CreatorProfileScreen` (`[ 📁 Folders ]` manager + `BundleDropdownWidget` filter, separate `[📦 Archive / ♻ Unarchive]` via `CreatorBlueprintArchiveModalScreen` and `[🗑 Delete]` via `CreatorBlueprintDeleteModalScreen` with unblurred rendering, private per-world `✔` badges on pinned & build rows, completes own-profile Mojang sign-in before querying creator record, live `Standing` strike tier meter via `/api/v1/creators/me/status`, live 5s status polling, `Copy Profile ID`, **Account Banned** card w/ reason + `Submit Appeal` even when user data was purged, **Account Deleted (7-Day Cooldown)** card, and active deletion timer banner with `✖ Cancel Delete`), `CreatorBlueprintArchiveModalScreen`, `CreatorBlueprintDeleteModalScreen`, `CreatorFoldersModalScreen` (with live `🔍 Search folders...` filtering + inline rename), `CreatorFolderDeleteModalScreen` (offering `Ungroup All & Delete Folder` or phrase-confirmed `Delete Folder & N Blueprint(s)`), `CreatorProfileEditScreen` (3-slot pinned strip with `✕` unpin, `◀`/`▶` reordering, click-empty-slot support, draft bio/handle preservation, and **`[ 📌 Choose Builds… ]`** launcher), `CreatorPinBuildsModalScreen` (unblurred searchable, `BundleDropdownWidget` folder-filtered, sortable `Installs`/`Newest`/`A-Z`/`Pinned`, paginated picker over all active non-archived builds with `#1`/`#2`/`#3` reorder tray), wired from `CommandScepterScreen` and `BlueprintExplorerScreen` (`[ 💾 Save Local ]` + `[ 🚀 Share ]` + 3D block hover tooltips). |

### Web App, API & Moderation Backend (`sovereign-sim-web`)

| Layer                 | Path                            | Key Responsibilities                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                    |
| :-------------------- | :------------------------------ | :---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **App Pages & Proxy** | `app/`, `proxy.ts`              | Next.js `16.4.6` App Router (`cacheComponents: true`). `/` (studio landing + `HeroSecondaryCta` Suspense swap), `/feedback` (incl. `DELETE_ACCOUNT` & `CANCEL_ACCOUNT_DELETION`), `/delete-account` (`noindex` tokenized single-use final confirmation page), `/creators/[uuid]`, `/privacy-policy`, `/terms-of-service`, `/admin/login`, `/admin`, and optimistic cookie guard `proxy.ts`.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                             |
| **Public Mod API**    | `app/api/v1/`                   | REST route handlers covering health, auth challenge/verify (enforcing `banned_uuids` tombstones & 7-day `deleted_uuid_cooldowns`, read-only JWTs for notifications/status/delete-request/disclaimer), categories, blueprint browse/publish (with `blocked_blueprint_hashes` enforcement)/detail/edit/delete/install/report (partial `OPEN` unique indexes + 24h post-dismissal cooldown), creator leaderboard/profile/me/status/disclaimer/delete-request/follow/report, `/api/v1/account/delete` (tokenized final purge/cancel), notifications (`broadcasts`, authenticated merged inbox, read receipts), and feedback/appeals (supporting purged `banned_uuids` appeals).                                                                                                                                                                                                                                                                                                                                             |
| **Private Admin API** | `app/api/admin/`                | Authenticated admin endpoints (`auth`, `overview`, `reports`, `triage`, `blueprints` incl. hard-delete + hash blocklist & restore, `blocked-hashes`, `creators` incl. dashless UUID search, **Banned UUID Tombstones**, **Deleted Account Cooldowns**, `CLEAR_BUNDLE`, `CANCEL_DELETION`, `CLEAR_DELETION_COOLDOWN`, `PURGE_USER`, `PURGE_USER_AND_BAN`, & tombstone `UNBAN`, `creators/[uuid]` SBM-only Creator Inspector, `notifications`, `feature-candidates`, `categories`, `feedback` incl. appeal approve/deny & blueprint restore).                                                                                                                                                                                                                                                                                                                                                                                                                                                                             |
| **Domain Libraries**  | `lib/`                          | `db.ts` (lazy pooled `@neondatabase/serverless`), `auth.ts` (Mojang HMAC + player JWT checking `creators`, `banned_uuids`, & `deleted_uuid_cooldowns`), `admin-auth.ts` (SHA-256 timing-safe passphrase + cookie JWT), `validators.ts` (Zod schemas, appeals, deletion/cancel feedback types, text/link/palette/geometry rules), `account-deletion.ts` (2-stage 30-day self-service workflow, 3-day notification expiry, FK-safe user purge, `banned_uuids`, `deleted_uuid_cooldowns`), `disclaimer.ts` (monotonic audit sync), `bundles.ts` (`creator_bundles`), `blueprint-metrics.ts` (server-side bounds, palette summary & SHA-256 `contentHash` recomputation), `blueprint-moderation.ts` (hard-delete + `blocked_blueprint_hashes` + ban/unban tombstones), `notifications.ts` (50-item FIFO pruning preserving pinned moderation & `sbm://account/*` notices, milestone awards, `https://` + `sbm://` link validation), `restrictions.ts`, `rate-limit.ts`, `moderation.ts`, `serializers.ts`, `cache-tags.ts`. |
| **UI & Legal**        | `components/`, `content/legal/` | `AnimatedHero`, `AnimatedViewportSilhouette` (GSAP 4-phase loop), `AdminDashboardClient` (including `CreatorInspectorDialog` w/ deletion banner & purge controls, `Notifications` tab, `Feature Candidates` banner, `NotifyCreatorDialog`, `ConfirmActionDialog`, and Appeals/Restore queues), `VoxelPreviewCanvas` (HTML5 `<canvas>` isometric 3D preview + Y-slicer), `DeleteAccountClient` (`/delete-account`), `FeedbackFormClient`, `PRIVACY_POLICY.md`, `TERMS_OF_SERVICE.md`.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                    |

---

## 3. Blueprint Wire Format & Local File Exchange

### Canonical Blockstate Encoding (`BlueprintJsonCodec.java`)

Every blueprint payload is encoded using a palette-indexed sparse coordinate format (`formatVersion = 1`):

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
- **Map-Color Palette Hints (`paletteColors`)**: Encoded beside `"palette"` using each block's `getDefaultMapColor()` hex RGB so the companion web 3D canvas can tint both vanilla and modded blocks accurately.
- **Bed Normalization**: `BedBlock.OCCUPIED` is always normalized to `false` during encode and decode so occupied beds never cause placement/hash drift.
- **Collision-Safe Missing-Block Reporting & Skipping**: On decode (`decodeBlueprintWithReport` / `decodeBlockState`), if a block ID is absent from `Registries.BLOCK` (for example, a newer Minecraft version or uninstalled modpack block), missing IDs and namespaces are reported back to `MarketplaceScreen` / `RequiredModsModalScreen` so cloud imports can lock (`🔒 Missing Mods`), while 100%-modded `.blueprint.json` files remain visible in `📂 Local` without crashing.
- **SHA-256 Deduplication & Server-Side Metric Integrity (`contentHash`)**: Coordinates are origin-normalized to `(0,0,0)`, sorted by `(y, x, z)` ascending, and hashed via SHA-256 over `"x,y,z=stateSpec\n"` (`64`-char hex). On `POST /api/v1/blueprints/publish`, the backend **ignores client-supplied dimensions, block counts, palette summaries, and hashes** and authoritatively recomputes all of them directly from `payload` (`lib/blueprint-metrics.ts`), rejecting spoofed bounds (`> 64`), invalid block counts (`< 15` or `> 25,000`), and duplicate active builds (`HTTP 409`).

### Hard Structural Limits & Compatibility Tiers

| Constraint                         | Value                                                                                                                                                                                                                                                                                                              | Enforced In                                                         |
| :--------------------------------- | :----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | :------------------------------------------------------------------ |
| Max Bounding Box (`X × Y × Z`)     | `64 × 64 × 64` blocks                                                                                                                                                                                                                                                                                              | `MarketplaceConfig`, `publishBlueprintSchema`, `ModNetworking`      |
| Block Count Window (Cloud Publish) | `15` min – `25,000` max non-air blocks                                                                                                                                                                                                                                                                             | `MarketplaceConfig`, `BlueprintJsonCodec`, `publishBlueprintSchema` |
| Max Payload Size                   | `512 KB` (`524,288` bytes UTF-8)                                                                                                                                                                                                                                                                                   | `MarketplaceConfig`, `/api/v1/blueprints/publish`                   |
| Max Distinct Palette States        | `4,096` states (`paletteSummary` capped at top `12`; `paletteColors` emitted per palette entry)                                                                                                                                                                                                                    | `MarketplaceConfig`, `BlueprintJsonCodec`, `publishBlueprintSchema` |
| Max Required Mod Namespaces        | `32` external mods (excluding Sovereign Simulator's own namespace)                                                                                                                                                                                                                                                 | `MarketplaceConfig.MAX_REQUIRED_MODS`, `MarketplaceModCompat`       |
| Forbidden Cloud Blocks             | Restricted/creative/unbreakable vanilla & modded blocks (e.g., `air`, `barrier`, `light`, `command_block` variants, `structure_*`, `jigsaw`, `spawner`, `trial_spawner`, `vault`, `bedrock`, `reinforced_deepslate`, portals, `budding_amethyst`, `hardness < 0`); survival-placeable modded blocks allowed intact | `BlueprintJsonCodec.validateForPublish` / `stripRestrictedBlocks`   |
| Compatibility Tier Mapping         | `resolveCompatTier("1.21")` / `"1.21.1"` $\rightarrow$ `12100`; `1.21.2` $\rightarrow$ `12102`; feeds filter `mc_compat_tier <= viewerTier`                                                                                                                                                                        | `MarketplaceConfig.resolveCompatTier`, `lib/validators.ts`          |

### Local `.blueprint.json` Workflow (`BlueprintFileIO.java`)

- **Save Locally (`[ 💾 Save Local ]`)**: Writes pretty-printed JSON (full metadata + payload) into `<gameDir>/blueprints/<sanitized_name>.blueprint.json`, appending `_2`, `_3`, ... to avoid overwriting existing files.
- **Local Tab Scan & Safe Deletion**: Reads `<gameDir>/blueprints/*.blueprint.json` offline (ignoring malformed or oversized `> 1 MB` files) and supports confirmed in-game file deletion via `MarketplaceScreen`'s `🗑` button (`BlueprintFileIO.deleteLocalBlueprint`, enforcing directory containment and `.blueprint.json` extension checks while leaving any world-imported copies untouched).
- **World Import IDs & Duplicate Protection**: Downloaded/local builds imported into a world's `CustomBlueprintManager` receive deterministic canonical `sbm_<slug>` IDs (`BlueprintJsonCodec.canonicalImportId`), while `MarketplaceSessionCache.isBlueprintInWorld` and `ModNetworking.handleVerifiedCustomBlueprint` match **both** `sbm_<slug>` IDs and normalized SHA-256 `contentHash` digests (`BlueprintJsonCodec.computeContentHashSafe`, skipping partial decodes with missing modded blocks). This locks **`✔ In Your World`** / **`⏳ Importing...`** and surfaces private per-world **`✔`** badges on `MarketplaceScreen` and `CreatorProfileScreen` rows for both previously downloaded builds and self-published `custom_*` / local `.blueprint.json` builds—automatically unlocking again if the player deletes that blueprint from their world catalog, and arming the held `CommandScepterItem`.

---

## 4. Authentication & Security Architecture

### A. Player Authentication (Zero-Login Mojang Proof)

Player read endpoints (`GET /categories`, `GET /blueprints`, `GET /creators/top`, `GET /creators/[uuid]`) work anonymously. The `Following` feed tab and all write mutations (`publish`, `PATCH`, `DELETE`, `PUT /creators/me`, `follow`, `report`) trigger `MarketplaceAuthManager.ensureSessionToken` strictly on demand:

```mermaid
sequenceDiagram
    autonumber
    participant Mod as "Minecraft Client (MarketplaceAuthManager)"
    participant API as "Vercel API (/api/v1/auth/*)"
    participant Mojang as "sessionserver.mojang.com"
    participant DB as "Neon Postgres (creators)"

    Mod->>API: "GET /api/v1/auth/challenge?username=Alex"
    API-->>Mod: "{ serverId (40 hex), challengeToken (base64url.HMAC) } [90s TTL]"
    Mod->>Mojang: "joinServer(uuid, accessToken, serverId)"
    Mojang-->>Mod: "204 No Content (session proof recorded at Mojang)"
    Mod->>API: "POST /api/v1/auth/verify { username, serverId, challengeToken }"
    API->>API: "Verify timing-safe HMAC & 90s expiry"
    API->>Mojang: "GET /session/minecraft/hasJoined?username=...&serverId=..."
    Mojang-->>API: "{ id (dashed UUID), name }"
    API->>DB: "Upsert creators row; check is_banned"
    API-->>Mod: "{ token (HS256 JWT, 1800s TTL), expiresInSeconds: 1800, banned }"
    Note over Mod: "Cached strictly in RAM; banned: true tracked for upfront write-modal notices & suspended profile fallback (write retries re-verify live so unbans recover without restart); banned JWT remains read-only for notifications/status; 401 retries once; API paths resolved via resolveApiUrl (foreign origins rejected)"
```

- **Offline / Cracked Accounts**: Missing `accessToken`, `"0"`, or `AccountType.LEGACY` is detected upfront via `MarketplaceAuthManager.getOnlineSessionIssue()` across the Publish, Report, Edit Profile, and Own Profile screens and throws `OfflineAccountException` gracefully during `ensureSessionToken` without crashing, preserving offline local `.blueprint.json` browsing/importing.
- **Stateless Challenge Nonces**: `/api/v1/auth/challenge` requires zero DB writes; challenges are validated cryptographically via `CHALLENGE_HMAC_SECRET` with `90s` expiration and constant-time comparison (`crypto.timingSafeEqual`).

### B. Admin Authentication & Stealth Portal Switching

- **Login (`POST /api/admin/auth`)**: Verifies `ADMIN_PASSWORD` by hashing both candidate and expected passphrases with SHA-256 (supporting passphrases of any length, including >72 chars) and comparing via `crypto.timingSafeEqual`, rate-limited at `10` attempts / `15 min` per hashed client IP.
- **Cookie, Proxy & Origin/CSP Guard**: Issues a `12h` `HttpOnly`, `SameSite=Lax`, `Secure` (in production) HS256 JWT cookie (`sbm_admin_session`) signed with `ADMIN_AUTH_SECRET` (verified with pinned `algorithms: ["HS256"]`, matching `verifyPlayerJwt`). Next.js `proxy.ts` optimistically redirects unauthenticated `/admin/:path*` requests to `/admin/login` and rejects cross-site/cross-origin mutating requests to `/api/admin/*` (`403` via `isSameOriginAdminRequest`), while every admin Server Component and `/api/admin/*` route re-verifies the cryptographic JWT. `next.config.ts` applies `Content-Security-Policy`, `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Permissions-Policy`, and strict `Referrer-Policy: no-referrer` + `Cache-Control: no-store` on `/delete-account` and `/api/v1/account/delete`.
- **Conditional Hero Button (`HeroSecondaryCta.tsx`)**: On the landing page (`/`), a `<Suspense>`-wrapped Server Component checks `getAdminSession()` cleanly—rendering **"Admin Dashboard"** (`/admin`) only for the verified admin cookie holder and **"Mod Privacy & Safety"** (`/privacy-policy`) for all public visitors, with zero client flash and zero DB queries.

### C. Required Backend Environment Secrets (`sovereign-sim-web`)

| Variable                | Purpose                                                                                                  |
| :---------------------- | :------------------------------------------------------------------------------------------------------- |
| `DATABASE_URL`          | Neon pooled Postgres connection string (`sslmode=require`).                                              |
| `ADMIN_PASSWORD`        | Private passphrase for `/admin/login`.                                                                   |
| `SESSION_JWT_SECRET`    | HS256 signing key for 30-minute player session JWTs.                                                     |
| `CHALLENGE_HMAC_SECRET` | HMAC-SHA256 key for stateless 90-second Mojang auth challenges.                                          |
| `ADMIN_AUTH_SECRET`     | HS256 signing key for 12-hour `sbm_admin_session` cookies.                                               |
| `DOWNLOAD_HASH_SALT`    | Salt used by `hashClientIp` for privacy-safe anonymous download deduplication and IP rate-limit buckets. |

---

## 5. Neon Serverless Postgres Database Schema

All marketplace state resides in **15 tables** on Neon Serverless Postgres (with `pg_trgm` enabled for fast trigram fuzzy search):

```mermaid
erDiagram
    categories ||--o{ blueprints : "category_slug"
    creators ||--o{ blueprints : "author_uuid"
    creators ||--o{ creator_bundles : "creator_uuid"
    creator_bundles |o--o{ blueprints : "bundle_id"
    creators ||--o{ creator_follows : "follower_uuid / creator_uuid"
    blueprints ||--o{ blueprint_downloads : "blueprint_id"
    blueprints ||--o{ blueprint_reports : "blueprint_id"
    creators ||--o{ blueprint_reports : "reporter_uuid"
    creators ||--o{ creator_reports : "creator_uuid / reporter_uuid"
    creators ||--o{ notifications : "recipient_uuid"
    notifications ||--o{ notification_reads : "notification_id"
    creators ||--o{ notification_reads : "reader_uuid"
    creators ||--o{ milestone_awards : "creator_uuid"
    creators ||--o{ feedback_submissions : "creator_uuid"

    categories {
        varchar slug PK
        varchar display_name
        varchar group_name
        int sort_order
        boolean is_active
        timestamptz created_at
    }
    creators {
        uuid uuid PK
        varchar username
        varchar bio
        jsonb social_handles
        text_arr pinned_blueprint_ids
        int follower_count
        boolean is_official
        boolean is_founder
        boolean bio_hidden_pending_review
        boolean is_banned
        text ban_reason
        timestamptz banned_at
        int strike_tier
        timestamptz last_restriction_ended_at
        timestamptz report_restricted_until
        timestamptz publish_restricted_until
        timestamptz profile_restricted_until
        int disclaimer_accepted_version
        timestamptz disclaimer_accepted_at
        timestamptz created_at
        timestamptz updated_at
    }
    blueprints {
        varchar id PK
        varchar title
        varchar description
        uuid author_uuid FK
        varchar category_slug FK
        varchar bundle_id FK
        text_arr tag_slugs
        int width
        int height
        int length
        int total_blocks
        char64 content_hash
        varchar mc_version
        int mc_compat_tier
        jsonb palette_summary
        jsonb payload
        int downloads
        boolean is_featured
        boolean is_hidden_pending_review
        boolean report_immune
        boolean is_deleted
        int feature_candidate_dismissed_tier
        timestamptz created_at
        timestamptz updated_at
    }
    blueprint_downloads {
        varchar blueprint_id PK
        varchar downloader_key PK
        timestamptz created_at
    }
    creator_bundles {
        varchar id PK
        uuid creator_uuid FK
        varchar name
        timestamptz created_at
        timestamptz updated_at
    }
    creator_follows {
        uuid follower_uuid PK
        uuid creator_uuid PK
        timestamptz created_at
    }
    blueprint_reports {
        bigint id PK
        varchar blueprint_id FK
        uuid reporter_uuid FK
        varchar reason
        varchar status
        timestamptz created_at
    }
    creator_reports {
        bigint id PK
        uuid creator_uuid FK
        uuid reporter_uuid FK
        varchar reason
        varchar status
        timestamptz created_at
    }
    blocked_blueprint_hashes {
        char64 content_hash PK
        varchar original_blueprint_id
        uuid original_author_uuid
        text reason
        varchar blocked_by
        timestamptz blocked_at
    }
    notifications {
        bigint id PK
        uuid recipient_uuid FK
        varchar type
        varchar title
        text body
        varchar sender_label
        text link_url
        varchar link_label
        boolean is_pinned
        timestamptz expires_at
        timestamptz created_at
    }
    notification_reads {
        bigint notification_id PK
        uuid reader_uuid PK
        timestamptz read_at
    }
    milestone_awards {
        varchar award_key PK
        uuid creator_uuid FK
        varchar target_id
        int threshold
        timestamptz awarded_at
    }
    feedback_submissions {
        bigint id PK
        varchar submission_type
        varchar minecraft_username
        uuid creator_uuid FK
        text appeal_restriction
        varchar suggested_category
        varchar suggested_group
        varchar message
        varchar status
        varchar admin_notes
        timestamptz created_at
    }
    admin_audit_log {
        bigint id PK
        varchar actor
        varchar actor_type
        varchar action
        varchar target_type
        varchar target_id
        jsonb details
        timestamptz created_at
    }
    api_rate_limits {
        varchar bucket_key PK
        timestamptz window_start
        int hit_count
    }
```

### Key Indexes & Database Constraints

- **`blueprints`**: `idx_blueprints_active_hash` (partial unique deduplication check on active `content_hash`), `idx_blueprints_compat_downloads`, `idx_blueprints_created_at`, `idx_blueprints_category`, `idx_blueprints_author`, `idx_blueprints_featured`, `idx_blueprints_tags` (GIN on `tag_slugs`), `idx_blueprints_title_trgm` (GIN trigram on `title`).
- **`creators`**: `idx_creators_username_trgm` (GIN trigram on `username`). Permanent per-capability mutes use sentinel timestamp `9999-12-31T23:59:59.000Z` on `*_restricted_until` so all `> NOW()` SQL checks work automatically.
- **`blueprint_reports` / `creator_reports`**: Partial unique indexes (`WHERE status = 'OPEN'`) on `(blueprint_id, reporter_uuid)` and `(creator_uuid, reporter_uuid)` prevent duplicate open reports while allowing closed reports to remain permanently closed and fresh reports on new violations (subject to a 24-hour cooldown after dismissal), paired with open-queue indexes (`idx_bp_reports_open`, `idx_creator_reports_open`).
- **`blocked_blueprint_hashes`**: Primary key on `content_hash` (`CHAR(64)`) populated by `HARD_DELETE_BLUEPRINT` to permanently reject re-uploads of hard-deleted violating blueprints (`HTTP 403` + publish strike).
- **`notifications` / `notification_reads` / `milestone_awards`**: Indexed on `(recipient_uuid, created_at DESC)` and `(is_pinned DESC, created_at DESC)` for fast inbox merges and 50-item FIFO pruning (preserving pinned moderation notices); `notification_reads` composite PK `(notification_id, reader_uuid)` tracks per-player read state; `milestone_awards` PK `award_key` deduplicates download (`25/100/500/1000`) and follower (`10/50/100/500`) milestones.
- **`blueprint_downloads`**: Composite primary key `(blueprint_id, downloader_key)` where `downloader_key` is `uuid:<playerUuid>` or `ip:<sha256SaltedIp>`, guaranteeing 1 counted install per account/IP and ignoring self-downloads.
- **`admin_audit_log`**: `idx_audit_log_created` on `created_at DESC` tracking `OWNER`, `MODERATOR`, and `RULE_ENGINE` actions.

---

## 6. HTTP API Contract & Web Portal Routes

### Mod REST Endpoints (`/api/v1/*`)

| Method & Path                                    | Auth                             | Cache / Rate Limit                              | Behavior                                                                                                                                                                                                                                                                                                                                                                                                                                                                                           |
| :----------------------------------------------- | :------------------------------- | :---------------------------------------------- | :------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `GET /api/v1/health`                             | Public                           | Dynamic                                         | Verifies live DB responsiveness (`SELECT 1`).                                                                                                                                                                                                                                                                                                                                                                                                                                                      |
| `GET /api/v1/auth/challenge`                     | Public                           | No-store, `15/15m` per IP hash                  | Returns 90s stateless HMAC challenge (`serverId`, `challengeToken`).                                                                                                                                                                                                                                                                                                                                                                                                                               |
| `POST /api/v1/auth/verify`                       | Public                           | No-store, `15/15m` per IP hash                  | Checks timing-safe HMAC first (zero DB/Mojang cost on bad tokens), then IP limit + Mojang `hasJoined`, enforces `banned_uuids` tombstones & 7-day `deleted_uuid_cooldowns` before `creators` creation/upsert, lazily reconciles 30-day deletion state, records optional `disclaimerAcceptedVersion`/`disclaimerAcceptedAtMs` (logging `ACCEPT_DISCLAIMER`), and returns 30m JWT (`banned`, `banReason`, `accountDeleted`, `deletionCooldownUntil`, `deletionStatus`, `disclaimerAcceptedVersion`). |
| `GET /api/v1/categories`                         | Public                           | `s-maxage=3600, swr=86400`                      | Returns active categories ordered by `sort_order` (`51` seeded across `6` groups).                                                                                                                                                                                                                                                                                                                                                                                                                 |
| `GET /api/v1/blueprints`                         | Optional JWT (`tab=following`)   | `s-maxage=60, swr=300` (private on `following`) | Paginated browse/search filtered by `mcCompatTier <= viewerTier`, optional `modded=true\|false`, and optional `bundleId`, returning `bundleId`/`bundleName` while excluding deleted, hidden, and banned rows.                                                                                                                                                                                                                                                                                      |
| `POST /api/v1/blueprints/publish`                | Player JWT                       | Day-1 `2/24h` or `5/hr`                         | Enforces `publish_restricted_until`, Zod schema, Layer 1 text/link checks, server-side `computeBlueprintMetricsFromPayload` (restricted-block check, bounds, deduped blocks, palette summary & SHA-256 hash), modded metadata (`isModded`, `requiredMods`, `moddedBlockCount`), optional same-author `bundleId` assignment, `blocked_blueprint_hashes` re-upload block (`403` + publish strike), active category check, and stores normalized build.                                               |
| `GET /api/v1/blueprints/[id]`                    | Public                           | `s-maxage=300, swr=86400`                       | Returns full build summary + voxel `payload`.                                                                                                                                                                                                                                                                                                                                                                                                                                                      |
| `PATCH /api/v1/blueprints/[id]`                  | Player JWT (Owner)               | `10/hr`                                         | Enforces `publish_restricted_until` & Layer 1 text/link checks; updates title/description/category/tags, optional `bundleId` (`null` ungroups from folder), and optional `archived` boolean (`true` hides build from public Marketplace listings/feeds while preserving download counts and creator profile ownership; `false` restores visibility). Requires `sovereign-sim-web` backend handler + DB column migration (`is_archived BOOLEAN NOT NULL DEFAULT FALSE`).                            |
| `DELETE /api/v1/blueprints/[id]`                 | Player JWT (Owner)               | —                                               | Soft-deletes own blueprint (`is_deleted = TRUE`) and strips it from `pinned_blueprint_ids`.                                                                                                                                                                                                                                                                                                                                                                                                        |
| `POST /api/v1/blueprints/[id]/install`           | Optional JWT                     | `120/hr` per IP + idempotent per key (no CDN bust) | Deduplicated download increment (`uuid:` strictly from verified Bearer JWT, or `ip:` via trusted edge IP hash; unauthenticated `downloaderUuid` ignored); self-downloads skipped; awards `25/100/500/1,000` download milestone notifications via `milestone_awards`; returns live count without invalidating feed CDN tags. |
| `POST /api/v1/blueprints/[id]/report`            | Player JWT                       | Day-1 `3/24h` or `10/hr`                        | Rejects self-reports with `400` upfront before strike/rate-limit increments, then enforces `report_restricted_until`, Layer 1 safety on reason, 24h post-dismissal cooldown, partial `OPEN` unique conflict check, duplicate strike escalation, and 3-credible-report auto-hide.                                                                                                                                                                                                                   |
| `GET /api/v1/creators/top`                       | Public                           | `s-maxage=120, swr=600` (`no-store` on search)  | Ranked active creators leaderboard (serves `Cache-Control: private, no-store` whenever `?search=` is present).                                                                                                                                                                                                                                                                                                                                                                                     |
| `GET /api/v1/creators/[uuid]`                    | Public (Optional JWT)            | `s-maxage=90, swr=300` (`no-store` when authed) | Public profile, creator `bundles` list, and active builds (with `bundleId`/`bundleName`); dynamically redacts `bio` when `bio_hidden_pending_review = TRUE` and redacts both `bio` & `socialHandles` while `profile_restricted_until > NOW()`; computes `viewerFollowing` strictly from verified Bearer JWT (`false` when unauthenticated). |
| `PUT /api/v1/creators/me`                        | Player JWT                       | `10/hr`                                         | Enforces `profile_restricted_until`, Layer 1 bio safety, 7 allowlisted social regexes (incl. `BuyMeACoffee`), and pin ownership checks.                                                                                                                                                                                                                                                                                                                                                            |
| `POST /api/v1/creators/me/bundles`               | Player JWT                       | Rate-limited (no folder count cap)              | Validates trimmed `name` (`2..60` chars), Layer 1 safety check, active restriction/ban status, and per-creator case-insensitive uniqueness; returns created `CreatorBundle`.                                                                                                                                                                                                                                                                                                                       |
| `PATCH /api/v1/creators/me/bundles/[id]`         | Player JWT (Owner)               | Rate-limited                                    | Renames owner's folder (`2..60` chars, Layer 1 safety check, unique name check) and invalidates profile/feed cache tags.                                                                                                                                                                                                                                                                                                                                                                           |
| `DELETE /api/v1/creators/me/bundles/[id]`        | Player JWT (Owner)               | Verified live count when deleting builds        | Supports `mode: "ungroup"` (unlinks builds `bundle_id = NULL` and removes folder) or `mode: "delete_blueprints"` (validates `confirmText` against live DB count `"I am deleting this folder and N blueprint(s)"`, soft-deletes builds inside, cleans `pinned_blueprint_ids`, and removes folder).                                                                                                                                                                                                  |
| `GET /api/v1/creators/me/status`                 | Player JWT (`allowBanned: true`) | No-store                                        | Returns the player's own standing (`strikeTier`, `effectiveTier`, clean-decay progress), active restrictions/expiries, banned status (`banned_uuids` fallback), 7-day deletion cooldown, 30-day deletion status, and prefilled `/feedback?type=APPEAL&profileId=...` URL.                                                                                                                                                                                                                          |
| `POST/DELETE /api/v1/creators/me/delete-request` | Player JWT (`allowBanned: true`) | No-store, `20/hr`                               | Confirms Stage 1 (`START_30D`), mints single-use tokenized `/delete-account?token=...` link during Stage 2 (`GET_FINAL_LINK`), or cancels active deletion safely (`DELETE`).                                                                                                                                                                                                                                                                                                                       |
| `POST /api/v1/creators/me/disclaimer`            | Player JWT (`allowBanned: true`) | Idempotent (`10/hr`)                            | Records `disclaimer_accepted_version` & `disclaimer_accepted_at` on the creator's `creators` row and appends an `ACCEPT_DISCLAIMER` audit entry in `admin_audit_log` so moderation sees timestamped acceptance proof in Creator Inspector.                                                                                                                                                                                                                                                         |
| `POST/DELETE /api/v1/creators/[uuid]/follow`     | Player JWT                       | `30/hr`                                         | Idempotent follow toggle updating `follower_count` and awarding `10/50/100/500` follower milestone notifications.                                                                                                                                                                                                                                                                                                                                                                                  |
| `POST /api/v1/creators/[uuid]/report`            | Player JWT                       | Day-1 `3/24h` or `10/hr`                        | Same anti-abuse safeguards, 24h post-dismissal cooldown, and partial `OPEN` unique guard as blueprint reports; 3 credible reports hide creator bio (`bio_hidden_pending_review = TRUE`).                                                                                                                                                                                                                                                                                                           |
| `GET /api/v1/notifications/broadcasts`           | Public                           | `s-maxage=30, swr=120`                          | Returns active global admin broadcasts (`recipient_uuid IS NULL`, max 50 FIFO) for unauthenticated mod clients.                                                                                                                                                                                                                                                                                                                                                                                    |
| `GET /api/v1/notifications`                      | Player JWT (`allowBanned: true`) | No-store                                        | Lazily reconciles active 30-day account deletion state (emitting pinned 3-day Stage 2 Notification #2 on Day 30+ or expiring lapsed 3-day prompts safely) and returns merged personal + global notifications, unread count, and read state.                                                                                                                                                                                                                                                        |
| `POST /api/v1/notifications/read`                | Player JWT (`allowBanned: true`) | No-store                                        | Marks one notification ID, an array of IDs (local broadcast receipt sync), or `all: true` as read in `notification_reads`.                                                                                                                                                                                                                                                                                                                                                                         |
| `DELETE /api/v1/notifications/[id]`              | Player JWT (`allowBanned: true`) | No-store                                        | Allows authenticated players to delete their own non-pinned, non-moderation personal notifications (`200 { deleted: true }`), returning `403` on broadcasts, pinned notices, `sbm://account/*` prompts, or moderation/strike/restriction/ban records.                                                                                                                                                                                                                                              |
| `GET/POST/DELETE /api/v1/account/delete`         | Signed One-Time Token            | No-store (`10/hr` POST)                         | Backs the single-use `/delete-account?token=...` final confirmation page: verifies HMAC nonce + 30m/3d expiry (`410` auto-safely expired), erases all creator data immediately on typed `"DELETE"` (preserving `banned_uuids` if banned or setting a 7-day `deleted_uuid_cooldowns` row), or safely cancels deletion.                                                                                                                                                                              |
| `POST /api/v1/feedback`                          | Public                           | `5/hr` general or `2/24h` appeals per IP hash   | Honeypot (`website`), 24h IP spam mute check, Layer 1 safety check, requires a valid registered Profile ID (`uuid` in `creators`, plus `banned_uuids` fallback on `APPEAL`; `DELETE_ACCOUNT` returns `404` on unknown profiles and `409` if already pending/in-cooldown, triggering 3-day Stage 1 Notification #1; `CANCEL_ACCOUNT_DELETION` cancels active deletion safely), and inserts `feedback_submissions`.                                                                                  |

### Trending Ranking Formula

On `GET /api/v1/blueprints?tab=trending`, builds are ranked server-side in SQL with a time-decayed download velocity score:

$$\text{Score} = \frac{\text{downloads} + 1}{\left(\max(\text{ageHours}, 0) + 2.0\right)^{1.4}}$$

### Admin API & Web Portal Routes

- **Admin REST (`/api/admin/*`, `sbm_admin_session` cookie required)**:
  - `POST/DELETE /api/admin/auth`: Admin login (`10/15m` IP rate limit) and logout.
  - `GET /api/admin/overview`: Live counts + latest `25` `admin_audit_log` rows.
  - `GET/POST /api/admin/reports`: Open & resolved blueprint/creator reports + inline voxel payloads + `DISMISS` (triggers false-report check), `HARD_DELETE_BLUEPRINT` (permanent delete + `blocked_blueprint_hashes` entry), `RESTORE`, `CLEAR_PROFILE_DATA` (wipes bio & socials + locks profile), non-destructive `BAN`, and manual timed/permanent restrictions.
  - `POST /api/admin/triage`: Runs Layer 2 `evaluateRuleTriage` across up to `120` open blueprint reports, `120` creator reports, and `120` open feedback rows, logging `RUN_RULE_TRIAGE` to `admin_audit_log`.
  - `GET/PATCH/DELETE /api/admin/blueprints`: Search, feature/unfeature (with optional personal notification & Silent mode), toggle `report_immune`, hide/unhide, restore, and `DELETE` hard-delete + hash blocklist.
  - `GET/PATCH /api/admin/creators` & `GET /api/admin/creators/[uuid]`: Search, SBM-only **Creator Inspector** profile/standing/audit/reports/builds view (including confirmed **`Clear Standing`** `RESET_STANDING` back to Tier 0, guarded with `409` while any permanent mute is active), toggle `is_founder` (`[♛ Mod Founder]`) & `is_official` (`[✔ Official]`, with Notify modal & Silent mode), non-destructive `BAN`/`UNBAN`, `CLEAR_BIO`/`CLEAR_SOCIALS`/`CLEAR_PROFILE_DATA`, and granular per-capability timed/permanent mute or individual unmute/unlock (`UNMUTE_REPORTS`, `UNMUTE_PUBLISH`, `UNLOCK_PROFILE`, `CLEAR_RESTRICTIONS`).
  - `GET/POST/DELETE /api/admin/notifications`: Manage global broadcasts (optional pin, expiry defaulting to 7 days when omitted, automatic expired-broadcast purge before the 50 FIFO cap, `EXPIRED` badge in `/admin`, `https://` or `sbm://` link) and direct creator messages (50 FIFO cap per user).
  - `GET/POST /api/admin/feature-candidates`: Surfaces high-performing builds (`25+ / 100+ / 500+ / 1K+` DL, `0` open reports, `< 10%` report rate) for 1-click manual featuring or tier dismissal / Never Suggest.
  - `GET/POST/PATCH /api/admin/categories`: Full taxonomy CRUD + group/sort/active status management.
  - `GET/PATCH/POST /api/admin/feedback`: Filterable workflow (`OPEN`, `IN_PROGRESS`, `COMPLETED`, `APPROVED`, `DISMISSED`), 1-click `APPROVE_CATEGORY` creation, and `APPEAL` resolution (`APPROVE_AND_LIFT` lifting the target restriction/ban + notifying the creator, or `DENY` with reason).
- **Web Pages**: `/` (Studio Landing & interactive GSAP 4-phase Sovereign workflow visualizer), `/feedback` (including `?type=APPEAL&profileId=...` prefill), `/creators/[uuid]`, `/privacy-policy` (`/privacy`), `/terms-of-service` (`/terms`), `/admin/login`, and `/admin` (`<select>` section navigation dropdown across `Overview + Feature Candidates`, `Moderation Queue + 3D Voxel Preview`, `Rule Triage` incl. `Open Feedback & Appeals`, `Blueprints` with collapsed `Blocked Structure Hashes` dropdown + 3D Inspector, `Creators + Inspect User Modal`, `Notifications`, `Categories`, and dual `View / Status` + `Type` dropdowns on `Feedback & Appeals`).

---

## 7. Multi-Tier Caching, Real-Time Consistency & Offline Resilience

```mermaid
flowchart LR
    MC["In-Game UI"] --> RAM["RAM LRU Caches (100 Feed / 20 Top / 40 Profiles / 5 Payloads)"]
    RAM -- "Payload Miss" --> DISK["Disk Cache (cacheDir, 200 files / 50 MB max)"]
    DISK -- "Miss" --> EDGE["Vercel Edge CDN Cache (s-maxage=60..3600 + swr)"]
    EDGE -- "Miss / Write" --> NEON[("Neon Postgres")]
    NEON -- "revalidateTag(..., expire: 0)" --> EDGE
```

1. **Mod-Side Bounded Hybrid Cache (`MarketplaceSessionCache.java`)**:
   - **RAM**: Bounded LRU maps capped at `100` feed pages, `20` top-creator pages, `40` creator profiles, and `5` decoded `StructureBlueprint` payloads so memory footprint remains bounded even in mega-sessions.
   - **Lazy 1-Hour TTL (`MarketplaceConfig.FEED_CACHE_TTL_MS = 3,600,000 ms`)**: Global blueprint feeds (`feedPages`) and `Top Creators` (`topCreatorsPages`) each track a shared 1-hour epoch timestamp so pagination pages stay consistent within an hour and evict together when the next fresh hour loads; `creatorProfiles` use per-profile 1-hour timestamps, and `categories` re-sync lazily after 1 hour. Zero background timers or startup polling run, and transient network/5xx/429 errors fall back gracefully to stale cached feed/creator pages (`staleFeedPages` / `topCreatorsPages`) with a warning banner (while 4xx errors still surface directly). In-flight `cacheGeneration`, `followingEpoch`, and `ownMutationSeq` guards prevent stale async responses from repopulating invalidated or post-mutation caches.
   - **Disk**: Compact UTF-8 JSON payload files (`COMPACT_GSON`) capped at `200` files / `50 MB` with oldest-first eviction by file modification time (`pruneDiskCacheIfNeeded`).
   - **Real-Time Optimistic Patching & Page-Refill Eviction**: Player writes (`publish`, `patch`, `archive`, `delete`, `delete folder`, `edit profile`, `follow`, `install`) immediately update/patch fresh in-memory caches (without extending the 1-hour TTL, and clearing expired feed/profile/stale entries instead of mutating stale state). Whenever deleting, archiving, cascade-deleting a folder, publishing, or recategorizing underfills or shifts a cached page while further pages remain (`pruneHiddenIdsFromFeedPagesLocked`), cached pages `>= page` for that query are evicted from fresh `feedPages` (while shifting items forward from subsequent cached pages into `staleFeedPages` for offline fallback), `MarketplaceScreen` clamps empty higher pages back and drops session-deleted selections on return from `CreatorProfileScreen`, and `topCreatorsPages` invalidates so Marketplace immediately refills back up to `5` cards per page. Notifications use a `60s` TTL (`NOTIFICATION_CACHE_TTL_MS`); after the 30-minute JWT lapses, players who already verified this launch silently renew so their personal inbox and read receipts keep working.
2. **Backend CDN & Next.js Tag Invalidation (`lib/cache-tags.ts`)**:
   - Public GET endpoints serve `Cache-Control: public, s-maxage=..., stale-while-revalidate=...` headers so Vercel CDN absorbs repeat traffic without waking Neon's scale-to-zero compute.
   - State-changing mutations (publish, edit, delete, profile update, follow, admin moderation) call `invalidateTags(...)` wrapping Next.js 16 `revalidateTag(tag, { expire: 0 })` for `categories`, `blueprints:feed`, `blueprint:<id>`, `creators:top`, and `creator:<uuid>`. `POST /api/v1/blueprints/[id]/install` intentionally omits `invalidateTags` so popular downloads don't continually bust the edge cache or wake Neon.
3. **Offline & Cold-Start Resilience**:
   - While `MarketplaceConfig.isPlaceholderUrl()` is true, or when the user is offline/rate-limited, `MarketplaceApiClient` degrades cleanly into Local Mode (`<gameDir>/blueprints/` + bundled `51` categories).
   - `getWithRetry` retries HTTP `502`/`503`/`504` responses or transient `IOException` up to `2` times (`3` total attempts) with jittered backoff (`850–1,200ms`, then `1,200–1,600ms`) so Neon scale-to-zero wake-ups succeed seamlessly.

---

## 8. Two-Layer Deterministic Moderation, Rate Limits & Cooldowns

Moderation uses zero external paid LLM APIs so triage runs deterministically in milliseconds with zero quota costs.

### Layer 1: Live Request Gatekeeping (`lib/validators.ts`, `lib/restrictions.ts`, `lib/rate-limit.ts`)

1. **Text Normalization Pipeline (`normalizeForModeration`)**:
   - Strips invisible zero-width Unicode (`\u200B–\u200F`, `\u202A–\u202E`, `\u2060`, `\uFEFF`, `\u00AD`).
   - Applies `NFKD` normalization and strips combining diacritics (`[\u0300-\u036f]`).
   - Maps Cyrillic/Greek visual lookalikes (`mapHomoglyphs`, e.g., Cyrillic `а`, `е`, `і`, `о`, `с`; Greek `α`, `υ`, `ο`) to ASCII.
   - Decodes leetspeak (`0→o`, `1/!/|→i`, `3→e`, `4/@→a`, `5/$→s`, `7→t`, `8→b`).
   - Joins spaced single-letter tokens (`f u c k`, `s.h.i.t`) via word-boundary detection.
   - Collapses `3+` repeated letters into **both** single (`fuuuuck → fuck`) and double (`nigggger → nigger`, `assshole → asshole`) variants so stretched double-letter slurs cannot evade checks.
2. **Scunthorpe-Safe Profanity & External Link Blocking**:
   - `PROFANITY_REGEX` checks profanity, slurs, extremist hate terms, self-harm, and explicit NSFW tokens strictly inside `\b...\b` boundaries—keeping legitimate Minecraft words safe (`glass`, `grass`, `brass`, `compass`, `blacksmith`, `basement`, `spruce`, `castle`, `obsidian`, `assassin`, `peacock`, `cockpit`, `spice`, `sky`).
   - `containsBannedLink` blocks `http(s)://`, `www.`, commercial/high-risk domains (`.com`, `.xyz`, `.ru`, `.tk`, etc.), `t.me/`, `linktr.ee/`, and defanged high-risk invites (`discord . gg / raid`, `discord[.]gg/abc`) while ignoring normal punctuation in prose (`"Great build. Me and my friend made it"`, `"Saved as castle.json"`).
3. **Day-1 Velocity Caps, 5-Tier Escalation Ladder & Non-Destructive Moderation**:
   - **Fresh Account Guardrails (`resolveAccountVelocityLimits`)**: Non-official accounts `< 24h` old are capped at `2` publishes / `24h` and `3` reports / `24h` (vs. `5/hr` publish and `10/hr` report for established/official creators).
   - **5-Tier Standing Ladder & 30-Day Clean Step-Down Decay (`lib/restrictions.ts`)**: Accumulating `3` text/link/palette rejections or `3` duplicate report attempts in `10` minutes (or re-uploading a `blocked_blueprint_hashes` build) advances the creator's effective `strike_tier` along **`Tier 1 (24h) → Tier 2 (72h) → Tier 3 (7d) → Tier 4 (30d) → Tier 5 (Permanent Mute)`** (stored via sentinel `9999-12-31T23:59:59.000Z`). Every `30` clean days elapsed **after** the most recent temporary restriction expires automatically steps standing down by 1 tier (`Tier 5` / active permanent mutes always compute as Tier 5, never auto-decay, and require admin unmute or approved appeal before standing can be cleared).
   - **Automatic In-Game `🔔` Warnings & Banned Read-Only Access**: Applying or lifting a mute, profile lock, ban, or blueprint hard-delete dispatches a personal `🔔` notification (`Sovereign Moderation [SYSTEM]` for automated `RULE_ENGINE` strikes; `Sovereign Admin [ADMIN]` for manual admin actions; pinned above the 50-item FIFO cap for permanent mutes & bans) with expiry, standing/strike tier, and a pre-filled `/feedback?type=APPEAL&profileId=...` link. Banned users retain read-only JWT access to `/api/v1/notifications*` and `/api/v1/creators/me/status`, and see dedicated **`Copy Profile ID`** + **`Open Appeal`** / **`Submit Appeal`** controls on `NotificationDetailScreen` and `CreatorProfileScreen`.
   - **Non-Destructive Bans, Profile Locks & Hard-Delete Blocklist (`lib/blueprint-moderation.ts`)**: `BAN` records `ban_reason` and `banned_at` without deleting bios, socials, pins, or builds (public views hide banned accounts dynamically; `UNBAN` restores intact). Profile locks dynamically hide `bio` & `socialHandles` in `serializeCreatorProfile` while `profile_restricted_until > NOW()`. Violating blueprints are permanently removed via `HARD_DELETE_BLUEPRINT`, which inserts `content_hash` into `blocked_blueprint_hashes`.
   - **False Report Protection (`checkFalseReportAutoMute`)**: Dismissing `3+` open reports by the same reporter within `7` days triggers a Tier 3 (`7d`) report restriction escalating on repeat offenses, alongside a `24`-hour cooldown before re-reporting the same dismissed target.
   - **Crowd Auto-Quarantine**: `3` unique non-banned, non-restricted players reporting a blueprint (`!report_immune`) or creator automatically hide the blueprint (`is_hidden_pending_review`) or creator bio (`bio_hidden_pending_review`).
   - **Neon Storage Protection (`pruneExpiredRateLimits`)**: `checkRateLimit` runs a `2%` probabilistic cleanup deleting `api_rate_limits` rows older than `7` days.

### Layer 2: Admin Rule Triage Engine (`lib/moderation.ts`, `/api/admin/triage`)

When an admin clicks **Run Rule Triage** in `/admin`, `evaluateRuleTriage` collapses raw queues into actionable cards:

| Queue                          | Grouping & Signals Scored (`0–100`)                                                                                                                                                                                                                                                                                                                                                                                                   | Recommended Actions                                                                                                         |
| :----------------------------- | :------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ | :-------------------------------------------------------------------------------------------------------------------------- |
| **Blueprints**                 | Grouped by `blueprint_id`. Scores profanity (`+45`), banned links (`+30`), credible reports (`+10` / `+20` / `+30` ignoring muted reporters), prior author bad builds (`+12` each, max `25`), open creator reports (`+15`), and geometry flags (capped at `+40`: single-block spam `+20`, solid cube fill `+20`, tall 1× pillar `+15`, sparse degenerate box `+15`, and **tall `1–2` block thin 2D pixel-art billboard wall** `+25`). | `BAN`, `HARD_DELETE_BLUEPRINT`, `HIDE_BLUEPRINT`, `NEEDS_REVIEW` (with inline `<canvas>` 3D Voxel Preview), or `DISMISS`.   |
| **Creators**                   | Grouped by `creator_uuid`. Scores bio profanity (`+45`), bio banned links (`+35`), `3+` credible reports (`+20`), and prior flagged builds (`+10` each, max `25`).                                                                                                                                                                                                                                                                    | `BAN`, `CLEAR_PROFILE_DATA` (bio & social links + lock), `NEEDS_REVIEW` (with SBM-only `Inspect User` modal), or `DISMISS`. |
| **Category & Feedback Triage** | Groups `CATEGORY_REQUEST` feedback by canonical singularized slug (`singularizeSlug`), detects existing-slug/Levenshtein duplicates, and scores all `OPEN` `APPEAL` (`85–95`), `BUG` (`60+`), `FEATURE` (`40+`), and `GENERAL` (`35+`) items + profanity/link penalties (`+30`, `DISMISS`).                                                                                                                                           | `APPROVE_CATEGORY`, `Approve & Lift`, `Deny`, `In Progress`, `Complete`, `Dismiss`, or `Inspect User`.                      |

> High-impact enforcement actions (`HARD_DELETE_BLUEPRINT`, `BAN`, `CLEAR_PROFILE_DATA`, plus every clear/mute/lock/unmute/standing-reset action across both `CreatorInspectorDialog` and Creators-tab cards) always require explicit human admin confirmation in `/admin` via the native `<dialog>` `ConfirmActionDialog` (with optional/required moderation reason input) so coordinated troll report raids or misclicks cannot auto-ban or accidentally wipe creator data.

---

## 9. In-Game Client UI, Threading & Server-Authoritative Import

- **Zero Render-Thread Stalls & Hardened HTTP Client**: `MarketplaceApiClient` runs network I/O on a 4-thread daemon pool (`SBM-Marketplace-Worker`) separate from `HttpClient`'s internal async callback executor (preventing connect/TLS thread-pool starvation) with an `8s` HTTP timeout, `HttpClient.Redirect.NEVER`, strict origin/scheme/port/userinfo checks (`resolveApiUrl`, `validateFinalDeletionUrl`), and a `2 MB` bounded response cap (`MarketplaceConfig.MAX_HTTP_RESPONSE_BYTES` via `sendBounded`), dispatching UI updates cleanly onto `MinecraftClient.execute(...)`.
- **Interactive 3D Previews (`Blueprint3DPreviewWidget.java`)**: Renders downloaded and local `.blueprint.json` models in real time inside `MarketplaceScreen` (using `getDefaultMapColor()` fallback for installed modded blocks) alongside a survival BOM item tally check against the player's inventory/nearby containers, dimension metrics, `[ 📦 Mods ]` compatibility status (`RequiredModsModalScreen`), and a single-click **Add to My World** action (automatically locked as `🔒 Missing Mods` if any required mod or block is absent locally).
- **Online Session Pre-Checks & Unified Error Formatting (`MarketplaceAuthManager`, `MarketplaceApiClient`)**: Modals check `getOnlineSessionIssue()` before block validation, `/challenge` and `/verify` HTTP failures preserve JSON `"error"` bodies via `MarketplaceAuthManager.statusException(...)`, and all read, write, notification, and profile UI callbacks route failures through `MarketplaceApiClient.formatFetchErrorMessage(...)`.
- **No-Blur Modal Discipline**: Marketplace and modal screens override `renderBackground` cleanly without Gaussian background blur so builds and menus remain crisp and readable at all UI scales.
- **Chunked GZIP C2S & S2C Transfer (32 KB C2S & 1 MB S2C Netty Safety)**:
  - **C2S Uploads**: Minecraft 1.21 caps serverbound (`C2S`) custom payloads at `32,767` bytes. All Marketplace imports (`marketplaceImport = true`) and any custom blueprint over `1,200` blocks automatically stream via `ChunkedBlueprintUploadPayload` (compact JSON + GZIP sliced into `<= 20,000`-byte chunks). Server-side `BlueprintChunkReassembler` enforces `<= 40` chunks, `<= 512 KB` compressed, `<= 1 MB` bounded decompressed zip-bomb limit, `30s` transfer timeout, and cleanup on `DISCONNECT` / `SERVER_STOPPING`.
  - **S2C Catalog Sync**: Minecraft 1.21 caps clientbound (`S2C`) custom payloads at `1,048,576` bytes (`1 MB`). Whenever a world's custom catalog exceeds `30,000` total blocks, `CustomBlueprintManager` automatically switches from `SyncCustomBlueprintsPayload` to `SyncCustomBlueprintsChunkPayload` (`<= 200,000`-byte GZIP chunks, up to `16 MB` decompressed catalog), reassembled on the client by `CustomBlueprintSyncReassembler` (cleared on disconnect).
- **Server Safety Boundary, Admin Kill Switches & Clean Rejection Reconciliation**: Both chunked uploads and legacy `CreateCustomBlueprintPayload` route into `ModNetworking.handleVerifiedCustomBlueprint`, which strips non-survival-placeable/air blocks (`BlueprintBlock.isSurvivalPlaceableBlock`), enforces `MAX_BLOCKS` (`25,000`) and `MAX_DIM` (`64×64×64`), enforces SMP admin settings from `config/sovereign-sim/marketplace_server.json` (`allowCloudMarketplaceImports`, `maxServerImportBlocks`, `importCooldownSeconds`) plus non-admin custom upload throttling (`2s` cooldown / `500`-build catalog cap), persists via `CustomBlueprintManager`, and arms the player's held `CommandScepterItem`. `ModNetworking.handleDeleteCustomBlueprint` restricts deleting from the shared server catalog to the singleplayer/LAN host or `SovereignPermissions.isAdmin(player)` (`OP` level 2 / `sovereign.admin`). On any rejection, the server sends a red warning and reconciles the client catalog via `syncToPlayer(player)`, and `MarketplaceScreen` waits for server-authoritative confirmation rather than inserting ghost blueprints in client RAM.

---

## 10. Deployment, Configuration & Verification

### Production & Local Testing

1. **Deploy Web Backend (`sovereign-sim-web`)**: Deploy to Vercel with the 6 environment secrets configured in Project Settings and `DATABASE_URL` pointing to Neon Postgres (`drizzle`/SQL schema migrated + `51` seeded categories).
2. **Live Production URL in Mod (`sovereign-sim`)**: `MarketplaceConfig.DEFAULT_API_BASE_URL` is configured to `"https://sovereign-simulator.vercel.app"` (trailing slashes normalized automatically by `getApiBaseUrl()`). `MarketplaceConfig.getQuickGuideUrl()` resolves `<baseUrl>/guide/quick-start` (`https://sovereign-simulator.vercel.app/guide/quick-start`) for the in-game `CommandScepterScreen` **`▶ Quick Guide`** button (`ConfirmLinkScreen.open(...)`) and `fabric.mod.json` Mod Menu links.
3. **Local Staging Override**: Developers can test against a local Next.js dev server without editing Java source by launching Minecraft with:
   ```bash
   ./gradlew runClient -Dsbm.apiUrl=http://localhost:3000
   ```

### Verification Suites

- **Mod Suite (`sovereign-sim`)**: `./gradlew cleanTest build` (`SovereignMarketplaceTest`, `MarketplaceScreenLayoutTest`, `BlueprintResourceEstimatorModalScreenTest`, `VoxelPreviewRenderHelperTest` + full `979`-test suite across `115` suites).
- **Backend Suite (`sovereign-sim-web`)**: `npx tsx --test tests/api-contract.test.ts && npm run lint && npm run build` (`10` contract + live Neon schema + Layer 1/2 moderation, standing ladder, notifications & server-metric tests + TypeScript + Next.js 16 production build across all `38` routes).
