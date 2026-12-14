package com.example.client.marketplace;

import com.example.blueprint.BlueprintRegistry;
import com.example.blueprint.StructureBlueprint;
import com.example.marketplace.BlueprintJsonCodec;
import com.example.marketplace.MarketplaceConfig;
import com.example.marketplace.MarketplaceModels;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.stream.Stream;

/**
 * Bounded RAM cache + disk cache + real-time optimistic patcher for SBM.
 *
 * <p>Global feeds ({@code Trending}, {@code Newest}, {@code Most Downloaded}, {@code Top Creators}, etc.),
 * creator profiles, and category taxonomy use a lazy 1-hour TTL ({@link MarketplaceConfig#FEED_CACHE_TTL_MS})
 * so long-running game sessions pick up new community blueprints without background polling, while write
 * mutations ({@code publish}, {@code patch}, {@code delete}, {@code edit profile}, {@code follow},
 * {@code install}) patch fresh RAM state immediately in real time.
 */
public final class MarketplaceSessionCache {

	private record CachedCreatorProfile(MarketplaceModels.CreatorProfile profile, long cachedAtMs) {}

	public record FeedQueryKey(
		MarketplaceModels.FeedTab tab,
		MarketplaceModels.ModdedFilter moddedFilter,
		String categorySlug,
		String searchQuery,
		String authorUuid,
		int page,
		int limit
	) {
		public FeedQueryKey {
			moddedFilter = moddedFilter != null ? moddedFilter : MarketplaceModels.ModdedFilter.ALL;
			categorySlug = categorySlug != null ? categorySlug.trim().toLowerCase(Locale.ROOT) : "";
			searchQuery = searchQuery != null ? searchQuery.trim().toLowerCase(Locale.ROOT) : "";
			authorUuid = authorUuid != null ? authorUuid.trim().toLowerCase(Locale.ROOT) : "";
		}

		public FeedQueryKey(
			MarketplaceModels.FeedTab tab,
			String categorySlug,
			String searchQuery,
			String authorUuid,
			int page,
			int limit
		) {
			this(tab, MarketplaceModels.ModdedFilter.ALL, categorySlug, searchQuery, authorUuid, page, limit);
		}

		public FeedQueryKey withPage(int nextPage) {
			return new FeedQueryKey(this.tab, this.moddedFilter, this.categorySlug, this.searchQuery, this.authorUuid, nextPage, this.limit);
		}

		public boolean sameQueryGroup(FeedQueryKey other) {
			return other != null
					&& this.tab == other.tab
					&& this.moddedFilter == other.moddedFilter
					&& Objects.equals(this.categorySlug, other.categorySlug)
					&& Objects.equals(this.searchQuery, other.searchQuery)
					&& Objects.equals(this.authorUuid, other.authorUuid)
					&& this.limit == other.limit;
		}
	}

	private static final MarketplaceSessionCache INSTANCE = new MarketplaceSessionCache();

	private final Map<FeedQueryKey, MarketplaceModels.PagedBlueprints> feedPages = createLruMap(MarketplaceConfig.MAX_RAM_FEED_PAGES);
	private final Map<FeedQueryKey, MarketplaceModels.PagedBlueprints> staleFeedPages = createLruMap(MarketplaceConfig.MAX_RAM_FEED_PAGES);
	private final Map<String, MarketplaceModels.PagedCreators> topCreatorsPages = createLruMap(MarketplaceConfig.MAX_RAM_CREATOR_PAGES);
	private final Map<String, CachedCreatorProfile> creatorProfiles = createLruMap(MarketplaceConfig.MAX_RAM_PROFILES);
	private final Map<String, BlueprintJsonCodec.DecodedBlueprintResult> payloadRamCache = createLruMap(MarketplaceConfig.MAX_RAM_PAYLOADS);
	private final Map<String, String> decodedContentHashes = createLruMap(200);
	private final Object worldHashLock = new Object();
	private volatile long cachedWorldCatalogVersion = -1L;
	private volatile Set<String> cachedWorldContentHashes = Set.of();
	private final Set<String> installedIdsThisSession = ConcurrentHashMap.newKeySet();

	private volatile long feedCacheEpochStartedAtMs = 0L;
	private volatile long topCreatorsEpochStartedAtMs = 0L;
	private volatile long categoriesFetchedAtMs = 0L;
	private final AtomicLong cacheGeneration = new AtomicLong(0L);
	private final AtomicLong followingEpoch = new AtomicLong(0L);
	private final Set<String> hiddenFromFeedIds = ConcurrentHashMap.newKeySet();
	private final Set<String> deletedIdsThisSession = ConcurrentHashMap.newKeySet();
	private final AtomicLong ownMutationSeq = new AtomicLong(0L);
	private volatile long ownMutationBypassUntilMs = 0L;
	private volatile LongSupplier clockMillis = System::currentTimeMillis;
	private volatile Function<StructureBlueprint, String> contentHasher = BlueprintJsonCodec::computeContentHashSafe;
	private volatile Path diskCacheDir = null;

	private static final long NOTIFICATION_CACHE_TTL_MS = 60_000L;
	private static final int MAX_LOCAL_READ_BROADCAST_IDS = 100;
	private volatile MarketplaceModels.NotificationFeed cachedNotifications = null;
	private volatile long cachedNotificationsAtMs = 0L;
	public record DisclaimerRecord(int acceptedVersion, long acceptedAtMs, int syncedVersion, long syncedAtMs) {}

	private static final String ANONYMOUS_DISCLAIMER_KEY = "_anonymous";
	private final Set<Long> localReadBroadcastIds = Collections.synchronizedSet(new LinkedHashSet<>());
	private volatile boolean localReadBroadcastsLoaded = false;
	private final Object disclaimerLock = new Object();
	private final Map<String, DisclaimerRecord> disclaimerRecords = new LinkedHashMap<>();
	private volatile boolean disclaimerLoaded = false;

	private MarketplaceSessionCache() {}

	public static MarketplaceSessionCache getInstance() {
		return INSTANCE;
	}

