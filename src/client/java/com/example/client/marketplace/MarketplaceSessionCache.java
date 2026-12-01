package com.example.client.marketplace;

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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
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
	}

	private static final MarketplaceSessionCache INSTANCE = new MarketplaceSessionCache();

	private final Map<FeedQueryKey, MarketplaceModels.PagedBlueprints> feedPages = createLruMap(MarketplaceConfig.MAX_RAM_FEED_PAGES);
	private final Map<String, MarketplaceModels.PagedCreators> topCreatorsPages = createLruMap(MarketplaceConfig.MAX_RAM_CREATOR_PAGES);
	private final Map<String, CachedCreatorProfile> creatorProfiles = createLruMap(MarketplaceConfig.MAX_RAM_PROFILES);
	private final Map<String, BlueprintJsonCodec.DecodedBlueprintResult> payloadRamCache = createLruMap(MarketplaceConfig.MAX_RAM_PAYLOADS);
	private final Set<String> installedIdsThisSession = ConcurrentHashMap.newKeySet();

	private volatile long feedCacheEpochStartedAtMs = 0L;
	private volatile long topCreatorsEpochStartedAtMs = 0L;
	private volatile long categoriesFetchedAtMs = 0L;
	private final AtomicLong cacheGeneration = new AtomicLong(0L);
	private final AtomicLong followingEpoch = new AtomicLong(0L);
	private volatile LongSupplier clockMillis = System::currentTimeMillis;
	private volatile Path diskCacheDir = null;

	private static final long NOTIFICATION_CACHE_TTL_MS = 60_000L;
	private static final int MAX_LOCAL_READ_BROADCAST_IDS = 100;
	private volatile MarketplaceModels.NotificationFeed cachedNotifications = null;
	private volatile long cachedNotificationsAtMs = 0L;
	private final Set<Long> localReadBroadcastIds = Collections.synchronizedSet(new LinkedHashSet<>());
	private volatile boolean localReadBroadcastsLoaded = false;
	private volatile boolean disclaimerAccepted = false;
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
		if (dir != null && !this.disclaimerLoaded) {
			loadDisclaimerStateFromDisk();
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

	public boolean hasAcceptedMarketplaceDisclaimer() {
		if (!this.disclaimerLoaded && this.diskCacheDir != null) {
			loadDisclaimerStateFromDisk();
		}
		return this.disclaimerAccepted;
	}

	public void acceptMarketplaceDisclaimer() {
		this.disclaimerAccepted = true;
		this.disclaimerLoaded = true;
		saveDisclaimerStateToDisk();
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

	public long getCacheGeneration() {
		return this.cacheGeneration.get();
	}

	public long getFollowingEpoch() {
		return this.followingEpoch.get();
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
	 * Returns a previously cached feed page even if its 1-hour TTL has elapsed (for transient offline fallback).
	 */
	public MarketplaceModels.PagedBlueprints getStaleFeedPage(FeedQueryKey key) {
		if (key == null) return null;
		synchronized (this.feedPages) {
			return this.feedPages.get(key);
		}
	}

	public void putFeedPage(FeedQueryKey key, MarketplaceModels.PagedBlueprints page) {
		putFeedPageIfCurrent(key, page, currentTimeMillis(), -1L, -1L);
	}

	public void putFeedPageIfCurrent(
		FeedQueryKey key,
		MarketplaceModels.PagedBlueprints page,
		long fetchStartedAtMs,
		long expectedGeneration,
		long expectedFollowingEpoch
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
			long now = currentTimeMillis();
			if (this.feedCacheEpochStartedAtMs <= 0L || isExpired(this.feedCacheEpochStartedAtMs, now, MarketplaceConfig.FEED_CACHE_TTL_MS)) {
				this.feedPages.clear();
				this.feedCacheEpochStartedAtMs = resolveEpochTimestamp(fetchStartedAtMs, now, MarketplaceConfig.FEED_CACHE_TTL_MS);
			}
			this.feedPages.put(key, page);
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
						existing.followerCount(), existing.totalDownloads(), updatedBuilds.size(),
						existing.official(), existing.founder(), existing.viewerFollowing(),
						List.copyOf(updatedBuilds),
						syncBundleCountsFromBuilds(existing.bundles(), updatedBuilds)
					), entry.cachedAtMs()));
				}
			}
		}
		// Prepend on page 0 of empty-filter NEWEST and TRENDING caches so the creator sees it immediately
		synchronized (this.feedPages) {
			if (clearFeedPagesIfExpiredLocked(now)) {
				return;
			}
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
					entry.setValue(new MarketplaceModels.PagedBlueprints(
						List.copyOf(list), 0, entry.getValue().limit(), entry.getValue().totalCount() + 1,
						entry.getValue().hasMore()
					));
				}
			}
		}
	}

	/**
	 * Immediately updates metadata (title, description, category, tags) in RAM when the author saves a PATCH edit.
	 */
	public void onOwnBlueprintUpdated(MarketplaceModels.BlueprintSummary updated) {
		if (updated == null) return;
		long now = currentTimeMillis();
		synchronized (this.feedPages) {
			if (!clearFeedPagesIfExpiredLocked(now)) {
				for (Map.Entry<FeedQueryKey, MarketplaceModels.PagedBlueprints> entry : this.feedPages.entrySet()) {
					MarketplaceModels.PagedBlueprints page = entry.getValue();
					List<MarketplaceModels.BlueprintSummary> items = new ArrayList<>(page.items().size());
					boolean changed = false;
					for (MarketplaceModels.BlueprintSummary item : page.items()) {
						if (item.id().equals(updated.id())) {
							items.add(updated);
							changed = true;
						} else {
							items.add(item);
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
		this.payloadRamCache.remove(blueprintId);
		synchronized (this.feedPages) {
			if (!clearFeedPagesIfExpiredLocked(now)) {
				for (Map.Entry<FeedQueryKey, MarketplaceModels.PagedBlueprints> entry : this.feedPages.entrySet()) {
					MarketplaceModels.PagedBlueprints page = entry.getValue();
					List<MarketplaceModels.BlueprintSummary> kept = new ArrayList<>(page.items().size());
					boolean removed = false;
					for (MarketplaceModels.BlueprintSummary item : page.items()) {
						if (item.id().equals(blueprintId)) {
							removed = true;
						} else {
							kept.add(item);
						}
					}
					if (removed) {
						entry.setValue(new MarketplaceModels.PagedBlueprints(
							List.copyOf(kept), page.page(), page.limit(), Math.max(0, page.totalCount() - 1), page.hasMore()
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
						kept.size(), profile.official(), profile.founder(), profile.viewerFollowing(),
						List.copyOf(kept),
						syncBundleCountsFromBuilds(profile.bundles(), kept)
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
				for (Map.Entry<FeedQueryKey, MarketplaceModels.PagedBlueprints> entry : this.feedPages.entrySet()) {
					MarketplaceModels.PagedBlueprints page = entry.getValue();
					List<MarketplaceModels.BlueprintSummary> next = new ArrayList<>(page.items().size());
					int removedCount = 0;
					boolean changed = false;
					for (MarketplaceModels.BlueprintSummary item : page.items()) {
						if (bundleId.equals(item.bundleId())) {
							changed = true;
							if (deleteBuilds) {
								removedIds.add(item.id());
								removedCount++;
							} else {
								next.add(item.withBundle("", ""));
							}
						} else {
							next.add(item);
						}
					}
					if (changed) {
						entry.setValue(new MarketplaceModels.PagedBlueprints(
							List.copyOf(next), page.page(), page.limit(),
							Math.max(0, page.totalCount() - removedCount), page.hasMore()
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
						nextBuilds.size(), profile.official(), profile.founder(), profile.viewerFollowing(),
						List.copyOf(nextBuilds), List.copyOf(nextBundles)
					), entry.cachedAtMs()));
				}
			}
		}

		if (deleteBuilds) {
			for (String id : removedIds) {
				this.payloadRamCache.remove(id);
			}
			synchronized (this.topCreatorsPages) {
				this.topCreatorsPages.clear();
				this.topCreatorsEpochStartedAtMs = 0L;
			}
		}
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

	private void loadDisclaimerStateFromDisk() {
		this.disclaimerLoaded = true;
		Path dir = this.diskCacheDir;
		if (dir == null) return;
		Path file = dir.resolve("disclaimer_ack.json");
		if (!Files.isRegularFile(file)) return;
		try {
			String raw = Files.readString(file, StandardCharsets.UTF_8);
			JsonElement el = JsonParser.parseString(raw);
			if (el.isJsonObject()) {
				JsonObject obj = el.getAsJsonObject();
				int ver = obj.has("acceptedVersion") && !obj.get("acceptedVersion").isJsonNull()
					? obj.get("acceptedVersion").getAsInt() : 0;
				this.disclaimerAccepted = ver >= MarketplaceConfig.DISCLAIMER_VERSION;
			}
		} catch (Exception ignored) {}
	}

	private void saveDisclaimerStateToDisk() {
		Path dir = this.diskCacheDir;
		if (dir == null) return;
		try {
			Files.createDirectories(dir);
			JsonObject obj = new JsonObject();
			obj.addProperty("acceptedVersion", MarketplaceConfig.DISCLAIMER_VERSION);
			obj.addProperty("acceptedAtMs", currentTimeMillis());
			Files.writeString(dir.resolve("disclaimer_ack.json"), obj.toString(), StandardCharsets.UTF_8);
		} catch (Exception ignored) {}
	}

	public void clearAll() {
		this.cacheGeneration.incrementAndGet();
		this.followingEpoch.incrementAndGet();
		synchronized (this.feedPages) {
			this.feedPages.clear();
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
		this.installedIdsThisSession.clear();
		this.categoriesFetchedAtMs = 0L;
		this.cachedNotifications = null;
		this.cachedNotificationsAtMs = 0L;
		this.localReadBroadcastIds.clear();
		this.localReadBroadcastsLoaded = false;
		this.disclaimerAccepted = false;
		this.disclaimerLoaded = false;
	}

	private static String sanitizeFileKey(String id) {
		return id.replaceAll("[^a-zA-Z0-9._-]", "_");
	}
}
