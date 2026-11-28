package com.example.client.marketplace;

import com.example.blueprint.StructureBlueprint;
import com.example.marketplace.BlueprintJsonCodec;
import com.example.marketplace.MarketplaceConfig;
import com.example.marketplace.MarketplaceModels;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Bounded per-game-session RAM cache + disk cache + real-time optimistic patcher for SBM.
 *
 * <p>Global feeds ({@code Trending}, {@code Newest}, {@code Most Downloaded}, {@code Top Creators}, etc.)
 * are fetched once per Minecraft launch so re-opening SBM is instantaneous, while write mutations
 * ({@code publish}, {@code patch}, {@code delete}, {@code edit profile}, {@code follow}, {@code install})
 * patch RAM state immediately in real time without waiting for a restart.
 */
public final class MarketplaceSessionCache {

	public record FeedQueryKey(
		MarketplaceModels.FeedTab tab,
		String categorySlug,
		String searchQuery,
		String authorUuid,
		int page,
		int limit
	) {
		public FeedQueryKey {
			categorySlug = categorySlug != null ? categorySlug.trim().toLowerCase(Locale.ROOT) : "";
			searchQuery = searchQuery != null ? searchQuery.trim().toLowerCase(Locale.ROOT) : "";
			authorUuid = authorUuid != null ? authorUuid.trim().toLowerCase(Locale.ROOT) : "";
		}
	}

	private static final MarketplaceSessionCache INSTANCE = new MarketplaceSessionCache();

	private final Map<FeedQueryKey, MarketplaceModels.PagedBlueprints> feedPages = createLruMap(MarketplaceConfig.MAX_RAM_FEED_PAGES);
	private final Map<String, MarketplaceModels.PagedCreators> topCreatorsPages = createLruMap(MarketplaceConfig.MAX_RAM_CREATOR_PAGES);
	private final Map<String, MarketplaceModels.CreatorProfile> creatorProfiles = createLruMap(MarketplaceConfig.MAX_RAM_PROFILES);
	private final Map<String, StructureBlueprint> payloadRamCache = createLruMap(MarketplaceConfig.MAX_RAM_PAYLOADS);
	private final Set<String> installedIdsThisSession = ConcurrentHashMap.newKeySet();