	private static <K, V> Map<K, V> createLruMap(int maxEntries) {
		return Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75F, true) {
			@Override
			protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
				return size() > maxEntries;
			}
		});
	}

	public void setDiskCacheDir(Path dir) {
		this.diskCacheDir = dir;
		if (dir != null && !this.localReadBroadcastsLoaded) {
			loadLocalReadBroadcastIdsFromDisk();
		}
		synchronized (this.disclaimerLock) {
			if (dir != null && !this.disclaimerLoaded) {
				loadDisclaimerStateFromDiskLocked();
			}
		}
	}

	/**
	 * Initializes {@code diskCacheDir} from a Minecraft run directory if it has not been configured yet.
	 */
	public void ensureDiskCacheDirFromRunDir(Path runDir) {
		if (this.diskCacheDir == null && runDir != null) {
			setDiskCacheDir(runDir.resolve("cache").resolve("marketplace"));
		}
	}

	private static String resolveDisclaimerKey(UUID accountUuid) {
		return accountUuid != null ? accountUuid.toString().toLowerCase(Locale.ROOT) : ANONYMOUS_DISCLAIMER_KEY;
	}

	public boolean hasAcceptedMarketplaceDisclaimer() {
		return hasAcceptedMarketplaceDisclaimer(MarketplaceAuthManager.getInstance().getCurrentSessionUuidOrNull());
	}

	public boolean hasAcceptedMarketplaceDisclaimer(UUID accountUuid) {
		String key = resolveDisclaimerKey(accountUuid);
		synchronized (this.disclaimerLock) {
			if (!this.disclaimerLoaded && this.diskCacheDir != null) {
				loadDisclaimerStateFromDiskLocked();
			}
			DisclaimerRecord rec = this.disclaimerRecords.get(key);
			return rec != null && rec.acceptedVersion() >= MarketplaceConfig.DISCLAIMER_VERSION;
		}
	}

	public void acceptMarketplaceDisclaimer() {
		acceptMarketplaceDisclaimer(MarketplaceAuthManager.getInstance().getCurrentSessionUuidOrNull());
	}

	public void acceptMarketplaceDisclaimer(UUID accountUuid) {
		String key = resolveDisclaimerKey(accountUuid);
		long now = currentTimeMillis();
		synchronized (this.disclaimerLock) {
			if (!this.disclaimerLoaded && this.diskCacheDir != null) {
				loadDisclaimerStateFromDiskLocked();
			}
			DisclaimerRecord prev = this.disclaimerRecords.get(key);
			int syncedVer = prev != null ? prev.syncedVersion() : 0;
			long syncedAt = prev != null ? prev.syncedAtMs() : 0L;
			int nextVer = prev != null ? Math.max(prev.acceptedVersion(), MarketplaceConfig.DISCLAIMER_VERSION) : MarketplaceConfig.DISCLAIMER_VERSION;
			long nextAcceptedAt = (prev != null && prev.acceptedVersion() >= MarketplaceConfig.DISCLAIMER_VERSION && prev.acceptedAtMs() > 0L)
				? prev.acceptedAtMs()
				: now;
			this.disclaimerRecords.put(key, new DisclaimerRecord(nextVer, nextAcceptedAt, syncedVer, syncedAt));
			this.disclaimerLoaded = true;
			saveDisclaimerStateToDiskLocked();
		}
	}

	public DisclaimerRecord getDisclaimerRecord(UUID accountUuid) {
		if (accountUuid == null) return null;
		String key = resolveDisclaimerKey(accountUuid);
		synchronized (this.disclaimerLock) {
			if (!this.disclaimerLoaded && this.diskCacheDir != null) {
				loadDisclaimerStateFromDiskLocked();
			}
			return this.disclaimerRecords.get(key);
		}
	}

	public boolean needsBackendDisclaimerSync(UUID accountUuid) {
		if (accountUuid == null) return false;
		DisclaimerRecord rec = getDisclaimerRecord(accountUuid);
		return rec != null
			&& rec.acceptedVersion() >= MarketplaceConfig.DISCLAIMER_VERSION
			&& rec.syncedVersion() < rec.acceptedVersion();
	}

	public void markDisclaimerSyncedWithBackend(UUID accountUuid, int serverAcceptedVersion, long serverAcceptedAtMs) {
		if (accountUuid == null || serverAcceptedVersion <= 0) return;
		String key = resolveDisclaimerKey(accountUuid);
		long now = currentTimeMillis();
		synchronized (this.disclaimerLock) {
			if (!this.disclaimerLoaded && this.diskCacheDir != null) {
				loadDisclaimerStateFromDiskLocked();
			}
			DisclaimerRecord prev = this.disclaimerRecords.get(key);
			int nextAcceptedVer = prev != null ? Math.max(prev.acceptedVersion(), serverAcceptedVersion) : serverAcceptedVersion;
			long nextAcceptedAt = (prev != null && prev.acceptedAtMs() > 0L)
				? prev.acceptedAtMs()
				: (serverAcceptedAtMs > 0L ? serverAcceptedAtMs : now);
			int nextSyncedVer = prev != null ? Math.max(prev.syncedVersion(), serverAcceptedVersion) : serverAcceptedVersion;
			long nextSyncedAt = (prev != null && prev.syncedAtMs() > 0L && prev.syncedVersion() >= serverAcceptedVersion)
				? prev.syncedAtMs()
				: now;
			this.disclaimerRecords.put(key, new DisclaimerRecord(nextAcceptedVer, nextAcceptedAt, nextSyncedVer, nextSyncedAt));
			this.disclaimerLoaded = true;
			saveDisclaimerStateToDiskLocked();
		}
	}

	public Path getDiskCacheDir() {
		return this.diskCacheDir;
	}

	public long currentTimeMillis() {
		return this.clockMillis.getAsLong();
	}

	public void setClockForTest(LongSupplier clock) {
		this.clockMillis = clock != null ? clock : System::currentTimeMillis;
	}

	public void resetClockForTest() {
		this.clockMillis = System::currentTimeMillis;
	}

	public void setContentHasherForTest(Function<StructureBlueprint, String> hasher) {
		this.contentHasher = hasher != null ? hasher : BlueprintJsonCodec::computeContentHashSafe;
		synchronized (this.worldHashLock) {
			this.cachedWorldCatalogVersion = -1L;
			this.cachedWorldContentHashes = Set.of();
		}
	}

	public void resetContentHasherForTest() {
		setContentHasherForTest(null);
	}

	public long getCacheGeneration() {
		return this.cacheGeneration.get();
	}

	public long getFollowingEpoch() {
		return this.followingEpoch.get();
	}

	public long getOwnMutationSeq() {
		return this.ownMutationSeq.get();
	}

	private static boolean isExpired(long cachedAtMs, long nowMs, long ttlMs) {
		return cachedAtMs <= 0L || nowMs < cachedAtMs || (nowMs - cachedAtMs) >= ttlMs;
	}

	private static long resolveEpochTimestamp(long fetchStartedAtMs, long nowMs, long ttlMs) {
		if (fetchStartedAtMs > 0L && fetchStartedAtMs <= nowMs && !isExpired(fetchStartedAtMs, nowMs, ttlMs)) {
			return fetchStartedAtMs;
		}
		return nowMs;
	}

	public boolean isCategoriesFetchedThisSession() {
		long fetchedAt = this.categoriesFetchedAtMs;
		return fetchedAt > 0L && !isExpired(fetchedAt, currentTimeMillis(), MarketplaceConfig.FEED_CACHE_TTL_MS);
	}

	public void markCategoriesFetched() {
		this.categoriesFetchedAtMs = currentTimeMillis();
	}

	public void markCategoriesFetchedIfGeneration(long expectedGeneration) {
		if (expectedGeneration == this.cacheGeneration.get()) {
			this.categoriesFetchedAtMs = currentTimeMillis();
		}
	}

	public MarketplaceModels.PagedBlueprints getFeedPage(FeedQueryKey key) {
		if (key == null) return null;
		long now = currentTimeMillis();
		synchronized (this.feedPages) {
			if (this.feedPages.isEmpty() || isExpired(this.feedCacheEpochStartedAtMs, now, MarketplaceConfig.FEED_CACHE_TTL_MS)) {
				return null;
			}
			return this.feedPages.get(key);
		}
	}

	/**
	 * Returns a previously cached feed page even if its 1-hour TTL has elapsed or it was evicted for fresh refill (for transient offline fallback).
	 */
	public MarketplaceModels.PagedBlueprints getStaleFeedPage(FeedQueryKey key) {
		if (key == null) return null;
		synchronized (this.feedPages) {
			MarketplaceModels.PagedBlueprints fresh = this.feedPages.get(key);
			return fresh != null ? fresh : this.staleFeedPages.get(key);
		}
	}

	public void putFeedPage(FeedQueryKey key, MarketplaceModels.PagedBlueprints page) {
		putFeedPageIfCurrent(key, page, currentTimeMillis(), -1L, -1L, -1L);
	}

	public void putFeedPageIfCurrent(
		FeedQueryKey key,
		MarketplaceModels.PagedBlueprints page,
		long fetchStartedAtMs,
		long expectedGeneration,
		long expectedFollowingEpoch
	) {
		putFeedPageIfCurrent(key, page, fetchStartedAtMs, expectedGeneration, expectedFollowingEpoch, -1L);
	}

	public void putFeedPageIfCurrent(
		FeedQueryKey key,
		MarketplaceModels.PagedBlueprints page,
		long fetchStartedAtMs,
		long expectedGeneration,
		long expectedFollowingEpoch,
		long expectedOwnMutationSeq
	) {
		if (key == null || page == null) return;
		synchronized (this.feedPages) {
			if (expectedGeneration >= 0L && expectedGeneration != this.cacheGeneration.get()) {
				return;
			}
			if (key.tab() == MarketplaceModels.FeedTab.FOLLOWING
				&& expectedFollowingEpoch >= 0L
				&& expectedFollowingEpoch != this.followingEpoch.get()) {
				return;
			}
			if (expectedOwnMutationSeq >= 0L && expectedOwnMutationSeq != this.ownMutationSeq.get()) {
				return;
			}
			long now = currentTimeMillis();
			if (this.feedCacheEpochStartedAtMs <= 0L || isExpired(this.feedCacheEpochStartedAtMs, now, MarketplaceConfig.FEED_CACHE_TTL_MS)) {
				this.feedPages.clear();
				this.staleFeedPages.clear();
				this.feedCacheEpochStartedAtMs = resolveEpochTimestamp(fetchStartedAtMs, now, MarketplaceConfig.FEED_CACHE_TTL_MS);
			}
			this.feedPages.put(key, page);
			this.staleFeedPages.put(key, page);
		}
	}

	public MarketplaceModels.PagedCreators getTopCreatorsPage(int page, int limit) {
		return getTopCreatorsPage(page, limit, "");
	}

	public MarketplaceModels.PagedCreators getTopCreatorsPage(int page, int limit, String searchQuery) {
		String normQ = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
		long now = currentTimeMillis();
		synchronized (this.topCreatorsPages) {
			if (this.topCreatorsPages.isEmpty() || isExpired(this.topCreatorsEpochStartedAtMs, now, MarketplaceConfig.FEED_CACHE_TTL_MS)) {
				return null;
			}
			return this.topCreatorsPages.get(normQ + ":" + page + ":" + limit);
		}
	}

	/**
	 * Returns a previously cached top-creators page even if its 1-hour TTL has elapsed (for transient offline fallback).
	 */
	public MarketplaceModels.PagedCreators getStaleTopCreatorsPage(int page, int limit, String searchQuery) {
		String normQ = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
		synchronized (this.topCreatorsPages) {
			return this.topCreatorsPages.get(normQ + ":" + page + ":" + limit);
		}
	}

	public void putTopCreatorsPage(int page, int limit, MarketplaceModels.PagedCreators data) {
		putTopCreatorsPage(page, limit, "", data);
	}

	public void putTopCreatorsPage(int page, int limit, String searchQuery, MarketplaceModels.PagedCreators data) {
		putTopCreatorsPageIfCurrent(page, limit, searchQuery, data, currentTimeMillis(), -1L);
	}

	public void putTopCreatorsPageIfCurrent(
		int page,
		int limit,
		String searchQuery,
		MarketplaceModels.PagedCreators data,
		long fetchStartedAtMs,
		long expectedGeneration
	) {
		if (data == null) return;
		String normQ = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
		synchronized (this.topCreatorsPages) {
			if (expectedGeneration >= 0L && expectedGeneration != this.cacheGeneration.get()) {
				return;
			}
			long now = currentTimeMillis();
			if (this.topCreatorsEpochStartedAtMs <= 0L || isExpired(this.topCreatorsEpochStartedAtMs, now, MarketplaceConfig.FEED_CACHE_TTL_MS)) {
				this.topCreatorsPages.clear();
				this.topCreatorsEpochStartedAtMs = resolveEpochTimestamp(fetchStartedAtMs, now, MarketplaceConfig.FEED_CACHE_TTL_MS);
			}
			this.topCreatorsPages.put(normQ + ":" + page + ":" + limit, data);
		}
	}

	public MarketplaceModels.CreatorProfile getCreatorProfile(String uuid) {
		if (uuid == null || uuid.isBlank()) return null;
		String key = uuid.trim().toLowerCase(Locale.ROOT);
		long now = currentTimeMillis();
		synchronized (this.creatorProfiles) {
			CachedCreatorProfile entry = getFreshCreatorProfileLocked(key, now);
			return entry != null ? entry.profile() : null;
		}
	}

	public void putCreatorProfile(MarketplaceModels.CreatorProfile profile) {
		putCreatorProfileIfCurrent(profile, currentTimeMillis(), -1L);
	}

	public void invalidateCreatorProfile(String uuid) {
		if (uuid == null || uuid.isBlank()) return;
		String key = uuid.trim().toLowerCase(Locale.ROOT);
		synchronized (this.creatorProfiles) {
			this.creatorProfiles.remove(key);
		}
	}

	public boolean isBlueprintHiddenFromFeeds(String blueprintId) {
		return blueprintId != null && !blueprintId.isBlank() && this.hiddenFromFeedIds.contains(blueprintId);
	}

	public boolean isBlueprintDeletedInSession(String blueprintId) {
		return blueprintId != null && !blueprintId.isBlank() && this.deletedIdsThisSession.contains(blueprintId);
	}

	public long getActiveEdgeCacheBustSeq() {
		return currentTimeMillis() < this.ownMutationBypassUntilMs ? this.ownMutationSeq.get() : 0L;
	}

	private void recordOwnCatalogMutation(long now) {
		this.ownMutationSeq.incrementAndGet();
		this.ownMutationBypassUntilMs = now + 360_000L;
	}

	public void putCreatorProfileIfCurrent(
		MarketplaceModels.CreatorProfile profile,
		long fetchStartedAtMs,
		long expectedGeneration
	) {
		if (profile == null || profile.uuid() == null || profile.uuid().isBlank()) return;
		String key = profile.uuid().trim().toLowerCase(Locale.ROOT);
		synchronized (this.creatorProfiles) {
			if (expectedGeneration >= 0L && expectedGeneration != this.cacheGeneration.get()) {
				return;
			}
			long now = currentTimeMillis();
			long stampedAt = resolveEpochTimestamp(fetchStartedAtMs, now, MarketplaceConfig.FEED_CACHE_TTL_MS);
			this.creatorProfiles.put(key, new CachedCreatorProfile(profile, stampedAt));
		}
	}

	private CachedCreatorProfile getFreshCreatorProfileLocked(String key, long now) {
		CachedCreatorProfile entry = this.creatorProfiles.get(key);
		if (entry == null) {
			return null;
		}
		if (isExpired(entry.cachedAtMs(), now, MarketplaceConfig.FEED_CACHE_TTL_MS)) {
			this.creatorProfiles.remove(key);
			return null;
		}
		return entry;
	}

	private boolean clearFeedPagesIfExpiredLocked(long now) {
		if (this.feedCacheEpochStartedAtMs <= 0L || isExpired(this.feedCacheEpochStartedAtMs, now, MarketplaceConfig.FEED_CACHE_TTL_MS)) {
			this.feedPages.clear();
			this.staleFeedPages.clear();
			this.feedCacheEpochStartedAtMs = 0L;
			return true;
		}
		return false;
	}

	public boolean hasInstalledThisSession(String blueprintId) {
		return blueprintId != null && this.installedIdsThisSession.contains(blueprintId);
	}

	/**
	 * Reads a blueprint payload from the small RAM LRU cache, or falls back to the disk cache if present.
	 */
	public StructureBlueprint getCachedPayload(String blueprintId, MarketplaceModels.BlueprintSummary summaryHint) {
		BlueprintJsonCodec.DecodedBlueprintResult res = getCachedPayloadResult(blueprintId, summaryHint);
		return res != null ? res.blueprint() : null;
	}

	/**
	 * Reads a decoded blueprint + missing-block compatibility report from RAM or disk cache.
	 */
	public BlueprintJsonCodec.DecodedBlueprintResult getCachedPayloadResult(String blueprintId, MarketplaceModels.BlueprintSummary summaryHint) {
		if (blueprintId == null || blueprintId.isBlank()) {
			return null;
		}
		BlueprintJsonCodec.DecodedBlueprintResult ram = this.payloadRamCache.get(blueprintId);
		if (ram != null) {
			return ram;
		}
		Path dir = this.diskCacheDir;
		if (dir != null) {
			Path file = dir.resolve(sanitizeFileKey(blueprintId) + ".json");
			if (Files.isRegularFile(file)) {
				try {
					String raw = Files.readString(file, StandardCharsets.UTF_8);
					JsonObject obj = JsonParser.parseString(raw).getAsJsonObject();
					String title = summaryHint != null ? summaryHint.title() : null;
					String desc = summaryHint != null ? summaryHint.description() : null;
					BlueprintJsonCodec.DecodedBlueprintResult loaded = BlueprintJsonCodec.decodeBlueprintWithReport(obj, blueprintId, title, desc);
					this.payloadRamCache.put(blueprintId, loaded);
					recordDecodedContentHash(blueprintId, loaded);
					return loaded;
				} catch (Exception ignored) {
					try {
						Files.deleteIfExists(file);
					} catch (IOException ignored2) {}
				}
			}
		}
		return null;
	}

	/**
	 * Caches a downloaded blueprint payload in RAM LRU (max 5) and persists raw JSON to the bounded disk cache.
	 */
	public void putCachedPayload(String blueprintId, JsonObject rawPayloadObj, StructureBlueprint decoded) {
		BlueprintJsonCodec.DecodedBlueprintResult wrapped = decoded != null
			? new BlueprintJsonCodec.DecodedBlueprintResult(decoded, decoded.getBlockCount(), 0, List.of(), List.of(), Map.of(), List.of())
			: null;
		putCachedPayloadResult(blueprintId, rawPayloadObj, wrapped);
	}

	/**
	 * Caches a decoded blueprint + compatibility report in RAM LRU (max 5) and raw JSON on disk.
	 */
	public void putCachedPayloadResult(String blueprintId, JsonObject rawPayloadObj, BlueprintJsonCodec.DecodedBlueprintResult result) {
		if (blueprintId == null || blueprintId.isBlank()) {
			return;
		}
		if (result != null) {
			this.payloadRamCache.put(blueprintId, result);
			recordDecodedContentHash(blueprintId, result);
		}
		Path dir = this.diskCacheDir;
		if (dir != null && rawPayloadObj != null) {
			try {
				Files.createDirectories(dir);
				Path target = dir.resolve(sanitizeFileKey(blueprintId) + ".json");
				Files.writeString(target, BlueprintJsonCodec.COMPACT_GSON.toJson(rawPayloadObj), StandardCharsets.UTF_8);
				pruneDiskCacheIfNeeded(dir);
			} catch (Exception ignored) {}
		}
	}

	private void pruneDiskCacheIfNeeded(Path dir) {
		try (Stream<Path> stream = Files.list(dir)) {
			List<Path> files = new ArrayList<>(stream.filter(Files::isRegularFile).toList());
			long totalBytes = 0L;
			for (Path f : files) {
				totalBytes += Files.size(f);
			}
			if (files.size() <= MarketplaceConfig.MAX_DISK_CACHE_FILES && totalBytes <= MarketplaceConfig.MAX_DISK_CACHE_BYTES) {
				return;
			}
			files.sort(Comparator.comparing(p -> {
				try {
					return Files.getLastModifiedTime(p);
				} catch (IOException e) {
					return FileTime.fromMillis(0L);
				}
			}));
			int remainingCount = files.size();
			for (Path oldest : files) {
				if (remainingCount <= MarketplaceConfig.MAX_DISK_CACHE_FILES && totalBytes <= MarketplaceConfig.MAX_DISK_CACHE_BYTES) {
					break;
				}
				long size = Files.size(oldest);
				if (Files.deleteIfExists(oldest)) {
					remainingCount--;
					totalBytes -= size;
				}
			}
		} catch (IOException ignored) {}
	}

	// -----------------------------------------------------------------------------------------
	// REAL-TIME OPTIMISTIC MUTATION PATCHERS
	// -----------------------------------------------------------------------------------------

	/**
	 * Immediately inserts a newly published blueprint into the author's cached profile and relevant session feeds.
	 */
	public void onOwnBlueprintPublished(MarketplaceModels.BlueprintSummary summary) {
		if (summary == null) return;
		long now = currentTimeMillis();
		this.hiddenFromFeedIds.remove(summary.id());
		this.deletedIdsThisSession.remove(summary.id());
		recordOwnCatalogMutation(now);
		if (summary.authorUuid() != null && !summary.authorUuid().isBlank()) {
			String key = summary.authorUuid().trim().toLowerCase(Locale.ROOT);
			synchronized (this.creatorProfiles) {
				CachedCreatorProfile entry = getFreshCreatorProfileLocked(key, now);
				if (entry != null) {
					MarketplaceModels.CreatorProfile existing = entry.profile();
					List<MarketplaceModels.BlueprintSummary> updatedBuilds = new ArrayList<>();
					updatedBuilds.add(summary);
					for (MarketplaceModels.BlueprintSummary b : existing.builds()) {
						if (!b.id().equals(summary.id())) {
							updatedBuilds.add(b);
						}
					}
					this.creatorProfiles.put(key, new CachedCreatorProfile(new MarketplaceModels.CreatorProfile(
						existing.uuid(), existing.username(), existing.bio(), existing.bioHiddenPendingReview(),
						existing.socialHandles(), existing.pinnedBlueprintIds(),
						existing.followerCount(), existing.totalDownloads(), countPublicBuilds(updatedBuilds),
						existing.official(), existing.founder(), existing.viewerFollowing(),
						List.copyOf(updatedBuilds),
						syncBundleCountsFromBuilds(existing.bundles(), updatedBuilds)
					), entry.cachedAtMs()));
				}
			}
		}
		// Prepend on page 0 of empty-filter NEWEST and TRENDING caches so the creator sees it immediately
		List<FeedQueryKey> shiftedGroups = new ArrayList<>();
		synchronized (this.feedPages) {
			if (!clearFeedPagesIfExpiredLocked(now)) {
				for (Map.Entry<FeedQueryKey, MarketplaceModels.PagedBlueprints> entry : this.feedPages.entrySet()) {
					FeedQueryKey fk = entry.getKey();
					if (fk.page() == 0 && fk.searchQuery().isEmpty()
						&& fk.moddedFilter().matches(summary.modded())
						&& (fk.tab() == MarketplaceModels.FeedTab.NEWEST || fk.tab() == MarketplaceModels.FeedTab.TRENDING)
						&& (fk.categorySlug().isEmpty() || fk.categorySlug().equals(summary.categorySlug()) || summary.tagSlugs().contains(fk.categorySlug()))) {
						List<MarketplaceModels.BlueprintSummary> list = new ArrayList<>();
						list.add(summary);
						for (MarketplaceModels.BlueprintSummary b : entry.getValue().items()) {
							if (!b.id().equals(summary.id()) && list.size() < entry.getValue().limit()) {
								list.add(b);
							}
						}
						int nextTotal = entry.getValue().totalCount() + 1;
						boolean nextHasMore = list.size() < nextTotal;
						MarketplaceModels.PagedBlueprints updatedPage = new MarketplaceModels.PagedBlueprints(
							List.copyOf(list), 0, entry.getValue().limit(), nextTotal, nextHasMore
						);
						entry.setValue(updatedPage);
						this.staleFeedPages.put(fk, updatedPage);
						shiftedGroups.add(fk);
					}
				}
				if (!shiftedGroups.isEmpty()) {
					this.feedPages.keySet().removeIf(k -> k.page() >= 1 && shiftedGroups.stream().anyMatch(k::sameQueryGroup));
				}
			}
		}
		clearTopCreatorsCacheLocked();
	}

	/**
	 * Immediately updates metadata (title, description, category, tags) in RAM when the author saves a PATCH edit.
	 */
	public void onOwnBlueprintUpdated(MarketplaceModels.BlueprintSummary updated) {
		if (updated == null) return;
		long now = currentTimeMillis();
		if (updated.archived()) {
			this.hiddenFromFeedIds.add(updated.id());
		} else {
			this.hiddenFromFeedIds.remove(updated.id());
		}
		recordOwnCatalogMutation(now);
		synchronized (this.feedPages) {
			if (updated.archived()) {
				pruneHiddenIdsFromFeedPagesLocked(Set.of(updated.id()), now);
			} else if (!clearFeedPagesIfExpiredLocked(now)) {
				List<FeedQueryKey> evictFromKeys = new ArrayList<>();
				for (Map.Entry<FeedQueryKey, MarketplaceModels.PagedBlueprints> entry : this.feedPages.entrySet()) {
					FeedQueryKey fk = entry.getKey();
					MarketplaceModels.PagedBlueprints page = entry.getValue();
					boolean matchesQueryFilter = fk.moddedFilter().matches(updated.modded())
						&& (fk.categorySlug().isEmpty()
							|| fk.categorySlug().equals(updated.categorySlug())
							|| updated.tagSlugs().contains(fk.categorySlug()));
					List<MarketplaceModels.BlueprintSummary> items = new ArrayList<>(page.items().size());
					boolean containsUpdated = false;
					for (MarketplaceModels.BlueprintSummary item : page.items()) {
						if (item.id().equals(updated.id())) {
							containsUpdated = true;
							if (matchesQueryFilter) {
								items.add(updated);
							}
						} else {
							items.add(item);
						}
					}
					if (containsUpdated && !matchesQueryFilter) {
						evictFromKeys.add(fk);
					} else if (!containsUpdated && !fk.categorySlug().isEmpty() && matchesQueryFilter) {
						evictFromKeys.add(fk);
					} else if (containsUpdated) {
						MarketplaceModels.PagedBlueprints patched = new MarketplaceModels.PagedBlueprints(
							List.copyOf(items), page.page(), page.limit(), page.totalCount(), page.hasMore()
						);
						entry.setValue(patched);
						this.staleFeedPages.put(fk, patched);
					}
				}
				evictFromKeys.forEach(evictKey -> evictFeedGroupFromPageLocked(evictKey, evictKey.page()));
			}
		}
		if (updated.authorUuid() != null) {
			String key = updated.authorUuid().trim().toLowerCase(Locale.ROOT);
			synchronized (this.creatorProfiles) {
				CachedCreatorProfile entry = getFreshCreatorProfileLocked(key, now);
				if (entry != null) {
					MarketplaceModels.CreatorProfile profile = entry.profile();
					List<MarketplaceModels.BlueprintSummary> items = new ArrayList<>(profile.builds().size());
					for (MarketplaceModels.BlueprintSummary item : profile.builds()) {
						items.add(item.id().equals(updated.id()) ? updated : item);
					}
					this.creatorProfiles.put(key, new CachedCreatorProfile(new MarketplaceModels.CreatorProfile(
						profile.uuid(), profile.username(), profile.bio(), profile.bioHiddenPendingReview(),
						profile.socialHandles(), profile.pinnedBlueprintIds(),
						profile.followerCount(), profile.totalDownloads(), profile.blueprintCount(),
						profile.official(), profile.founder(), profile.viewerFollowing(),
						List.copyOf(items),
						syncBundleCountsFromBuilds(profile.bundles(), items)
					), entry.cachedAtMs()));
				}
			}
		}
	}

	/**
	 * Immediately removes a deleted blueprint from cached feeds, creator builds, and pinned Top 3 IDs.
	 */
	public void onOwnBlueprintDeleted(String blueprintId, String authorUuid) {
		if (blueprintId == null || blueprintId.isBlank()) return;
		long now = currentTimeMillis();
		this.hiddenFromFeedIds.add(blueprintId);
		this.deletedIdsThisSession.add(blueprintId);
		recordOwnCatalogMutation(now);
		this.payloadRamCache.remove(blueprintId);
		this.decodedContentHashes.remove(blueprintId);
		synchronized (this.feedPages) {
			pruneHiddenIdsFromFeedPagesLocked(Set.of(blueprintId), now);
		}
		clearTopCreatorsCacheLocked();
		if (authorUuid != null && !authorUuid.isBlank()) {
			String key = authorUuid.trim().toLowerCase(Locale.ROOT);
			synchronized (this.creatorProfiles) {
				CachedCreatorProfile entry = getFreshCreatorProfileLocked(key, now);
				if (entry != null) {
					MarketplaceModels.CreatorProfile profile = entry.profile();
					int lostDownloads = 0;
					List<MarketplaceModels.BlueprintSummary> kept = new ArrayList<>();
					for (MarketplaceModels.BlueprintSummary item : profile.builds()) {
						if (item.id().equals(blueprintId)) {
							lostDownloads = item.downloads();
						} else {
							kept.add(item);
						}
					}
					List<String> newPins = new ArrayList<>(profile.pinnedBlueprintIds());
					newPins.removeIf(p -> p.equals(blueprintId));
					this.creatorProfiles.put(key, new CachedCreatorProfile(new MarketplaceModels.CreatorProfile(
						profile.uuid(), profile.username(), profile.bio(), profile.bioHiddenPendingReview(),
						profile.socialHandles(), List.copyOf(newPins),
						profile.followerCount(), Math.max(0, profile.totalDownloads() - lostDownloads),
						countPublicBuilds(kept), profile.official(), profile.founder(), profile.viewerFollowing(),
						List.copyOf(kept),
						syncBundleCountsFromBuilds(profile.bundles(), kept)
					), entry.cachedAtMs()));
				}
			}
		}
	}

	/**
	 * Immediately updates cached feeds and creator profile builds after archiving or unarchiving a blueprint.
	 * Preserves the blueprint on the creator's own profile AND preserves its total download stats.
	 */
	public void onOwnBlueprintArchivedUpdated(
		String blueprintId,
		String authorUuid,
		MarketplaceModels.BlueprintSummary updated
	) {
		if (blueprintId == null || blueprintId.isBlank() || updated == null) return;
		long now = currentTimeMillis();
		recordOwnCatalogMutation(now);
		if (updated.archived()) {
			this.hiddenFromFeedIds.add(blueprintId);
		} else {
			this.hiddenFromFeedIds.remove(blueprintId);
		}
		synchronized (this.feedPages) {
			if (updated.archived()) {
				pruneHiddenIdsFromFeedPagesLocked(Set.of(blueprintId), now);
			} else {
				this.feedPages.clear();
				this.staleFeedPages.clear();
				this.feedCacheEpochStartedAtMs = 0L;
			}
		}
		clearTopCreatorsCacheLocked();
		if (authorUuid != null && !authorUuid.isBlank()) {
			String key = authorUuid.trim().toLowerCase(Locale.ROOT);
			synchronized (this.creatorProfiles) {
				CachedCreatorProfile entry = getFreshCreatorProfileLocked(key, now);
				if (entry != null) {
					MarketplaceModels.CreatorProfile profile = entry.profile();
					List<MarketplaceModels.BlueprintSummary> nextBuilds = new ArrayList<>(profile.builds().size());
					for (MarketplaceModels.BlueprintSummary item : profile.builds()) {
						nextBuilds.add(item.id().equals(blueprintId) ? updated : item);
					}
					List<String> nextPins = new ArrayList<>(profile.pinnedBlueprintIds());
					if (updated.archived()) {
						nextPins.removeIf(p -> p.equals(blueprintId));
					}
					this.creatorProfiles.put(key, new CachedCreatorProfile(new MarketplaceModels.CreatorProfile(
						profile.uuid(), profile.username(), profile.bio(), profile.bioHiddenPendingReview(),
						profile.socialHandles(), List.copyOf(nextPins),
						profile.followerCount(), profile.totalDownloads(),
						countPublicBuilds(nextBuilds), profile.official(), profile.founder(), profile.viewerFollowing(),
						List.copyOf(nextBuilds),
						syncBundleCountsFromBuilds(profile.bundles(), nextBuilds)
					), entry.cachedAtMs()));
				}
			}
		}
	}

	/**
	 * Immediately patches the viewer's own profile in cache after saving bio, handles, or pinned Top 3.
	 */
	public void onOwnProfileUpdated(MarketplaceModels.CreatorProfile updatedProfile) {
		putCreatorProfile(updatedProfile);
	}

	/**
	 * Immediately patches follow state and follower count on the target creator profile + Following feed cache.
	 */
	public void onFollowToggled(String creatorUuid, boolean nowFollowing, int authoritativeFollowerCount) {
		if (creatorUuid == null || creatorUuid.isBlank()) return;
		long now = currentTimeMillis();
		String key = creatorUuid.trim().toLowerCase(Locale.ROOT);
		synchronized (this.creatorProfiles) {
			CachedCreatorProfile entry = getFreshCreatorProfileLocked(key, now);
			if (entry != null) {
				MarketplaceModels.CreatorProfile profile = entry.profile();
				int nextCount = authoritativeFollowerCount >= 0 ? authoritativeFollowerCount
					: Math.max(0, profile.followerCount() + (nowFollowing && !profile.viewerFollowing() ? 1 : (!nowFollowing && profile.viewerFollowing() ? -1 : 0)));
				this.creatorProfiles.put(key, new CachedCreatorProfile(new MarketplaceModels.CreatorProfile(
					profile.uuid(), profile.username(), profile.bio(), profile.bioHiddenPendingReview(),
					profile.socialHandles(), profile.pinnedBlueprintIds(),
					nextCount, profile.totalDownloads(), profile.blueprintCount(),
					profile.official(), profile.founder(), nowFollowing, profile.builds(), profile.bundles()
				), entry.cachedAtMs()));
			}
		}
		// Invalidate cached FOLLOWING feed pages so toggling Follow reflects immediately there too
		this.followingEpoch.incrementAndGet();
		synchronized (this.feedPages) {
			if (!clearFeedPagesIfExpiredLocked(now)) {
				this.feedPages.keySet().removeIf(k -> k.tab() == MarketplaceModels.FeedTab.FOLLOWING);
				if (this.feedPages.isEmpty()) {
					this.feedCacheEpochStartedAtMs = 0L;
				}
			}
		}
		synchronized (this.topCreatorsPages) {
			this.topCreatorsPages.clear();
			this.topCreatorsEpochStartedAtMs = 0L;
		}
	}

	/**
	 * Immediately updates the displayed download badge count when the player installs a blueprint.
	 */
	public void onBlueprintInstalled(String blueprintId, int authoritativeDownloads) {
		if (blueprintId == null || blueprintId.isBlank()) return;
		this.installedIdsThisSession.add(blueprintId);
		long now = currentTimeMillis();
		synchronized (this.feedPages) {
			if (clearFeedPagesIfExpiredLocked(now)) {
				return;
			}
			for (Map.Entry<FeedQueryKey, MarketplaceModels.PagedBlueprints> entry : this.feedPages.entrySet()) {
				MarketplaceModels.PagedBlueprints page = entry.getValue();
				List<MarketplaceModels.BlueprintSummary> items = new ArrayList<>(page.items().size());
				boolean changed = false;
				for (MarketplaceModels.BlueprintSummary b : page.items()) {
					if (b.id().equals(blueprintId)) {
						int nextDl = authoritativeDownloads >= 0 ? authoritativeDownloads : (b.downloads() + 1);
						items.add(withDownloads(b, nextDl));
						changed = true;
					} else {
						items.add(b);
					}
				}
				if (changed) {
					entry.setValue(new MarketplaceModels.PagedBlueprints(
						List.copyOf(items), page.page(), page.limit(), page.totalCount(), page.hasMore()
					));
				}
			}
		}
	}

	public void onOwnBundleCreated(String authorUuid, MarketplaceModels.CreatorBundle bundle) {
		if (authorUuid == null || authorUuid.isBlank() || bundle == null || bundle.id().isBlank()) return;
		long now = currentTimeMillis();
		String key = authorUuid.trim().toLowerCase(Locale.ROOT);
		synchronized (this.creatorProfiles) {
			CachedCreatorProfile entry = getFreshCreatorProfileLocked(key, now);
			if (entry != null) {
				MarketplaceModels.CreatorProfile profile = entry.profile();
				List<MarketplaceModels.CreatorBundle> next = new ArrayList<>(profile.bundles().size() + 1);
				boolean replaced = false;
				for (MarketplaceModels.CreatorBundle existing : profile.bundles()) {
					if (existing.id().equals(bundle.id())) {
						next.add(bundle);
						replaced = true;
					} else {
						next.add(existing);
					}
				}
				if (!replaced) {
					next.add(bundle);
				}
				this.creatorProfiles.put(key, new CachedCreatorProfile(new MarketplaceModels.CreatorProfile(
					profile.uuid(), profile.username(), profile.bio(), profile.bioHiddenPendingReview(),
					profile.socialHandles(), profile.pinnedBlueprintIds(),
					profile.followerCount(), profile.totalDownloads(), profile.blueprintCount(),
					profile.official(), profile.founder(), profile.viewerFollowing(), profile.builds(),
					List.copyOf(next)
				), entry.cachedAtMs()));
			}
		}
	}

	public void onOwnBundleRenamed(String authorUuid, String bundleId, String newName) {
		if (bundleId == null || bundleId.isBlank() || newName == null || newName.isBlank()) return;
		long now = currentTimeMillis();
		String cleanName = newName.trim();
		synchronized (this.feedPages) {
			if (!clearFeedPagesIfExpiredLocked(now)) {
				for (Map.Entry<FeedQueryKey, MarketplaceModels.PagedBlueprints> entry : this.feedPages.entrySet()) {
					MarketplaceModels.PagedBlueprints page = entry.getValue();
					List<MarketplaceModels.BlueprintSummary> updated = new ArrayList<>(page.items().size());
					boolean changed = false;
					for (MarketplaceModels.BlueprintSummary item : page.items()) {
						if (bundleId.equals(item.bundleId())) {
							updated.add(item.withBundle(bundleId, cleanName));
							changed = true;
						} else {
							updated.add(item);
						}
					}
					if (changed) {
						entry.setValue(new MarketplaceModels.PagedBlueprints(
							List.copyOf(updated), page.page(), page.limit(), page.totalCount(), page.hasMore()
						));
					}
				}
			}
		}
		if (authorUuid != null && !authorUuid.isBlank()) {
			String key = authorUuid.trim().toLowerCase(Locale.ROOT);
			synchronized (this.creatorProfiles) {
				CachedCreatorProfile entry = getFreshCreatorProfileLocked(key, now);
				if (entry != null) {
					MarketplaceModels.CreatorProfile profile = entry.profile();
					List<MarketplaceModels.CreatorBundle> nextBundles = new ArrayList<>(profile.bundles().size());
					for (MarketplaceModels.CreatorBundle b : profile.bundles()) {
						nextBundles.add(b.id().equals(bundleId) ? b.withName(cleanName) : b);
					}
					List<MarketplaceModels.BlueprintSummary> nextBuilds = new ArrayList<>(profile.builds().size());
					for (MarketplaceModels.BlueprintSummary item : profile.builds()) {
						nextBuilds.add(bundleId.equals(item.bundleId()) ? item.withBundle(bundleId, cleanName) : item);
					}
					this.creatorProfiles.put(key, new CachedCreatorProfile(new MarketplaceModels.CreatorProfile(
						profile.uuid(), profile.username(), profile.bio(), profile.bioHiddenPendingReview(),
						profile.socialHandles(), profile.pinnedBlueprintIds(),
						profile.followerCount(), profile.totalDownloads(), profile.blueprintCount(),
						profile.official(), profile.founder(), profile.viewerFollowing(),
						List.copyOf(nextBuilds), List.copyOf(nextBundles)
					), entry.cachedAtMs()));
				}
			}
		}
	}

	public void onOwnBundleDeleted(String bundleId, String authorUuid, MarketplaceModels.BundleDeleteMode mode) {
		if (bundleId == null || bundleId.isBlank()) return;
		long now = currentTimeMillis();
		boolean deleteBuilds = mode == MarketplaceModels.BundleDeleteMode.DELETE_BLUEPRINTS;
		Set<String> removedIds = new LinkedHashSet<>();

		synchronized (this.feedPages) {
			if (!clearFeedPagesIfExpiredLocked(now)) {
				if (deleteBuilds) {
					for (MarketplaceModels.PagedBlueprints page : this.feedPages.values()) {
						for (MarketplaceModels.BlueprintSummary item : page.items()) {
							if (bundleId.equals(item.bundleId())) {
								removedIds.add(item.id());
							}
						}
					}
				} else {
					for (Map.Entry<FeedQueryKey, MarketplaceModels.PagedBlueprints> entry : this.feedPages.entrySet()) {
						MarketplaceModels.PagedBlueprints page = entry.getValue();
						List<MarketplaceModels.BlueprintSummary> next = new ArrayList<>(page.items().size());
						boolean changed = false;
						for (MarketplaceModels.BlueprintSummary item : page.items()) {
							if (bundleId.equals(item.bundleId())) {
								changed = true;
								next.add(item.withBundle("", ""));
							} else {
								next.add(item);
							}
						}
						if (changed) {
							MarketplaceModels.PagedBlueprints updatedPage = new MarketplaceModels.PagedBlueprints(
								List.copyOf(next), page.page(), page.limit(), page.totalCount(), page.hasMore()
							);
							entry.setValue(updatedPage);
							this.staleFeedPages.put(entry.getKey(), updatedPage);
						}
					}
				}
			}
		}

		if (authorUuid != null && !authorUuid.isBlank()) {
			String key = authorUuid.trim().toLowerCase(Locale.ROOT);
			synchronized (this.creatorProfiles) {
				CachedCreatorProfile entry = getFreshCreatorProfileLocked(key, now);
				if (entry != null) {
					MarketplaceModels.CreatorProfile profile = entry.profile();
					List<MarketplaceModels.CreatorBundle> nextBundles = new ArrayList<>(profile.bundles().size());
					for (MarketplaceModels.CreatorBundle b : profile.bundles()) {
						if (!b.id().equals(bundleId)) {
							nextBundles.add(b);
						}
					}
					List<MarketplaceModels.BlueprintSummary> nextBuilds = new ArrayList<>(profile.builds().size());
					int lostDownloads = 0;
					for (MarketplaceModels.BlueprintSummary item : profile.builds()) {
						if (bundleId.equals(item.bundleId())) {
							if (deleteBuilds) {
								removedIds.add(item.id());
								lostDownloads += item.downloads();
							} else {
								nextBuilds.add(item.withBundle("", ""));
							}
						} else {
							nextBuilds.add(item);
						}
					}
					List<String> nextPins = new ArrayList<>(profile.pinnedBlueprintIds());
					if (deleteBuilds && !removedIds.isEmpty()) {
						nextPins.removeIf(removedIds::contains);
					}
					this.creatorProfiles.put(key, new CachedCreatorProfile(new MarketplaceModels.CreatorProfile(
						profile.uuid(), profile.username(), profile.bio(), profile.bioHiddenPendingReview(),
						profile.socialHandles(), List.copyOf(nextPins),
						profile.followerCount(), Math.max(0, profile.totalDownloads() - lostDownloads),
						countPublicBuilds(nextBuilds), profile.official(), profile.founder(), profile.viewerFollowing(),
						List.copyOf(nextBuilds), List.copyOf(nextBundles)
					), entry.cachedAtMs()));
				}
			}
		}

		if (deleteBuilds) {
			recordOwnCatalogMutation(now);
			this.hiddenFromFeedIds.addAll(removedIds);
			this.deletedIdsThisSession.addAll(removedIds);
			for (String id : removedIds) {
				this.payloadRamCache.remove(id);
				this.decodedContentHashes.remove(id);
			}
			synchronized (this.feedPages) {
				pruneHiddenIdsFromFeedPagesLocked(removedIds, now);
			}
			clearTopCreatorsCacheLocked();
		}
	}

	private void clearTopCreatorsCacheLocked() {
		synchronized (this.topCreatorsPages) {
			this.topCreatorsPages.clear();
			this.topCreatorsEpochStartedAtMs = 0L;
		}
	}

	/**
	 * Removes deleted/archived blueprint IDs from cached feed pages (and stale backups),
	 * shifting items forward from subsequent cached pages into offline fallback and evicting
	 * underfilled or page-shifted entries from fresh {@link #feedPages} when more results exist
	 * on the server so Marketplace always refills back up to a full page.
	 */
	private void pruneHiddenIdsFromFeedPagesLocked(Set<String> removedIds, long now) {
		if (removedIds == null || removedIds.isEmpty()) {
			return;
		}
		pruneStaleBackupEntriesLocked(removedIds);
		if (clearFeedPagesIfExpiredLocked(now)) {
			return;
		}
		List<FeedQueryKey> minEvictedPerGroup = new ArrayList<>();
		List<Map.Entry<FeedQueryKey, MarketplaceModels.PagedBlueprints>> snapshot = new ArrayList<>(this.feedPages.entrySet());
		for (Map.Entry<FeedQueryKey, MarketplaceModels.PagedBlueprints> entry : snapshot) {
			FeedQueryKey fk = entry.getKey();
			MarketplaceModels.PagedBlueprints page = entry.getValue();
			List<MarketplaceModels.BlueprintSummary> kept = new ArrayList<>(page.items().size());
			int removedHere = 0;
			for (MarketplaceModels.BlueprintSummary item : page.items()) {
				if (removedIds.contains(item.id())) {
					removedHere++;
				} else {
					kept.add(item);
				}
			}
			if (removedHere <= 0) {
				continue;
			}
			int nextTotal = Math.max(0, page.totalCount() - removedHere);
			int offset = Math.max(0, fk.page()) * Math.max(1, page.limit());
			boolean hasMoreBeyondPage = page.hasMore() || nextTotal > (offset + kept.size());
			boolean underfilledWithMore = kept.size() < page.limit() && hasMoreBeyondPage;

			// Build offline fallback filled from subsequent cached pages of the same query when available.
			List<MarketplaceModels.BlueprintSummary> staleFilled = new ArrayList<>(kept);
			if (staleFilled.size() < page.limit()) {
				Set<String> seenIds = new HashSet<>();
				for (MarketplaceModels.BlueprintSummary b : staleFilled) {
					seenIds.add(b.id());
				}
				for (int lookahead = fk.page() + 1; staleFilled.size() < page.limit(); lookahead++) {
					MarketplaceModels.PagedBlueprints nextPage = this.feedPages.get(fk.withPage(lookahead));
					if (nextPage == null || nextPage.items().isEmpty()) {
						break;
					}
					for (MarketplaceModels.BlueprintSummary candidate : nextPage.items()) {
						if (!removedIds.contains(candidate.id()) && seenIds.add(candidate.id())) {
							staleFilled.add(candidate);
							if (staleFilled.size() >= page.limit()) {
								break;
							}
						}
					}
				}
			}
			MarketplaceModels.PagedBlueprints stalePage = new MarketplaceModels.PagedBlueprints(
				List.copyOf(staleFilled), page.page(), page.limit(), nextTotal, (offset + staleFilled.size()) < nextTotal
			);
			this.staleFeedPages.put(fk, stalePage);

			if (underfilledWithMore) {
				minEvictedPerGroup.add(fk);
			} else {
				MarketplaceModels.PagedBlueprints updatedPage = new MarketplaceModels.PagedBlueprints(
					List.copyOf(kept), page.page(), page.limit(), nextTotal, (offset + kept.size()) < nextTotal
				);
				this.feedPages.put(fk, updatedPage);
				this.staleFeedPages.put(fk, updatedPage);
			}
		}
		for (FeedQueryKey evicted : minEvictedPerGroup) {
			evictFeedGroupFromPageLocked(evicted, evicted.page());
		}
	}

	private void pruneStaleBackupEntriesLocked(Set<String> removedIds) {
		for (Map.Entry<FeedQueryKey, MarketplaceModels.PagedBlueprints> entry : new ArrayList<>(this.staleFeedPages.entrySet())) {
			MarketplaceModels.PagedBlueprints page = entry.getValue();
			List<MarketplaceModels.BlueprintSummary> kept = new ArrayList<>(page.items().size());
			int removedHere = 0;
			for (MarketplaceModels.BlueprintSummary item : page.items()) {
				if (removedIds.contains(item.id())) {
					removedHere++;
				} else {
					kept.add(item);
				}
			}
			if (removedHere > 0) {
				int nextTotal = Math.max(0, page.totalCount() - removedHere);
				int offset = Math.max(0, entry.getKey().page()) * Math.max(1, page.limit());
				entry.setValue(new MarketplaceModels.PagedBlueprints(
					List.copyOf(kept), page.page(), page.limit(), nextTotal, (offset + kept.size()) < nextTotal
				));
			}
		}
	}

	private void evictFeedGroupFromPageLocked(FeedQueryKey groupKey, int minPage) {
		this.feedPages.keySet().removeIf(k -> k.page() >= minPage && k.sameQueryGroup(groupKey));
	}

	private static int countPublicBuilds(List<MarketplaceModels.BlueprintSummary> builds) {
		int count = 0;
		if (builds != null) {
			for (MarketplaceModels.BlueprintSummary b : builds) {
				if (b != null && !b.archived()) {
					count++;
				}
			}
		}
		return count;
	}

	private static List<MarketplaceModels.CreatorBundle> syncBundleCountsFromBuilds(
		List<MarketplaceModels.CreatorBundle> bundles,
		List<MarketplaceModels.BlueprintSummary> builds
	) {
		if (bundles == null || bundles.isEmpty()) {
			return List.of();
		}
		Map<String, Integer> counts = new LinkedHashMap<>();
		if (builds != null) {
			for (MarketplaceModels.BlueprintSummary b : builds) {
				if (b != null && !b.bundleId().isBlank()) {
					counts.merge(b.bundleId(), 1, Integer::sum);
				}
			}
		}
		List<MarketplaceModels.CreatorBundle> out = new ArrayList<>(bundles.size());
		for (MarketplaceModels.CreatorBundle b : bundles) {
			out.add(b.withBuildCount(counts.getOrDefault(b.id(), 0)));
		}
		return List.copyOf(out);
	}

	private static MarketplaceModels.BlueprintSummary withDownloads(MarketplaceModels.BlueprintSummary b, int downloads) {
		return b.withDownloads(downloads);
	}

	public MarketplaceModels.NotificationFeed getCachedNotificationsIfFresh(boolean requireAuthenticated) {
		MarketplaceModels.NotificationFeed feed = this.cachedNotifications;
		if (feed == null) return null;
		if (requireAuthenticated && !feed.authenticated()) return null;
		if (isExpired(this.cachedNotificationsAtMs, currentTimeMillis(), NOTIFICATION_CACHE_TTL_MS)) {
			return null;
		}
		return feed;
	}

	public MarketplaceModels.NotificationFeed getCachedNotificationsSnapshot() {
		return this.cachedNotifications;
	}

	public void putNotifications(MarketplaceModels.NotificationFeed feed) {
		if (feed != null) {
			this.cachedNotifications = feed;
			this.cachedNotificationsAtMs = currentTimeMillis();
		}
	}

	public void invalidateNotificationsCache() {
		this.cachedNotificationsAtMs = 0L;
	}

	public boolean isLocalBroadcastRead(long id) {
		if (!this.localReadBroadcastsLoaded && this.diskCacheDir != null) {
			loadLocalReadBroadcastIdsFromDisk();
		}
		return this.localReadBroadcastIds.contains(id);
	}

	public List<Long> getLocalReadBroadcastIds() {
		if (!this.localReadBroadcastsLoaded && this.diskCacheDir != null) {
			loadLocalReadBroadcastIdsFromDisk();
		}
		synchronized (this.localReadBroadcastIds) {
			return List.copyOf(this.localReadBroadcastIds);
		}
	}

	public void markLocalBroadcastRead(long id) {
		if (id <= 0) return;
		if (!this.localReadBroadcastsLoaded && this.diskCacheDir != null) {
			loadLocalReadBroadcastIdsFromDisk();
		}
		synchronized (this.localReadBroadcastIds) {
			this.localReadBroadcastIds.remove(id);
			this.localReadBroadcastIds.add(id);
			while (this.localReadBroadcastIds.size() > MAX_LOCAL_READ_BROADCAST_IDS) {
				Long oldest = this.localReadBroadcastIds.iterator().next();
				this.localReadBroadcastIds.remove(oldest);
			}
		}
		saveLocalReadBroadcastIdsToDisk();
	}

	public void markLocalBroadcastsRead(List<Long> ids) {
		if (ids == null || ids.isEmpty()) return;
		if (!this.localReadBroadcastsLoaded && this.diskCacheDir != null) {
			loadLocalReadBroadcastIdsFromDisk();
		}
		synchronized (this.localReadBroadcastIds) {
			for (Long id : ids) {
				if (id == null || id <= 0) continue;
				this.localReadBroadcastIds.remove(id);
				this.localReadBroadcastIds.add(id);
			}
			while (this.localReadBroadcastIds.size() > MAX_LOCAL_READ_BROADCAST_IDS) {
				Long oldest = this.localReadBroadcastIds.iterator().next();
				this.localReadBroadcastIds.remove(oldest);
			}
		}
		saveLocalReadBroadcastIdsToDisk();
	}

	public void markNotificationReadOptimistic(long notificationId) {
		MarketplaceModels.NotificationFeed cur = this.cachedNotifications;
		if (cur == null) return;
		List<MarketplaceModels.NotificationItem> next = new ArrayList<>(cur.items().size());
		int unread = 0;
		for (MarketplaceModels.NotificationItem item : cur.items()) {
			MarketplaceModels.NotificationItem updated = (item.id() == notificationId && !item.read())
				? item.withRead(true)
				: item;
			if (!updated.read()) unread++;
			next.add(updated);
		}
		this.cachedNotifications = new MarketplaceModels.NotificationFeed(List.copyOf(next), unread, cur.authenticated());
	}

	public void markAllNotificationsReadOptimistic() {
		MarketplaceModels.NotificationFeed cur = this.cachedNotifications;
		if (cur == null) return;
		List<MarketplaceModels.NotificationItem> next = new ArrayList<>(cur.items().size());
		for (MarketplaceModels.NotificationItem item : cur.items()) {
			next.add(item.read() ? item : item.withRead(true));
		}
		this.cachedNotifications = new MarketplaceModels.NotificationFeed(List.copyOf(next), 0, cur.authenticated());
	}

	public synchronized void removeNotificationOptimistic(long notificationId) {
		MarketplaceModels.NotificationFeed cur = this.cachedNotifications;
		if (cur == null || cur.items().isEmpty()) return;
		List<MarketplaceModels.NotificationItem> next = new ArrayList<>(cur.items().size());
		int unread = 0;
		for (MarketplaceModels.NotificationItem item : cur.items()) {
			if (item.id() == notificationId) {
				continue;
			}
			if (!item.read()) unread++;
			next.add(item);
		}
		this.cachedNotifications = new MarketplaceModels.NotificationFeed(List.copyOf(next), unread, cur.authenticated());
	}

	private void loadLocalReadBroadcastIdsFromDisk() {
		this.localReadBroadcastsLoaded = true;
		Path dir = this.diskCacheDir;
		if (dir == null) return;
		Path file = dir.resolve("read_broadcasts.json");
		if (!Files.isRegularFile(file)) return;
		try {
			String raw = Files.readString(file, StandardCharsets.UTF_8);
			JsonElement el = JsonParser.parseString(raw);
			if (el.isJsonArray()) {
				synchronized (this.localReadBroadcastIds) {
					for (JsonElement item : el.getAsJsonArray()) {
						if (item.isJsonPrimitive() && item.getAsJsonPrimitive().isNumber()) {
							long id = item.getAsLong();
							if (id > 0) this.localReadBroadcastIds.add(id);
						}
					}
				}
			}
		} catch (Exception ignored) {}
	}

	private void saveLocalReadBroadcastIdsToDisk() {
		Path dir = this.diskCacheDir;
		if (dir == null) return;
		try {
			Files.createDirectories(dir);
			JsonArray arr = new JsonArray();
			synchronized (this.localReadBroadcastIds) {
				for (Long id : this.localReadBroadcastIds) {
					arr.add(id);
				}
			}
			Files.writeString(dir.resolve("read_broadcasts.json"), arr.toString(), StandardCharsets.UTF_8);
		} catch (Exception ignored) {}
	}

	private void loadDisclaimerStateFromDiskLocked() {
		this.disclaimerLoaded = true;
		Path dir = this.diskCacheDir;
		if (dir == null) return;
		Path file = dir.resolve("disclaimer_ack.json");
		if (!Files.isRegularFile(file)) return;
		try {
			String raw = Files.readString(file, StandardCharsets.UTF_8);
			JsonElement el = JsonParser.parseString(raw);
			if (!el.isJsonObject()) return;
			JsonObject obj = el.getAsJsonObject();
			this.disclaimerRecords.clear();

			if (obj.has("acceptedVersion") && !obj.get("acceptedVersion").isJsonNull()) {
				int v = obj.get("acceptedVersion").getAsInt();
				long ts = (obj.has("acceptedAtMs") && !obj.get("acceptedAtMs").isJsonNull()) ? obj.get("acceptedAtMs").getAsLong() : 0L;
				this.disclaimerRecords.put(ANONYMOUS_DISCLAIMER_KEY, new DisclaimerRecord(v, ts, 0, 0L));
			}
			if (obj.has("anonymous") && obj.get("anonymous").isJsonObject()) {
				JsonObject ao = obj.getAsJsonObject("anonymous");
				int v = (ao.has("acceptedVersion") && !ao.get("acceptedVersion").isJsonNull()) ? ao.get("acceptedVersion").getAsInt() : 0;
				long ts = (ao.has("acceptedAtMs") && !ao.get("acceptedAtMs").isJsonNull()) ? ao.get("acceptedAtMs").getAsLong() : 0L;
				this.disclaimerRecords.put(ANONYMOUS_DISCLAIMER_KEY, new DisclaimerRecord(v, ts, 0, 0L));
			}
			if (obj.has("accounts") && obj.get("accounts").isJsonObject()) {
				for (Map.Entry<String, JsonElement> e : obj.getAsJsonObject("accounts").entrySet()) {
					if (!e.getValue().isJsonObject()) continue;
					JsonObject recObj = e.getValue().getAsJsonObject();
					int av = (recObj.has("acceptedVersion") && !recObj.get("acceptedVersion").isJsonNull()) ? recObj.get("acceptedVersion").getAsInt() : 0;
					long ats = (recObj.has("acceptedAtMs") && !recObj.get("acceptedAtMs").isJsonNull()) ? recObj.get("acceptedAtMs").getAsLong() : 0L;
					int sv = (recObj.has("syncedVersion") && !recObj.get("syncedVersion").isJsonNull()) ? recObj.get("syncedVersion").getAsInt() : 0;
					long sts = (recObj.has("syncedAtMs") && !recObj.get("syncedAtMs").isJsonNull()) ? recObj.get("syncedAtMs").getAsLong() : 0L;
					this.disclaimerRecords.put(e.getKey().toLowerCase(Locale.ROOT), new DisclaimerRecord(av, ats, sv, sts));
				}
			}
		} catch (Exception ignored) {}
	}

	private void saveDisclaimerStateToDiskLocked() {
		Path dir = this.diskCacheDir;
		if (dir == null) return;
		try {
			Files.createDirectories(dir);
			JsonObject obj = new JsonObject();
			DisclaimerRecord anon = this.disclaimerRecords.get(ANONYMOUS_DISCLAIMER_KEY);
			if (anon != null) {
				obj.addProperty("acceptedVersion", anon.acceptedVersion());
				obj.addProperty("acceptedAtMs", anon.acceptedAtMs());
				JsonObject anonObj = new JsonObject();
				anonObj.addProperty("acceptedVersion", anon.acceptedVersion());
				anonObj.addProperty("acceptedAtMs", anon.acceptedAtMs());
				obj.add("anonymous", anonObj);
			}
			JsonObject accountsObj = new JsonObject();
			for (Map.Entry<String, DisclaimerRecord> e : this.disclaimerRecords.entrySet()) {
				if (ANONYMOUS_DISCLAIMER_KEY.equals(e.getKey())) continue;
				DisclaimerRecord rec = e.getValue();
				JsonObject ro = new JsonObject();
				ro.addProperty("acceptedVersion", rec.acceptedVersion());
				ro.addProperty("acceptedAtMs", rec.acceptedAtMs());
				ro.addProperty("syncedVersion", rec.syncedVersion());
				ro.addProperty("syncedAtMs", rec.syncedAtMs());
				accountsObj.add(e.getKey(), ro);
			}
			obj.add("accounts", accountsObj);
			Files.writeString(dir.resolve("disclaimer_ack.json"), obj.toString(), StandardCharsets.UTF_8);
		} catch (Exception ignored) {}
	}

	public void clearAll() {
		this.cacheGeneration.incrementAndGet();
		this.followingEpoch.incrementAndGet();
		synchronized (this.feedPages) {
			this.feedPages.clear();
			this.staleFeedPages.clear();
			this.feedCacheEpochStartedAtMs = 0L;
		}
		synchronized (this.topCreatorsPages) {
			this.topCreatorsPages.clear();
			this.topCreatorsEpochStartedAtMs = 0L;
		}
		synchronized (this.creatorProfiles) {
			this.creatorProfiles.clear();
		}
		this.payloadRamCache.clear();
		this.decodedContentHashes.clear();
		synchronized (this.worldHashLock) {
			this.cachedWorldCatalogVersion = -1L;
			this.cachedWorldContentHashes = Set.of();
		}
		this.installedIdsThisSession.clear();
		this.categoriesFetchedAtMs = 0L;
		this.cachedNotifications = null;
		this.cachedNotificationsAtMs = 0L;
		this.localReadBroadcastIds.clear();
		this.localReadBroadcastsLoaded = false;
		synchronized (this.disclaimerLock) {
			this.disclaimerRecords.clear();
			this.disclaimerLoaded = false;
		}
	}

	/**
	 * Records the SHA-256 content hash for a complete (non-missing-block) decoded blueprint in RAM.
	 */
	public void recordDecodedContentHash(String blueprintId, BlueprintJsonCodec.DecodedBlueprintResult result) {
		if (blueprintId == null || blueprintId.isBlank() || result == null || result.hasMissingBlocks()) {
			return;
		}
		String hash = hashBlueprintSafely(result.blueprint());
		if (!hash.isBlank()) {
			this.decodedContentHashes.put(blueprintId, hash);
		}
	}

	private String hashBlueprintSafely(StructureBlueprint blueprint) {
		if (blueprint == null || blueprint.getBlocks().isEmpty()) {
			return "";
		}
		try {
			String h = this.contentHasher.apply(blueprint);
			return h != null ? h.trim().toLowerCase(Locale.ROOT) : "";
		} catch (Throwable ignored) {
			return "";
		}
	}

	/**
	 * Returns cached SHA-256 content hashes for all non-empty blueprints currently in {@link BlueprintRegistry},
	 * lazily recomputing only when {@link BlueprintRegistry#getCatalogVersion()} changes.
	 */
	public Set<String> getWorldCatalogContentHashes() {
		long version = BlueprintRegistry.getCatalogVersion();
		synchronized (this.worldHashLock) {
			if (version == this.cachedWorldCatalogVersion) {
				return this.cachedWorldContentHashes;
			}
			Set<String> hashes = new LinkedHashSet<>();
			for (StructureBlueprint bp : BlueprintRegistry.getAll()) {
				String hash = hashBlueprintSafely(bp);
				if (!hash.isBlank()) {
					hashes.add(hash);
				}
			}
			this.cachedWorldContentHashes = Set.copyOf(hashes);
			this.cachedWorldCatalogVersion = version;
			return this.cachedWorldContentHashes;
		}
	}

	/**
	 * Returns true if the given summary is already present in the player's current world catalog—either
	 * under its canonical {@code sbm_<id>} import ID or via exact block {@code contentHash} match
	 * (covering self-published {@code custom_*} builds and local {@code .blueprint.json} imports).
	 */
	public boolean isBlueprintInWorld(MarketplaceModels.BlueprintSummary summary) {
		return isBlueprintInWorld(summary, null);
	}

	public boolean isBlueprintInWorld(
		MarketplaceModels.BlueprintSummary summary,
		BlueprintJsonCodec.DecodedBlueprintResult loadedDecode
	) {
		if (summary == null || summary.id() == null || summary.id().isBlank()) {
			return false;
		}
		String canonicalId = BlueprintJsonCodec.canonicalImportId(summary.id());
		if (canonicalId != null && BlueprintRegistry.get(canonicalId).isPresent()) {
			return true;
		}
		String candidateHash = "";
		if (loadedDecode != null) {
			if (loadedDecode.hasMissingBlocks()) {
				return false;
			}
			candidateHash = hashBlueprintSafely(loadedDecode.blueprint());
		} else if (!summary.contentHash().isBlank()) {
			candidateHash = summary.contentHash();
		} else {
			String cached = this.decodedContentHashes.get(summary.id());
			if (cached != null) {
				candidateHash = cached;
			}
		}
		return !candidateHash.isBlank() && getWorldCatalogContentHashes().contains(candidateHash);
	}

	private static String sanitizeFileKey(String id) {
		return id.replaceAll("[^a-zA-Z0-9._-]", "_");
	}
}