	private volatile boolean categoriesFetchedThisSession = false;
	private volatile Path diskCacheDir = null;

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
	}

	public Path getDiskCacheDir() {
		return this.diskCacheDir;
	}

	public boolean isCategoriesFetchedThisSession() {
		return this.categoriesFetchedThisSession;
	}

	public void markCategoriesFetched() {
		this.categoriesFetchedThisSession = true;
	}

	public MarketplaceModels.PagedBlueprints getFeedPage(FeedQueryKey key) {
		return this.feedPages.get(key);
	}

	public void putFeedPage(FeedQueryKey key, MarketplaceModels.PagedBlueprints page) {
		if (key != null && page != null) {
			this.feedPages.put(key, page);
		}
	}

	public MarketplaceModels.PagedCreators getTopCreatorsPage(int page, int limit) {
		return this.topCreatorsPages.get(page + ":" + limit);
	}

	public void putTopCreatorsPage(int page, int limit, MarketplaceModels.PagedCreators data) {
		if (data != null) {
			this.topCreatorsPages.put(page + ":" + limit, data);
		}
	}

	public MarketplaceModels.CreatorProfile getCreatorProfile(String uuid) {
		if (uuid == null || uuid.isBlank()) return null;
		return this.creatorProfiles.get(uuid.trim().toLowerCase(Locale.ROOT));
	}

	public void putCreatorProfile(MarketplaceModels.CreatorProfile profile) {
		if (profile != null && profile.uuid() != null && !profile.uuid().isBlank()) {
			this.creatorProfiles.put(profile.uuid().trim().toLowerCase(Locale.ROOT), profile);
		}
	}

	public boolean hasInstalledThisSession(String blueprintId) {
		return blueprintId != null && this.installedIdsThisSession.contains(blueprintId);
	}

	/**
	 * Reads a blueprint payload from the small RAM LRU cache, or falls back to the disk cache if present.
	 */
	public StructureBlueprint getCachedPayload(String blueprintId, MarketplaceModels.BlueprintSummary summaryHint) {
		if (blueprintId == null || blueprintId.isBlank()) {
			return null;
		}
		StructureBlueprint ram = this.payloadRamCache.get(blueprintId);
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
					StructureBlueprint loaded = BlueprintJsonCodec.decodeBlueprint(obj, blueprintId, title, desc);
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
		if (blueprintId == null || blueprintId.isBlank()) {
			return;
		}
		if (decoded != null) {
			this.payloadRamCache.put(blueprintId, decoded);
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
		if (summary.authorUuid() != null && !summary.authorUuid().isBlank()) {
			String key = summary.authorUuid().trim().toLowerCase(Locale.ROOT);
			MarketplaceModels.CreatorProfile existing = this.creatorProfiles.get(key);
			if (existing != null) {
				List<MarketplaceModels.BlueprintSummary> updatedBuilds = new ArrayList<>();
				updatedBuilds.add(summary);
				for (MarketplaceModels.BlueprintSummary b : existing.builds()) {
					if (!b.id().equals(summary.id())) {
						updatedBuilds.add(b);
					}
				}
				this.creatorProfiles.put(key, new MarketplaceModels.CreatorProfile(
					existing.uuid(), existing.username(), existing.bio(), existing.bioHiddenPendingReview(),
					existing.socialHandles(), existing.pinnedBlueprintIds(),
					existing.followerCount(), existing.totalDownloads(), updatedBuilds.size(),
					existing.official(), existing.founder(), existing.viewerFollowing(), List.copyOf(updatedBuilds)
				));
			}
		}
		// Prepend on page 0 of empty-filter NEWEST and TRENDING caches so the creator sees it immediately
		synchronized (this.feedPages) {
			for (Map.Entry<FeedQueryKey, MarketplaceModels.PagedBlueprints> entry : this.feedPages.entrySet()) {
				FeedQueryKey fk = entry.getKey();
				if (fk.page() == 0 && fk.searchQuery().isEmpty()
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
		synchronized (this.feedPages) {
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
		if (updated.authorUuid() != null) {
			String key = updated.authorUuid().trim().toLowerCase(Locale.ROOT);
			MarketplaceModels.CreatorProfile profile = this.creatorProfiles.get(key);
			if (profile != null) {
				List<MarketplaceModels.BlueprintSummary> items = new ArrayList<>(profile.builds().size());
				for (MarketplaceModels.BlueprintSummary item : profile.builds()) {
					items.add(item.id().equals(updated.id()) ? updated : item);
				}
				this.creatorProfiles.put(key, new MarketplaceModels.CreatorProfile(
					profile.uuid(), profile.username(), profile.bio(), profile.bioHiddenPendingReview(),
					profile.socialHandles(), profile.pinnedBlueprintIds(),
					profile.followerCount(), profile.totalDownloads(), profile.blueprintCount(),
					profile.official(), profile.founder(), profile.viewerFollowing(), List.copyOf(items)
				));
			}
		}
	}

	/**
	 * Immediately removes a deleted blueprint from cached feeds, creator builds, and pinned Top 3 IDs.
	 */
	public void onOwnBlueprintDeleted(String blueprintId, String authorUuid) {
		if (blueprintId == null || blueprintId.isBlank()) return;
		this.payloadRamCache.remove(blueprintId);
		synchronized (this.feedPages) {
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
		if (authorUuid != null && !authorUuid.isBlank()) {
			String key = authorUuid.trim().toLowerCase(Locale.ROOT);
			MarketplaceModels.CreatorProfile profile = this.creatorProfiles.get(key);
			if (profile != null) {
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
				this.creatorProfiles.put(key, new MarketplaceModels.CreatorProfile(
					profile.uuid(), profile.username(), profile.bio(), profile.bioHiddenPendingReview(),
					profile.socialHandles(), List.copyOf(newPins),
					profile.followerCount(), Math.max(0, profile.totalDownloads() - lostDownloads),
					kept.size(), profile.official(), profile.founder(), profile.viewerFollowing(), List.copyOf(kept)
				));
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
		String key = creatorUuid.trim().toLowerCase(Locale.ROOT);
		MarketplaceModels.CreatorProfile profile = this.creatorProfiles.get(key);
		if (profile != null) {
			int nextCount = authoritativeFollowerCount >= 0 ? authoritativeFollowerCount
				: Math.max(0, profile.followerCount() + (nowFollowing && !profile.viewerFollowing() ? 1 : (!nowFollowing && profile.viewerFollowing() ? -1 : 0)));
			this.creatorProfiles.put(key, new MarketplaceModels.CreatorProfile(
				profile.uuid(), profile.username(), profile.bio(), profile.bioHiddenPendingReview(),
				profile.socialHandles(), profile.pinnedBlueprintIds(),
				nextCount, profile.totalDownloads(), profile.blueprintCount(),
				profile.official(), profile.founder(), nowFollowing, profile.builds()
			));
		}
		// Invalidate cached FOLLOWING feed pages so toggling Follow reflects immediately there too
		synchronized (this.feedPages) {
			this.feedPages.keySet().removeIf(k -> k.tab() == MarketplaceModels.FeedTab.FOLLOWING);
		}
	}

	/**
	 * Immediately updates the displayed download badge count when the player installs a blueprint.
	 */
	public void onBlueprintInstalled(String blueprintId, int authoritativeDownloads) {
		if (blueprintId == null || blueprintId.isBlank()) return;
		this.installedIdsThisSession.add(blueprintId);
		synchronized (this.feedPages) {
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

	private static MarketplaceModels.BlueprintSummary withDownloads(MarketplaceModels.BlueprintSummary b, int downloads) {
		return new MarketplaceModels.BlueprintSummary(
			b.id(), b.title(), b.description(), b.categorySlug(), b.tagSlugs(),
			b.width(), b.height(), b.length(), b.totalBlocks(), b.paletteSummary(),
			downloads, b.mcVersion(), b.featured(), b.authorUuid(), b.authorName(),
			b.authorOfficial(), b.authorFounder(), b.createdAt(), b.localFilePath()
		);
	}

	public void clearAll() {
		this.feedPages.clear();
		this.topCreatorsPages.clear();
		this.creatorProfiles.clear();
		this.payloadRamCache.clear();
		this.installedIdsThisSession.clear();
		this.categoriesFetchedThisSession = false;
	}

	private static String sanitizeFileKey(String id) {
		return id.replaceAll("[^a-zA-Z0-9._-]", "_");
	}
}
