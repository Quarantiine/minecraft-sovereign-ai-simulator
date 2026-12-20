package com.example.client.marketplace;

import com.example.blueprint.StructureBlueprint;
import com.example.marketplace.BlueprintJsonCodec;
import com.example.marketplace.MarketplaceCategory;
import com.example.marketplace.MarketplaceCategoryRegistry;
import com.example.marketplace.MarketplaceConfig;
import com.example.marketplace.MarketplaceModCompat;
import com.example.marketplace.MarketplaceModels;
import com.example.marketplace.MarketplaceSocialPlatform;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Strictly on-demand asynchronous HTTP client for Blueprint Marketplace (SBM).
 *
 * <p>CurseForge / Modrinth Compliance Guarantees:
 * <ul>
 *   <li>Lazy-initialized strictly when the player opens Marketplace UI; ZERO network traffic on game startup.</li>
 *   <li>Runs exclusively on daemon background threads to guarantee zero render-thread stuttering.</li>
 *   <li>Gracefully operates in Offline/Local mode while {@link MarketplaceConfig#isPlaceholderUrl()} is true
 *       or when internet connectivity is unavailable.</li>
 * </ul>
 */
public final class MarketplaceApiClient {

	private static volatile MarketplaceApiClient instance = null;

	private final HttpClient http;
	private final ExecutorService executor;
	private final MarketplaceSessionCache cache = MarketplaceSessionCache.getInstance();
	private final MarketplaceAuthManager auth = MarketplaceAuthManager.getInstance();
	private final Set<String> disclaimerSyncInFlight = ConcurrentHashMap.newKeySet();
	private volatile boolean disclaimerEndpointMissingThisLaunch = false;

	private MarketplaceApiClient() {
		this.executor = Executors.newFixedThreadPool(4, r -> {
			Thread t = new Thread(r, "SBM-Marketplace-Worker");
			t.setDaemon(true);
			return t;
		});
		// IMPORTANT: Do NOT pass this.executor into HttpClient.newBuilder().executor(...).
		// Blocking calls inside this.executor (http.send) would starve HttpClient's own
		// connect/TLS/response callbacks and deadlock into HTTP connect timeouts.
		this.http = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(MarketplaceConfig.HTTP_TIMEOUT_SECONDS))
			.followRedirects(HttpClient.Redirect.NEVER)
			.build();
	}

	/**
	 * Lazy singleton accessor—must NEVER be called during mod initialization.
	 */
	public static MarketplaceApiClient getInstance() {
		MarketplaceApiClient ref = instance;
		if (ref == null) {
			synchronized (MarketplaceApiClient.class) {
				ref = instance;
				if (ref == null) {
					ref = new MarketplaceApiClient();
					instance = ref;
				}
			}
		}
		return ref;
	}

	public record FeedFetchResult(
		MarketplaceModels.PagedBlueprints data,
		boolean offlineFallback,
		String statusMessage
	) {}

	public record CreatorsFetchResult(
		MarketplaceModels.PagedCreators data,
		boolean offlineFallback,
		String statusMessage
	) {}

	public record NotificationFetchResult(
		MarketplaceModels.NotificationFeed feed,
		String statusMessage
	) {}

	public static final class ApiStatusException extends IOException {
		private final int statusCode;

		public ApiStatusException(int statusCode, String message) {
			super(message);
			this.statusCode = statusCode;
		}

		public int getStatusCode() {
			return this.statusCode;
		}
	}

	public CompletableFuture<Void> syncCategoriesOnceIfNeeded() {
		if (this.cache.isCategoriesFetchedThisSession() || MarketplaceConfig.isPlaceholderUrl()) {
			this.cache.markCategoriesFetched();
			return CompletableFuture.completedFuture(null);
		}
		final long expectedGeneration = this.cache.getCacheGeneration();
		return CompletableFuture.runAsync(() -> {
			try {
				String body = getWithRetry(MarketplaceConfig.getApiBaseUrl() + "/api/v1/categories", null);
				JsonObject root = JsonParser.parseString(body).getAsJsonObject();
				JsonArray arr = root.has("categories") ? root.getAsJsonArray("categories") : null;
				if (arr != null) {
					List<MarketplaceCategory> list = new ArrayList<>();
					for (JsonElement elem : arr) {
						if (!elem.isJsonObject()) continue;
						JsonObject o = elem.getAsJsonObject();
						list.add(new MarketplaceCategory(
							str(o, "slug", ""),
							str(o, "displayName", str(o, "display_name", "")),
							str(o, "groupName", str(o, "group_name", "General")),
							o.has("sortOrder") ? o.get("sortOrder").getAsInt() : (o.has("sort_order") ? o.get("sort_order").getAsInt() : 100),
							!o.has("is_active") || o.get("is_active").getAsBoolean()
						));
					}
					MarketplaceCategoryRegistry.getInstance().setRemoteCategories(list);
				}
				this.cache.markCategoriesFetchedIfGeneration(expectedGeneration);
			} catch (Exception ignored) {
				// Keep bundled offline taxonomy gracefully on error
			}
		}, this.executor);
	}

	public CompletableFuture<FeedFetchResult> fetchBlueprints(
		MarketplaceModels.FeedTab tab,
		String categorySlug,
		String searchQuery,
		String authorUuid,
		int page,
		int limit
	) {
		return fetchBlueprints(tab, MarketplaceModels.ModdedFilter.ALL, categorySlug, searchQuery, authorUuid, page, limit);
	}

	public CompletableFuture<FeedFetchResult> fetchBlueprints(
		MarketplaceModels.FeedTab tab,
		MarketplaceModels.ModdedFilter moddedFilter,
		String categorySlug,
		String searchQuery,
		String authorUuid,
		int page,
		int limit
	) {
		MarketplaceModels.ModdedFilter effectiveModded = moddedFilter != null ? moddedFilter : MarketplaceModels.ModdedFilter.ALL;
		MarketplaceSessionCache.FeedQueryKey key = new MarketplaceSessionCache.FeedQueryKey(
			tab, effectiveModded, categorySlug, searchQuery, authorUuid, page, limit
		);
		MarketplaceModels.PagedBlueprints cached = this.cache.getFeedPage(key);
		if (cached != null) {
			return CompletableFuture.completedFuture(new FeedFetchResult(cached, false, ""));
		}
		if (MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.completedFuture(new FeedFetchResult(
				MarketplaceModels.PagedBlueprints.empty(page, limit),
				true,
				"Vercel Base URL not configured yet (Offline / Local Mode)"
			));
		}
		final long expectedGeneration = this.cache.getCacheGeneration();
		final long expectedFollowingEpoch = this.cache.getFollowingEpoch();
		final long expectedOwnMutationSeq = this.cache.getOwnMutationSeq();
		final long fetchStartedAtMs = this.cache.currentTimeMillis();
		return CompletableFuture.supplyAsync(() -> {
			try {
				StringBuilder url = new StringBuilder(MarketplaceConfig.getApiBaseUrl())
					.append("/api/v1/blueprints?tab=").append(enc(tab.getApiParam()))
					.append("&mcVersion=").append(enc(MarketplaceConfig.MC_VERSION))
					.append("&page=").append(page)
					.append("&limit=").append(limit);
				if (effectiveModded != MarketplaceModels.ModdedFilter.ALL) {
					url.append("&modded=").append(enc(effectiveModded.getApiParam()));
				}
				if (categorySlug != null && !categorySlug.isBlank()) {
					url.append("&category=").append(enc(categorySlug));
				}
				if (searchQuery != null && !searchQuery.isBlank()) {
					url.append("&search=").append(enc(searchQuery));
				}
				if (authorUuid != null && !authorUuid.isBlank()) {
					url.append("&authorUuid=").append(enc(authorUuid));
				}
				long cacheBustSeq = this.cache.getActiveEdgeCacheBustSeq();
				if (cacheBustSeq > 0L && tab != MarketplaceModels.FeedTab.FOLLOWING) {
					url.append("&_r=").append(cacheBustSeq);
				}

				String bearer = null;
				if (tab == MarketplaceModels.FeedTab.FOLLOWING) {
					try {
						bearer = this.auth.ensureSessionToken(this.http, MarketplaceConfig.getApiBaseUrl());
					} catch (MarketplaceAuthManager.OfflineAccountException ex) {
						return new FeedFetchResult(MarketplaceModels.PagedBlueprints.empty(page, limit), false, ex.getMessage());
					}
				}

				String raw = getWithRetry(url.toString(), bearer);
				JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
				MarketplaceModels.PagedBlueprints paged = parsePagedBlueprints(root, page, limit);
				this.cache.putFeedPageIfCurrent(key, paged, fetchStartedAtMs, expectedGeneration, expectedFollowingEpoch, expectedOwnMutationSeq);
				return new FeedFetchResult(paged, false, "");
			} catch (Exception e) {
				MarketplaceModels.PagedBlueprints stale = isTransientFetchFailure(e) ? this.cache.getStaleFeedPage(key) : null;
				return new FeedFetchResult(
					stale != null ? stale : MarketplaceModels.PagedBlueprints.empty(page, limit),
					true,
					formatFetchErrorMessage(e)
				);
			}
		}, this.executor);
	}

	public CompletableFuture<StructureBlueprint> fetchBlueprintPayload(MarketplaceModels.BlueprintSummary summary) {
		return fetchBlueprintPayloadWithReport(summary).thenApply(BlueprintJsonCodec.DecodedBlueprintResult::blueprint);
	}

	public CompletableFuture<BlueprintJsonCodec.DecodedBlueprintResult> fetchBlueprintPayloadWithReport(MarketplaceModels.BlueprintSummary summary) {
		if (summary == null) {
			return CompletableFuture.failedFuture(new IllegalArgumentException("Summary cannot be null"));
		}
		BlueprintJsonCodec.DecodedBlueprintResult cached = this.cache.getCachedPayloadResult(summary.id(), summary);
		if (cached != null) {
			return CompletableFuture.completedFuture(cached);
		}
		if (MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.failedFuture(new IOException("Vercel Base URL placeholder not configured"));
		}
		return CompletableFuture.supplyAsync(() -> {
			try {
				String url = MarketplaceConfig.getApiBaseUrl() + "/api/v1/blueprints/" + enc(summary.id());
				String raw = getWithRetry(url, resolveOptionalBearer(false));
				JsonObject obj = JsonParser.parseString(raw).getAsJsonObject();
				JsonObject payloadObj = obj.has("payload") && obj.get("payload").isJsonObject()
					? obj.getAsJsonObject("payload")
					: obj;
				BlueprintJsonCodec.DecodedBlueprintResult decoded = BlueprintJsonCodec.decodeBlueprintWithReport(
					payloadObj, summary.id(), summary.title(), summary.description()
				);
				this.cache.putCachedPayloadResult(summary.id(), payloadObj, decoded);
				return decoded;
			} catch (Exception e) {
				throw new RuntimeException(formatFetchErrorMessage(e), e);
			}
		}, this.executor);
	}

	public CompletableFuture<Void> recordInstall(String blueprintId) {
		if (blueprintId == null || blueprintId.isBlank()) {
			return CompletableFuture.completedFuture(null);
		}
		if (this.cache.hasInstalledThisSession(blueprintId)) {
			return CompletableFuture.completedFuture(null);
		}
		if (MarketplaceConfig.isPlaceholderUrl()) {
			this.cache.onBlueprintInstalled(blueprintId, -1);
			return CompletableFuture.completedFuture(null);
		}
		return CompletableFuture.runAsync(() -> {
			try {
				String url = MarketplaceConfig.getApiBaseUrl() + "/api/v1/blueprints/" + enc(blueprintId) + "/install";
				String raw = postJsonWithOptionalBearer(url, "{}", resolveOptionalBearer(false));
				int count = -1;
				if (raw != null && !raw.isBlank()) {
					JsonObject res = JsonParser.parseString(raw).getAsJsonObject();
					if (res.has("downloads")) count = res.get("downloads").getAsInt();
				}
				this.cache.onBlueprintInstalled(blueprintId, count);
			} catch (Exception ignored) {
				this.cache.onBlueprintInstalled(blueprintId, -1);
			}
		}, this.executor);
	}

	public CompletableFuture<CreatorsFetchResult> fetchTopCreators(int page, int limit) {
		return fetchTopCreators(page, limit, "");
	}

	public CompletableFuture<CreatorsFetchResult> fetchTopCreators(int page, int limit, String searchQuery) {
		String q = searchQuery != null ? searchQuery.trim() : "";
		MarketplaceModels.PagedCreators cached = this.cache.getTopCreatorsPage(page, limit, q);
		if (cached != null) {
			return CompletableFuture.completedFuture(new CreatorsFetchResult(cached, false, ""));
		}
		if (MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.completedFuture(new CreatorsFetchResult(
				MarketplaceModels.PagedCreators.empty(page, limit),
				true,
				"Vercel Base URL not configured yet (Offline Mode)"
			));
		}
		final long expectedGeneration = this.cache.getCacheGeneration();
		final long fetchStartedAtMs = this.cache.currentTimeMillis();
		return CompletableFuture.supplyAsync(() -> {
			try {
				StringBuilder url = new StringBuilder(MarketplaceConfig.getApiBaseUrl())
					.append("/api/v1/creators/top?page=").append(page)
					.append("&limit=").append(limit);
				if (!q.isEmpty()) {
					url.append("&search=").append(enc(q));
				}
				long cacheBustSeq = this.cache.getActiveEdgeCacheBustSeq();
				if (cacheBustSeq > 0L) {
					url.append("&_r=").append(cacheBustSeq);
				}
				String raw = getWithRetry(url.toString(), null);
				JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
				MarketplaceModels.PagedCreators paged = parsePagedCreators(root, page, limit);
				this.cache.putTopCreatorsPageIfCurrent(page, limit, q, paged, fetchStartedAtMs, expectedGeneration);
				return new CreatorsFetchResult(paged, false, "");
			} catch (Exception e) {
				MarketplaceModels.PagedCreators stale = isTransientFetchFailure(e) ? this.cache.getStaleTopCreatorsPage(page, limit, q) : null;
				return new CreatorsFetchResult(
					stale != null ? stale : MarketplaceModels.PagedCreators.empty(page, limit),
					true,
					formatFetchErrorMessage(e)
				);
			}
		}, this.executor);
	}

	public CompletableFuture<MarketplaceModels.CreatorProfile> fetchCreatorProfile(String uuid) {
		if (uuid == null || uuid.isBlank()) {
			return CompletableFuture.failedFuture(new IllegalArgumentException("Creator UUID required"));
		}
		MarketplaceModels.CreatorProfile cached = this.cache.getCreatorProfile(uuid);
		if (cached != null) {
			return CompletableFuture.completedFuture(cached);
		}
		if (MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.completedFuture(buildEmptyLocalProfile(uuid, this.auth.getCurrentUsername()));
		}
		final long expectedGeneration = this.cache.getCacheGeneration();
		final long fetchStartedAtMs = this.cache.currentTimeMillis();
		return CompletableFuture.supplyAsync(() -> {
			try {
				StringBuilder url = new StringBuilder(MarketplaceConfig.getApiBaseUrl())
					.append("/api/v1/creators/").append(enc(uuid));
				boolean ownProfile = this.auth.isOwnProfileUuid(uuid);
				long cacheBustSeq = this.cache.getActiveEdgeCacheBustSeq();
				if (cacheBustSeq > 0L && !ownProfile) {
					url.append("?_r=").append(cacheBustSeq);
				}
				String raw = getWithRetry(url.toString(), resolveOptionalBearer(ownProfile));
				JsonObject obj = JsonParser.parseString(raw).getAsJsonObject();
				MarketplaceModels.CreatorProfile profile = parseCreatorProfile(obj);
				this.cache.putCreatorProfileIfCurrent(profile, fetchStartedAtMs, expectedGeneration);
				return profile;
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	public CompletableFuture<MarketplaceModels.BlueprintSummary> publishBlueprint(
		StructureBlueprint blueprint,
		String title,
		String description,
		String categorySlug,
		List<String> tagSlugs
	) {
		return publishBlueprint(blueprint, title, description, categorySlug, tagSlugs, null);
	}

	public CompletableFuture<MarketplaceModels.BlueprintSummary> publishBlueprint(
		StructureBlueprint blueprint,
		String title,
		String description,
		String categorySlug,
		List<String> tagSlugs,
		String bundleId
	) {
		if (MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.failedFuture(new IllegalStateException(
				"Cannot publish yet: set MarketplaceConfig.DEFAULT_API_BASE_URL (or -Dsbm.apiUrl) to your live Vercel URL."
			));
		}
		return CompletableFuture.supplyAsync(() -> {
			try {
				JsonObject body = new JsonObject();
				body.addProperty("title", title.trim());
				body.addProperty("description", description != null ? description.trim() : "");
				body.addProperty("categorySlug", categorySlug);
				JsonArray tagsArr = new JsonArray();
				if (tagSlugs != null) {
					for (String t : tagSlugs) {
						tagsArr.add(t);
					}
				}
				body.add("tagSlugs", tagsArr);
				if (bundleId != null && !bundleId.isBlank()) {
					body.addProperty("bundleId", bundleId.trim());
				}
				var box = blueprint.getBoundingBox();
				body.addProperty("width", Math.max(1, box.getBlockCountX()));
				body.addProperty("height", Math.max(1, box.getBlockCountY()));
				body.addProperty("length", Math.max(1, box.getBlockCountZ()));
				body.addProperty("totalBlocks", blueprint.getBlockCount());
				body.addProperty("mcVersion", MarketplaceConfig.MC_VERSION);
				body.addProperty("mcCompatTier", MarketplaceConfig.MC_COMPAT_TIER);
				String publishedHash = BlueprintJsonCodec.computeContentHashSafe(blueprint);
				body.addProperty("contentHash", publishedHash);

				JsonArray palSumArr = new JsonArray();
				for (MarketplaceModels.PaletteEntry entry : BlueprintJsonCodec.computePaletteSummary(blueprint, 5)) {
					JsonObject po = new JsonObject();
					po.addProperty("id", entry.blockId());
					po.addProperty("count", entry.count());
					palSumArr.add(po);
				}
				body.add("paletteSummary", palSumArr);

				BlueprintJsonCodec.PublishValidationResult modScan = BlueprintJsonCodec.validateForPublish(blueprint);
				body.addProperty("isModded", modScan.hasModdedBlocks());
				body.addProperty("moddedBlockCount", modScan.moddedBlockCount());
				JsonArray reqModsArr = new JsonArray();
				for (MarketplaceModels.RequiredMod rm : modScan.requiredMods()) {
					JsonObject rmo = new JsonObject();
					rmo.addProperty("modId", rm.modId());
					rmo.addProperty("displayName", rm.displayName());
					reqModsArr.add(rmo);
				}
				body.add("requiredMods", reqModsArr);

				JsonObject payloadObj = BlueprintJsonCodec.encodePayloadObject(blueprint);
				body.add("payload", payloadObj);

				String raw = sendAuthorized("POST", MarketplaceConfig.getApiBaseUrl() + "/api/v1/blueprints/publish", BlueprintJsonCodec.COMPACT_GSON.toJson(body));
				JsonObject resObj = JsonParser.parseString(raw).getAsJsonObject();
				JsonObject itemObj = resObj.has("blueprint") && resObj.get("blueprint").isJsonObject()
					? resObj.getAsJsonObject("blueprint") : resObj;
				MarketplaceModels.BlueprintSummary created = parseBlueprintSummary(itemObj);
				if (created.contentHash().isBlank() && !publishedHash.isBlank()) {
					created = created.withContentHash(publishedHash);
				}
				BlueprintJsonCodec.DecodedBlueprintResult fullRes = new BlueprintJsonCodec.DecodedBlueprintResult(
					blueprint, blueprint.getBlockCount(), 0, List.of(), List.of(), Map.of(), List.of()
				);
				this.cache.putCachedPayloadResult(created.id(), payloadObj, fullRes);
				this.cache.onOwnBlueprintPublished(created);
				return created;
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	public CompletableFuture<MarketplaceModels.BlueprintSummary> updateBlueprintMetadata(
		String blueprintId,
		String title,
		String description,
		String categorySlug,
		List<String> tagSlugs
	) {
		return updateBlueprintMetadata(blueprintId, title, description, categorySlug, tagSlugs, null, false);
	}

	public CompletableFuture<MarketplaceModels.BlueprintSummary> updateBlueprintMetadata(
		String blueprintId,
		String title,
		String description,
		String categorySlug,
		List<String> tagSlugs,
		String bundleId,
		boolean updateBundle
	) {
		return CompletableFuture.supplyAsync(() -> {
			try {
				JsonObject body = new JsonObject();
				body.addProperty("title", title.trim());
				body.addProperty("description", description != null ? description.trim() : "");
				body.addProperty("categorySlug", categorySlug);
				JsonArray tagsArr = new JsonArray();
				if (tagSlugs != null) {
					for (String t : tagSlugs) {
						tagsArr.add(t);
					}
				}
				body.add("tagSlugs", tagsArr);
				if (updateBundle) {
					if (bundleId != null && !bundleId.isBlank()) {
						body.addProperty("bundleId", bundleId.trim());
					} else {
						body.add("bundleId", JsonNull.INSTANCE);
					}
				}
				String url = MarketplaceConfig.getApiBaseUrl() + "/api/v1/blueprints/" + enc(blueprintId);
				String raw = sendAuthorized("PATCH", url, BlueprintJsonCodec.COMPACT_GSON.toJson(body));
				JsonObject resObj = JsonParser.parseString(raw).getAsJsonObject();
				JsonObject itemObj = resObj.has("blueprint") && resObj.get("blueprint").isJsonObject()
					? resObj.getAsJsonObject("blueprint") : resObj;
				MarketplaceModels.BlueprintSummary updated = parseBlueprintSummary(itemObj);
				this.cache.onOwnBlueprintUpdated(updated);
				return updated;
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	public CompletableFuture<MarketplaceModels.BlueprintSummary> setBlueprintArchived(
		String blueprintId,
		String authorUuid,
		boolean archived
	) {
		if (MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.failedFuture(new IllegalStateException("Offline / Placeholder API mode"));
		}
		return CompletableFuture.supplyAsync(() -> {
			try {
				JsonObject body = new JsonObject();
				body.addProperty("archived", archived);
				String url = MarketplaceConfig.getApiBaseUrl() + "/api/v1/blueprints/" + enc(blueprintId);
				String raw = sendAuthorized("PATCH", url, BlueprintJsonCodec.COMPACT_GSON.toJson(body));
				JsonObject resObj = JsonParser.parseString(raw).getAsJsonObject();
				JsonObject itemObj = resObj.has("blueprint") && resObj.get("blueprint").isJsonObject()
					? resObj.getAsJsonObject("blueprint") : resObj;
				MarketplaceModels.BlueprintSummary updated = parseBlueprintSummary(itemObj);
				this.cache.onOwnBlueprintArchivedUpdated(blueprintId, resolveAuthorUuidForCache(authorUuid), updated);
				return updated;
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	public CompletableFuture<MarketplaceModels.CreatorBundle> createBundle(String authorUuid, String name) {
		String validationError = MarketplaceConfig.validateBundleName(name);
		if (validationError != null) {
			return CompletableFuture.failedFuture(new IllegalArgumentException(validationError));
		}
		if (MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.failedFuture(new IllegalStateException("Offline / Placeholder API mode"));
		}
		String cleanName = MarketplaceConfig.normalizeBundleName(name);
		return CompletableFuture.supplyAsync(() -> {
			try {
				JsonObject body = new JsonObject();
				body.addProperty("name", cleanName);
				String url = MarketplaceConfig.getApiBaseUrl() + "/api/v1/creators/me/bundles";
				String raw = sendAuthorized("POST", url, BlueprintJsonCodec.COMPACT_GSON.toJson(body));
				JsonObject resObj = JsonParser.parseString(raw).getAsJsonObject();
				JsonObject bObj = resObj.has("bundle") && resObj.get("bundle").isJsonObject()
					? resObj.getAsJsonObject("bundle") : resObj;
				MarketplaceModels.CreatorBundle created = parseCreatorBundle(bObj);
				String resolvedUuid = resolveAuthorUuidForCache(authorUuid);
				this.cache.onOwnBundleCreated(resolvedUuid, created);
				return created;
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	public CompletableFuture<MarketplaceModels.CreatorBundle> renameBundle(String authorUuid, String bundleId, String newName) {
		if (bundleId == null || bundleId.isBlank()) {
			return CompletableFuture.failedFuture(new IllegalArgumentException("Folder ID is required."));
		}
		String validationError = MarketplaceConfig.validateBundleName(newName);
		if (validationError != null) {
			return CompletableFuture.failedFuture(new IllegalArgumentException(validationError));
		}
		if (MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.failedFuture(new IllegalStateException("Offline / Placeholder API mode"));
		}
		String cleanId = bundleId.trim();
		String cleanName = MarketplaceConfig.normalizeBundleName(newName);
		return CompletableFuture.supplyAsync(() -> {
			try {
				JsonObject body = new JsonObject();
				body.addProperty("name", cleanName);
				String url = MarketplaceConfig.getApiBaseUrl() + "/api/v1/creators/me/bundles/" + enc(cleanId);
				String raw = sendAuthorized("PATCH", url, BlueprintJsonCodec.COMPACT_GSON.toJson(body));
				JsonObject resObj = JsonParser.parseString(raw).getAsJsonObject();
				JsonObject bObj = resObj.has("bundle") && resObj.get("bundle").isJsonObject()
					? resObj.getAsJsonObject("bundle") : resObj;
				MarketplaceModels.CreatorBundle updated = parseCreatorBundle(bObj);
				String resolvedUuid = resolveAuthorUuidForCache(authorUuid);
				this.cache.onOwnBundleRenamed(resolvedUuid, cleanId, updated.name());
				return updated;
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	public CompletableFuture<Void> deleteBundle(
		String bundleId,
		String authorUuid,
		MarketplaceModels.BundleDeleteMode mode,
		String confirmText
	) {
		if (bundleId == null || bundleId.isBlank()) {
			return CompletableFuture.failedFuture(new IllegalArgumentException("Folder ID is required."));
		}
		MarketplaceModels.BundleDeleteMode resolvedMode = mode != null ? mode : MarketplaceModels.BundleDeleteMode.UNGROUP;
		if (resolvedMode == MarketplaceModels.BundleDeleteMode.DELETE_BLUEPRINTS
			&& (confirmText == null || confirmText.isBlank())) {
			return CompletableFuture.failedFuture(new IllegalArgumentException("Confirmation text is required."));
		}
		if (MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.failedFuture(new IllegalStateException("Offline / Placeholder API mode"));
		}
		String cleanId = bundleId.trim();
		return CompletableFuture.runAsync(() -> {
			try {
				JsonObject body = new JsonObject();
				body.addProperty("mode", resolvedMode.getApiValue());
				if (resolvedMode == MarketplaceModels.BundleDeleteMode.DELETE_BLUEPRINTS) {
					body.addProperty("confirmText", confirmText.trim().replaceAll("\\s+", " "));
				}
				String url = MarketplaceConfig.getApiBaseUrl() + "/api/v1/creators/me/bundles/" + enc(cleanId);
				sendAuthorized("DELETE", url, BlueprintJsonCodec.COMPACT_GSON.toJson(body));
				String resolvedUuid = resolveAuthorUuidForCache(authorUuid);
				this.cache.onOwnBundleDeleted(cleanId, resolvedUuid, resolvedMode);
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	private String resolveAuthorUuidForCache(String authorUuid) {
		if (authorUuid != null && !authorUuid.isBlank()) {
			return authorUuid.trim();
		}
		UUID current = this.auth.getCurrentSessionUuidOrNull();
		return current != null ? current.toString() : "";
	}

	public CompletableFuture<Void> deleteBlueprint(String blueprintId, String authorUuid) {
		return CompletableFuture.runAsync(() -> {
			try {
				String url = MarketplaceConfig.getApiBaseUrl() + "/api/v1/blueprints/" + enc(blueprintId);
				sendAuthorized("DELETE", url, null);
				this.cache.onOwnBlueprintDeleted(blueprintId, authorUuid);
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	public CompletableFuture<MarketplaceModels.CreatorProfile> updateOwnProfile(
		String bio,
		Map<MarketplaceSocialPlatform, String> socialHandles,
		List<String> pinnedBlueprintIds
	) {
		return CompletableFuture.supplyAsync(() -> {
			try {
				JsonObject body = new JsonObject();
				body.addProperty("bio", bio != null ? bio.trim() : "");
				JsonObject handlesObj = new JsonObject();
				if (socialHandles != null) {
					for (Map.Entry<MarketplaceSocialPlatform, String> e : socialHandles.entrySet()) {
						if (e.getValue() != null && !e.getValue().isBlank()) {
							handlesObj.addProperty(e.getKey().getKey(), MarketplaceSocialPlatform.normalizeHandleInput(e.getValue()));
						}
					}
				}
				body.add("socialHandles", handlesObj);
				JsonArray pinsArr = new JsonArray();
				if (pinnedBlueprintIds != null) {
					for (String id : pinnedBlueprintIds) {
						pinsArr.add(id);
					}
				}
				body.add("pinnedBlueprintIds", pinsArr);
				String url = MarketplaceConfig.getApiBaseUrl() + "/api/v1/creators/me";
				String raw = sendAuthorized("PUT", url, BlueprintJsonCodec.COMPACT_GSON.toJson(body));
				JsonObject resObj = JsonParser.parseString(raw).getAsJsonObject();
				JsonObject profObj = resObj.has("creator") && resObj.get("creator").isJsonObject()
					? resObj.getAsJsonObject("creator") : resObj;
				MarketplaceModels.CreatorProfile updated = parseCreatorProfile(profObj);
				this.cache.onOwnProfileUpdated(updated);
				return updated;
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	public CompletableFuture<Void> setFollowing(String targetCreatorUuid, boolean follow) {
		return CompletableFuture.runAsync(() -> {
			try {
				String url = MarketplaceConfig.getApiBaseUrl() + "/api/v1/creators/" + enc(targetCreatorUuid) + "/follow";
				String raw = sendAuthorized(follow ? "POST" : "DELETE", url, follow ? "{}" : null);
				int followerCount = -1;
				if (raw != null && !raw.isBlank()) {
					JsonObject res = JsonParser.parseString(raw).getAsJsonObject();
					if (res.has("followerCount")) followerCount = res.get("followerCount").getAsInt();
					else if (res.has("follower_count")) followerCount = res.get("follower_count").getAsInt();
				}
				this.cache.onFollowToggled(targetCreatorUuid, follow, followerCount);
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	public CompletableFuture<Void> reportBlueprint(String blueprintId, String reason) {
		return CompletableFuture.runAsync(() -> {
			try {
				JsonObject body = new JsonObject();
				body.addProperty("reason", reason.trim());
				String url = MarketplaceConfig.getApiBaseUrl() + "/api/v1/blueprints/" + enc(blueprintId) + "/report";
				sendAuthorized("POST", url, BlueprintJsonCodec.COMPACT_GSON.toJson(body));
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	public CompletableFuture<Void> reportCreator(String creatorUuid, String reason) {
		return CompletableFuture.runAsync(() -> {
			try {
				JsonObject body = new JsonObject();
				body.addProperty("reason", reason.trim());
				String url = MarketplaceConfig.getApiBaseUrl() + "/api/v1/creators/" + enc(creatorUuid) + "/report";
				sendAuthorized("POST", url, BlueprintJsonCodec.COMPACT_GSON.toJson(body));
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	// -----------------------------------------------------------------------------------------
	// LOW-LEVEL HTTP HELPERS & JSON PARSERS
	// -----------------------------------------------------------------------------------------

	public record BoundedHttpResponse(int statusCode, String body) {}

	public static BoundedHttpResponse sendBounded(HttpClient client, HttpRequest req, int maxBytes) throws IOException, InterruptedException {
		HttpResponse<InputStream> res = client.send(req, HttpResponse.BodyHandlers.ofInputStream());
		try (InputStream in = res.body()) {
			String body = readBoundedUtf8(in, maxBytes);
			return new BoundedHttpResponse(res.statusCode(), body);
		}
	}

	public static String readBoundedUtf8(InputStream in, int maxBytes) throws IOException {
		if (in == null) {
			return "";
		}
		int limit = Math.max(1024, maxBytes);
		ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(limit, 16_384));
		byte[] buf = new byte[8192];
		int total = 0;
		int read;
		while ((read = in.read(buf)) != -1) {
			total += read;
			if (total > limit) {
				throw new IOException("HTTP response exceeds safety cap (" + limit + " bytes)");
			}
			out.write(buf, 0, read);
		}
		return out.toString(StandardCharsets.UTF_8);
	}

	private String getWithRetry(String url, String bearerToken) throws IOException, InterruptedException {
		IOException lastErr = null;
		final int maxAttempts = 3;
		for (int attempt = 0; attempt < maxAttempts; attempt++) {
			try {
				HttpRequest.Builder b = HttpRequest.newBuilder()
					.uri(URI.create(url))
					.timeout(Duration.ofSeconds(MarketplaceConfig.HTTP_TIMEOUT_SECONDS))
					.header("User-Agent", "SovereignSimulator-SBM/" + MarketplaceConfig.CLIENT_VERSION)
					.header("X-SBM-Client-Version", MarketplaceConfig.CLIENT_VERSION)
					.header("X-MC-Version", MarketplaceConfig.MC_VERSION)
					.GET();
				if (bearerToken != null && !bearerToken.isBlank()) {
					b.header("Authorization", "Bearer " + bearerToken);
				}
				BoundedHttpResponse res = sendBounded(this.http, b.build(), MarketplaceConfig.MAX_HTTP_RESPONSE_BYTES);
				if (res.statusCode() >= 200 && res.statusCode() < 300) {
					return res.body();
				}
				if (res.statusCode() == 502 || res.statusCode() == 503 || res.statusCode() == 504) {
					lastErr = new ApiStatusException(res.statusCode(), "Server waking up (HTTP " + res.statusCode() + ")");
					if (attempt + 1 < maxAttempts) {
						sleepWithJitter(attempt);
						continue;
					}
					break;
				}
				throw new ApiStatusException(res.statusCode(), extractServerError(res.statusCode(), res.body()));
			} catch (ApiStatusException e) {
				throw e;
			} catch (IOException e) {
				lastErr = e;
				if (attempt + 1 < maxAttempts) {
					sleepWithJitter(attempt);
				}
			}
		}
		throw lastErr != null ? lastErr : new IOException("Request failed");
	}

	/**
	 * Jittered backoff (850–1,200ms then 1,200–1,600ms) giving Neon scale-to-zero cold starts room to wake up.
	 */
	private static void sleepWithJitter(int attempt) throws InterruptedException {
		long baseMs = (attempt == 0) ? 850L : 1200L;
		long jitterMs = java.util.concurrent.ThreadLocalRandom.current().nextLong(0L, (attempt == 0) ? 351L : 401L);
		Thread.sleep(baseMs + jitterMs);
	}

	private String postJsonWithOptionalBearer(String url, String jsonBody, String bearerToken) throws IOException, InterruptedException {
		HttpRequest.Builder b = HttpRequest.newBuilder()
			.uri(URI.create(url))
			.timeout(Duration.ofSeconds(MarketplaceConfig.HTTP_TIMEOUT_SECONDS))
			.header("Content-Type", "application/json")
			.header("X-SBM-Client-Version", MarketplaceConfig.CLIENT_VERSION)
			.header("X-MC-Version", MarketplaceConfig.MC_VERSION)
			.POST(HttpRequest.BodyPublishers.ofString(jsonBody));
		if (bearerToken != null && !bearerToken.isBlank()) {
			b.header("Authorization", "Bearer " + bearerToken);
		}
		BoundedHttpResponse res = sendBounded(this.http, b.build(), MarketplaceConfig.MAX_HTTP_RESPONSE_BYTES);
		if (res.statusCode() >= 200 && res.statusCode() < 300) {
			return res.body();
		}
		throw new ApiStatusException(res.statusCode(), extractServerError(res.statusCode(), res.body()));
	}

	/**
	 * Resolves an API path (e.g. {@code "/api/v1/notifications"}) or absolute URL into a full request URL.
	 *
	 * <ul>
	 *   <li>Root-relative paths are prefixed with {@link MarketplaceConfig#getApiBaseUrl()}.</li>
	 *   <li>Absolute URLs must match the configured SBM base origin (scheme, host, port, no userinfo);
	 *       anything else is rejected so the SBM session JWT can never be sent to a foreign host.</li>
	 * </ul>
	 *
	 * @throws IOException if the target is blank, malformed, or outside the configured SBM API origin
	 */
	public static String resolveApiUrl(String pathOrUrl) throws IOException {
		if (pathOrUrl == null || pathOrUrl.isBlank()) {
			throw new IOException("Request URL is missing");
		}
		String base = MarketplaceConfig.getApiBaseUrl();
		String trimmed = pathOrUrl.trim();
		if (trimmed.startsWith("//")) {
			throw new IOException("Refusing to send authenticated request outside the SBM API origin");
		}
		String resolved;
		if (trimmed.startsWith("/")) {
			resolved = base + trimmed;
		} else if (trimmed.equals(base) || trimmed.startsWith(base + "/") || trimmed.startsWith(base + "?")) {
			resolved = trimmed;
		} else {
			throw new IOException("Refusing to send authenticated request outside the SBM API origin");
		}
		try {
			URI baseUri = URI.create(base);
			URI parsed = URI.create(resolved);
			if (parsed.getScheme() == null || parsed.getHost() == null || baseUri.getScheme() == null || baseUri.getHost() == null) {
				throw new IOException("Malformed SBM API URL");
			}
			if (parsed.getUserInfo() != null) {
				throw new IOException("Refusing URL with embedded userinfo");
			}
			if (!parsed.getScheme().equalsIgnoreCase(baseUri.getScheme())
				|| !parsed.getHost().equalsIgnoreCase(baseUri.getHost())
				|| parsed.getPort() != baseUri.getPort()) {
				throw new IOException("Refusing to send authenticated request outside the SBM API origin");
			}
		} catch (IllegalArgumentException e) {
			throw new IOException("Malformed SBM API URL (" + compactError(e) + ")", e);
		}
		return resolved;
	}

	/**
	 * Validates that a server-minted account deletion confirmation link stays on the configured
	 * SBM web origin and points specifically to {@code /delete-account}.
	 */
	public static String validateFinalDeletionUrl(String rawUrl) throws IOException {
		String resolved = resolveApiUrl(rawUrl);
		URI uri = URI.create(resolved);
		String path = uri.getPath();
		if (path == null || !"/delete-account".equals(path)) {
			throw new IOException("Unexpected account deletion confirmation path");
		}
		return resolved;
	}

	private String sendAuthorized(String method, String url, String jsonBody) throws MarketplaceAuthManager.OfflineAccountException, IOException, InterruptedException {
		return sendAuthorizedInternal(method, url, jsonBody, false);
	}

	private String sendAuthorizedInternal(String method, String url, String jsonBody, boolean skipDisclaimerSync)
		throws MarketplaceAuthManager.OfflineAccountException, IOException, InterruptedException {
		if (MarketplaceConfig.isPlaceholderUrl()) {
			throw new IOException("Offline / Placeholder API mode");
		}
		final URI target = URI.create(resolveApiUrl(url));
		for (int attempt = 0; attempt < 2; attempt++) {
			String token = this.auth.ensureSessionToken(this.http, MarketplaceConfig.getApiBaseUrl());
			if (!skipDisclaimerSync) {
				syncPendingDisclaimerQuietly();
			}
			HttpRequest.Builder b = HttpRequest.newBuilder()
				.uri(target)
				.timeout(Duration.ofSeconds(MarketplaceConfig.HTTP_TIMEOUT_SECONDS))
				.header("Authorization", "Bearer " + token)
				.header("X-SBM-Client-Version", MarketplaceConfig.CLIENT_VERSION)
				.header("X-MC-Version", MarketplaceConfig.MC_VERSION);
			if (jsonBody != null) {
				b.header("Content-Type", "application/json");
				b.method(method, HttpRequest.BodyPublishers.ofString(jsonBody));
			} else {
				b.method(method, HttpRequest.BodyPublishers.noBody());
			}
			BoundedHttpResponse res = sendBounded(this.http, b.build(), MarketplaceConfig.MAX_HTTP_RESPONSE_BYTES);
			if (res.statusCode() == 401 && attempt == 0) {
				this.auth.invalidateToken();
				continue;
			}
			if (res.statusCode() >= 200 && res.statusCode() < 300) {
				return res.body();
			}
			throw new ApiStatusException(res.statusCode(), extractServerError(res.statusCode(), res.body()));
		}
		throw new IOException("Authorization failed");
	}

	/**
	 * Asynchronously syncs a locally accepted disclaimer to the player's backend account if an
	 * active SBM session JWT is already present in RAM. Never runs unless already authenticated.
	 */
	public void syncAcceptedDisclaimerIfSessionActive() {
		if (!this.auth.hasActiveSession() || MarketplaceConfig.isPlaceholderUrl()) {
			return;
		}
		UUID uuid = this.auth.getCurrentSessionUuidOrNull();
		if (uuid == null || !this.cache.needsBackendDisclaimerSync(uuid)) {
			return;
		}
		CompletableFuture.runAsync(this::syncPendingDisclaimerQuietly, this.executor);
	}

	private void syncPendingDisclaimerQuietly() {
		if (this.disclaimerEndpointMissingThisLaunch || MarketplaceConfig.isPlaceholderUrl()) {
			return;
		}
		UUID uuid = this.auth.getCurrentSessionUuidOrNull();
		if (uuid == null || !this.cache.needsBackendDisclaimerSync(uuid)) {
			return;
		}
		MarketplaceSessionCache.DisclaimerRecord rec = this.cache.getDisclaimerRecord(uuid);
		if (rec == null || rec.acceptedVersion() < MarketplaceConfig.DISCLAIMER_VERSION) {
			return;
		}
		String key = uuid.toString().toLowerCase(Locale.ROOT);
		if (!this.disclaimerSyncInFlight.add(key)) {
			return;
		}
		try {
			JsonObject body = new JsonObject();
			body.addProperty("acceptedVersion", rec.acceptedVersion());
			body.addProperty("acceptedAtMs", rec.acceptedAtMs());
			String raw = sendAuthorizedInternal(
				"POST", "/api/v1/creators/me/disclaimer", BlueprintJsonCodec.COMPACT_GSON.toJson(body), true
			);
			int serverVer = rec.acceptedVersion();
			long serverAtMs = rec.acceptedAtMs();
			try {
				if (raw != null && !raw.isBlank()) {
					JsonObject obj = JsonParser.parseString(raw).getAsJsonObject();
					serverVer = Math.max(serverVer, num(obj, "disclaimerAcceptedVersion", num(obj, "acceptedVersion", serverVer)));
					if (obj.has("disclaimerAcceptedAtMs") && !obj.get("disclaimerAcceptedAtMs").isJsonNull()) {
						serverAtMs = obj.get("disclaimerAcceptedAtMs").getAsLong();
					}
				}
			} catch (Exception ignored) {}
			this.cache.markDisclaimerSyncedWithBackend(uuid, serverVer, serverAtMs);
		} catch (ApiStatusException apiEx) {
			if (apiEx.getStatusCode() == 404 || apiEx.getStatusCode() == 405) {
				this.disclaimerEndpointMissingThisLaunch = true;
			}
		} catch (Exception ignored) {
			// Best-effort sync; retries automatically on subsequent authenticated actions
		} finally {
			this.disclaimerSyncInFlight.remove(key);
		}
	}

	static String extractServerError(HttpResponse<String> res) {
		return extractServerError(res != null ? res.statusCode() : 500, res != null ? res.body() : "");
	}

	static String extractServerError(int statusCode, String body) {
		try {
			JsonObject obj = JsonParser.parseString(body).getAsJsonObject();
			if (obj.has("error") && !obj.get("error").isJsonNull()) {
				return obj.get("error").getAsString();
			}
			if (obj.has("message") && !obj.get("message").isJsonNull()) {
				return obj.get("message").getAsString();
			}
		} catch (Exception ignored) {}
		return "HTTP " + statusCode;
	}

	private static MarketplaceModels.PagedBlueprints parsePagedBlueprints(JsonObject root, int page, int limit) {
		List<MarketplaceModels.BlueprintSummary> list = new ArrayList<>();
		JsonArray arr = root.has("items") ? root.getAsJsonArray("items") : (root.has("blueprints") ? root.getAsJsonArray("blueprints") : null);
		if (arr != null) {
			for (JsonElement e : arr) {
				if (e.isJsonObject()) {
					list.add(parseBlueprintSummary(e.getAsJsonObject()));
				}
			}
		}
		int total = root.has("totalCount") ? root.get("totalCount").getAsInt()
			: (root.has("total_count") ? root.get("total_count").getAsInt() : list.size());
		boolean hasMore = root.has("hasMore") ? root.get("hasMore").getAsBoolean()
			: (root.has("has_more") ? root.get("has_more").getAsBoolean() : ((page + 1) * limit < total));
		return new MarketplaceModels.PagedBlueprints(List.copyOf(list), page, limit, total, hasMore);
	}

	public static MarketplaceModels.BlueprintSummary parseBlueprintSummary(JsonObject o) {
		List<String> tags = new ArrayList<>();
		JsonElement tagEl = o.has("tagSlugs") ? o.get("tagSlugs") : o.get("tag_slugs");
		if (tagEl != null && tagEl.isJsonArray()) {
			for (JsonElement t : tagEl.getAsJsonArray()) {
				tags.add(t.getAsString());
			}
		}
		List<MarketplaceModels.PaletteEntry> pal = new ArrayList<>();
		JsonElement palEl = o.has("paletteSummary") ? o.get("paletteSummary") : o.get("palette_summary");
		if (palEl != null && palEl.isJsonArray()) {
			for (JsonElement pe : palEl.getAsJsonArray()) {
				if (!pe.isJsonObject()) continue;
				JsonObject po = pe.getAsJsonObject();
				pal.add(new MarketplaceModels.PaletteEntry(str(po, "id", str(po, "blockId", "")), num(po, "count", 0)));
			}
		}
		Map<String, MarketplaceModels.RequiredMod> reqModsMap = new LinkedHashMap<>();
		JsonElement modsEl = o.has("requiredMods") ? o.get("requiredMods") : o.get("required_mods");
		if (modsEl != null && modsEl.isJsonArray()) {
			for (JsonElement me : modsEl.getAsJsonArray()) {
				if (me.isJsonPrimitive()) {
					String ns = MarketplaceModCompat.sanitizeModId(me.getAsString());
					if (!MarketplaceModCompat.isOwnOrVanillaNamespace(ns)) {
						reqModsMap.putIfAbsent(ns, new MarketplaceModels.RequiredMod(
							ns, MarketplaceModCompat.resolveInstalledModDisplayName(ns), ""
						));
					}
				} else if (me.isJsonObject()) {
					JsonObject mo = me.getAsJsonObject();
					String ns = MarketplaceModCompat.sanitizeModId(str(mo, "modId", str(mo, "mod_id", str(mo, "id", ""))));
					if (!MarketplaceModCompat.isOwnOrVanillaNamespace(ns)) {
						String dName = str(mo, "displayName", str(mo, "display_name", str(mo, "name", "")));
						String dUrl = str(mo, "downloadUrl", str(mo, "download_url", str(mo, "modrinthUrl", str(mo, "modrinth_url", ""))));
						reqModsMap.putIfAbsent(ns, new MarketplaceModels.RequiredMod(ns, dName, dUrl));
					}
				}
			}
		}
		if (reqModsMap.isEmpty()) {
			for (MarketplaceModels.PaletteEntry pe : pal) {
				String ns = MarketplaceModCompat.extractNamespaceFromStateSpec(pe.blockId());
				if (!MarketplaceModCompat.isOwnOrVanillaNamespace(ns)) {
					reqModsMap.putIfAbsent(ns, new MarketplaceModels.RequiredMod(
						ns, MarketplaceModCompat.resolveInstalledModDisplayName(ns), ""
					));
				}
			}
		}
		int moddedBlockCount = num(o, "moddedBlockCount", num(o, "modded_block_count", 0));
		boolean isModded = bool(o, "isModded", bool(o, "is_modded", bool(o, "modded", !reqModsMap.isEmpty() || moddedBlockCount > 0)));
		String bundleId = str(o, "bundleId", str(o, "bundle_id", ""));
		String bundleName = str(o, "bundleName", str(o, "bundle_name", ""));
		JsonElement bundleEl = o.get("bundle");
		if (bundleEl != null && bundleEl.isJsonObject()) {
			JsonObject bo = bundleEl.getAsJsonObject();
			if (bundleId.isBlank()) bundleId = str(bo, "id", "");
			if (bundleName.isBlank()) bundleName = str(bo, "name", "");
		}
		return new MarketplaceModels.BlueprintSummary(
			str(o, "id", ""),
			str(o, "title", "Untitled"),
			str(o, "description", ""),
			str(o, "categorySlug", str(o, "category_slug", "castle")),
			List.copyOf(tags),
			num(o, "width", 1),
			num(o, "height", 1),
			num(o, "length", 1),
			num(o, "totalBlocks", num(o, "total_blocks", 0)),
			List.copyOf(pal),
			num(o, "downloads", 0),
			str(o, "mcVersion", str(o, "mc_version", MarketplaceConfig.MC_VERSION)),
			bool(o, "featured", bool(o, "is_featured", false)),
			str(o, "authorUuid", str(o, "author_uuid", "")),
			str(o, "authorName", str(o, "author_name", "Unknown")),
			bool(o, "authorOfficial", bool(o, "is_official", false)),
			bool(o, "authorFounder", bool(o, "is_founder", false)),
			str(o, "createdAt", str(o, "created_at", "")),
			null,
			isModded,
			List.copyOf(reqModsMap.values()),
			moddedBlockCount,
			bundleId,
			bundleName,
			str(o, "contentHash", str(o, "content_hash", "")),
			bool(o, "archived", bool(o, "is_archived", false))
		);
	}

	private static MarketplaceModels.PagedCreators parsePagedCreators(JsonObject root, int page, int limit) {
		List<MarketplaceModels.CreatorSummary> list = new ArrayList<>();
		JsonArray arr = root.has("items") ? root.getAsJsonArray("items") : (root.has("creators") ? root.getAsJsonArray("creators") : null);
		if (arr != null) {
			for (JsonElement e : arr) {
				if (!e.isJsonObject()) continue;
				JsonObject o = e.getAsJsonObject();
				list.add(new MarketplaceModels.CreatorSummary(
					str(o, "uuid", ""),
					str(o, "username", "Player"),
					num(o, "followerCount", num(o, "follower_count", 0)),
					bool(o, "official", bool(o, "is_official", false)),
					bool(o, "founder", bool(o, "is_founder", false)),
					num(o, "blueprintCount", num(o, "blueprint_count", 0)),
					num(o, "totalDownloads", num(o, "total_downloads", 0))
				));
			}
		}
		int total = root.has("totalCount") ? root.get("totalCount").getAsInt() : list.size();
		boolean hasMore = root.has("hasMore") ? root.get("hasMore").getAsBoolean() : ((page + 1) * limit < total);
		return new MarketplaceModels.PagedCreators(List.copyOf(list), page, limit, total, hasMore);
	}

	public static MarketplaceModels.CreatorBundle parseCreatorBundle(JsonObject bo) {
		return new MarketplaceModels.CreatorBundle(
			str(bo, "id", ""),
			str(bo, "name", ""),
			num(bo, "buildCount", num(bo, "build_count", 0)),
			str(bo, "createdAt", str(bo, "created_at", ""))
		);
	}

	public static MarketplaceModels.CreatorProfile parseCreatorProfile(JsonObject o) {
		Map<MarketplaceSocialPlatform, String> socials = new EnumMap<>(MarketplaceSocialPlatform.class);
		JsonElement socEl = o.has("socialHandles") ? o.get("socialHandles") : o.get("social_handles");
		if (socEl != null && socEl.isJsonObject()) {
			for (Map.Entry<String, JsonElement> e : socEl.getAsJsonObject().entrySet()) {
				MarketplaceSocialPlatform platform = MarketplaceSocialPlatform.fromKey(e.getKey());
				if (platform != null && !e.getValue().isJsonNull()) {
					String handle = e.getValue().getAsString();
					if (platform.isValidHandle(handle)) {
						socials.put(platform, MarketplaceSocialPlatform.normalizeHandleInput(handle));
					}
				}
			}
		}
		List<String> pins = new ArrayList<>();
		JsonElement pinEl = o.has("pinnedBlueprintIds") ? o.get("pinnedBlueprintIds") : o.get("pinned_blueprint_ids");
		if (pinEl != null && pinEl.isJsonArray()) {
			for (JsonElement pe : pinEl.getAsJsonArray()) {
				if (pins.size() < MarketplaceConfig.MAX_PINNED_BUILDS) {
					pins.add(pe.getAsString());
				}
			}
		}
		List<MarketplaceModels.CreatorBundle> bundles = new ArrayList<>();
		Map<String, String> bundleNamesById = new LinkedHashMap<>();
		if (o.has("bundles") && o.get("bundles").isJsonArray()) {
			for (JsonElement bde : o.getAsJsonArray("bundles")) {
				if (!bde.isJsonObject()) continue;
				MarketplaceModels.CreatorBundle bundle = parseCreatorBundle(bde.getAsJsonObject());
				if (!bundle.id().isBlank() && !bundle.name().isBlank()) {
					bundles.add(bundle);
					bundleNamesById.put(bundle.id(), bundle.name());
				}
			}
		}
		List<MarketplaceModels.BlueprintSummary> builds = new ArrayList<>();
		Map<String, Integer> liveCounts = new LinkedHashMap<>();
		if (o.has("builds") && o.get("builds").isJsonArray()) {
			for (JsonElement be : o.getAsJsonArray("builds")) {
				if (be.isJsonObject()) {
					MarketplaceModels.BlueprintSummary parsed = parseBlueprintSummary(be.getAsJsonObject());
					if (!parsed.bundleId().isBlank()) {
						liveCounts.merge(parsed.bundleId(), 1, Integer::sum);
						if (parsed.bundleName().isBlank()) {
							String resolvedName = bundleNamesById.get(parsed.bundleId());
							if (resolvedName != null && !resolvedName.isBlank()) {
								parsed = parsed.withBundle(parsed.bundleId(), resolvedName);
							}
						}
					}
					builds.add(parsed);
				}
			}
		}
		if (!bundles.isEmpty() && !builds.isEmpty()) {
			List<MarketplaceModels.CreatorBundle> normalizedBundles = new ArrayList<>(bundles.size());
			for (MarketplaceModels.CreatorBundle b : bundles) {
				int live = liveCounts.getOrDefault(b.id(), b.buildCount());
				normalizedBundles.add(b.buildCount() > 0 ? b : b.withBuildCount(live));
			}
			bundles = normalizedBundles;
		}
		int publicFallbackCount = 0;
		for (MarketplaceModels.BlueprintSummary b : builds) {
			if (!b.archived()) {
				publicFallbackCount++;
			}
		}
		return new MarketplaceModels.CreatorProfile(
			str(o, "uuid", ""),
			str(o, "username", "Player"),
			str(o, "bio", ""),
			bool(o, "bioHiddenPendingReview", bool(o, "bio_hidden_pending_review", false)),
			Collections.unmodifiableMap(socials),
			List.copyOf(pins),
			num(o, "followerCount", num(o, "follower_count", 0)),
			num(o, "totalDownloads", num(o, "total_downloads", 0)),
			num(o, "blueprintCount", num(o, "blueprint_count", publicFallbackCount)),
			bool(o, "official", bool(o, "is_official", false)),
			bool(o, "founder", bool(o, "is_founder", false)),
			bool(o, "viewerFollowing", bool(o, "viewer_following", false)),
			List.copyOf(builds),
			List.copyOf(bundles)
		);
	}

	private static MarketplaceModels.CreatorProfile buildEmptyLocalProfile(String uuid, String username) {
		return new MarketplaceModels.CreatorProfile(
			uuid,
			username,
			"Offline / Placeholder API mode — configure Live Vercel URL to sync cloud profiles.",
			false,
			Map.of(),
			List.of(),
			0, 0, 0,
			false, false, false,
			List.of(),
			List.of()
		);
	}

	public boolean hasActiveSession() {
		return this.auth.hasActiveSession();
	}

	public boolean hasAuthenticatedThisSession() {
		return this.auth.hasAuthenticatedThisSession();
	}

	public boolean isAccountBanned() {
		return this.auth.isAccountBanned();
	}

	public boolean isAccountDeleted() {
		return this.auth.isAccountDeleted();
	}

	public String getDeletionCooldownUntil() {
		return this.auth.getDeletionCooldownUntil();
	}

	public MarketplaceModels.CreatorDeletionStatus getDeletionStatus() {
		return this.auth.getDeletionStatus();
	}

	public CompletableFuture<MarketplaceModels.CreatorDeletionStatus> startThirtyDayDeletionCountdown() {
		if (MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.failedFuture(new IOException("Offline / Placeholder API mode"));
		}
		return CompletableFuture.supplyAsync(() -> {
			try {
				JsonObject body = new JsonObject();
				body.addProperty("action", "START_30D");
				String raw = sendAuthorized("POST", "/api/v1/creators/me/delete-request", BlueprintJsonCodec.COMPACT_GSON.toJson(body));
				JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
				MarketplaceModels.CreatorDeletionStatus status = (root.has("deletion") && root.get("deletion").isJsonObject())
					? parseDeletionStatus(root.getAsJsonObject("deletion"))
					: null;
				this.auth.setDeletionStatus(status);
				this.cache.invalidateNotificationsCache();
				return status;
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	public CompletableFuture<MarketplaceModels.FinalDeletionLinkResult> mintFinalDeletionLink() {
		if (MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.failedFuture(new IOException("Offline / Placeholder API mode"));
		}
		return CompletableFuture.supplyAsync(() -> {
			try {
				JsonObject body = new JsonObject();
				body.addProperty("action", "GET_FINAL_LINK");
				String raw = sendAuthorized("POST", "/api/v1/creators/me/delete-request", BlueprintJsonCodec.COMPACT_GSON.toJson(body));
				JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
				String rawUrl = str(root, "url", "");
				if (rawUrl.isBlank()) {
					throw new IOException("Confirmation link URL was empty.");
				}
				String url = validateFinalDeletionUrl(rawUrl);
				return new MarketplaceModels.FinalDeletionLinkResult(
					url,
					str(root, "tokenExpiresAt", ""),
					str(root, "finalExpiresAt", "")
				);
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	public CompletableFuture<Void> cancelSelfDeletionRequest() {
		if (MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.failedFuture(new IOException("Offline / Placeholder API mode"));
		}
		return CompletableFuture.runAsync(() -> {
			try {
				sendAuthorized("DELETE", "/api/v1/creators/me/delete-request", null);
				this.auth.setDeletionStatus(null);
				this.cache.invalidateNotificationsCache();
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	/**
	 * Fetches notifications according to current session state:
	 * - Unauthenticated: strictly fetches public global broadcasts (zero player UUID sent) and applies local read state.
	 * - Authenticated: fetches the merged 50-item inbox (personal + active global broadcasts) with server read state.
	 */
	public CompletableFuture<MarketplaceModels.NotificationFeed> fetchNotifications(boolean forceRefresh) {
		return fetchNotificationsWithStatus(forceRefresh).thenApply(NotificationFetchResult::feed);
	}

	/**
	 * Fetches notifications along with any user-facing error/status notice so the UI never silently
	 * displays an empty inbox when a request fails.
	 */
	public CompletableFuture<NotificationFetchResult> fetchNotificationsWithStatus(boolean forceRefresh) {
		// A player who already verified earlier this launch keeps their personal inbox after the 30-minute JWT
		// expires (sendAuthorized silently renews it). Players who never authenticated only get public broadcasts.
		boolean authed = this.auth.hasActiveSession() || this.auth.hasAuthenticatedThisSession();
		if (!forceRefresh) {
			MarketplaceModels.NotificationFeed cached = this.cache.getCachedNotificationsIfFresh(authed);
			if (cached != null) {
				return CompletableFuture.completedFuture(new NotificationFetchResult(cached, ""));
			}
		}
		if (MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.completedFuture(new NotificationFetchResult(
				MarketplaceModels.NotificationFeed.empty(authed),
				"Offline / Placeholder API mode"
			));
		}
		return CompletableFuture.supplyAsync(() -> {
			String personalErr = "";
			if (authed) {
				try {
					String raw = sendAuthorized("GET", "/api/v1/notifications?filter=all", null);
					JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
					MarketplaceModels.NotificationFeed feed = parseNotificationFeed(root, true);
					this.cache.putNotifications(feed);
					return new NotificationFetchResult(feed, "");
				} catch (Exception e) {
					personalErr = formatFetchErrorMessage(e);
					// Keep showing the last known personal inbox instead of silently downgrading to public-only.
					MarketplaceModels.NotificationFeed snapshot = this.cache.getCachedNotificationsSnapshot();
					if (snapshot != null && snapshot.authenticated()) {
						return new NotificationFetchResult(snapshot, forceRefresh ? personalErr : "");
					}
					// Fall through to public broadcasts below while preserving personalErr.
				}
			}
			try {
				return new NotificationFetchResult(fetchPublicBroadcastsSync(), personalErr);
			} catch (Exception e) {
				MarketplaceModels.NotificationFeed fallback = this.cache.getCachedNotificationsSnapshot();
				String errMsg = !personalErr.isEmpty() ? personalErr : formatFetchErrorMessage(e);
				if (fallback != null) {
					return new NotificationFetchResult(fallback, errMsg);
				}
				return new NotificationFetchResult(MarketplaceModels.NotificationFeed.empty(false), errMsg);
			}
		}, this.executor);
	}

	/**
	 * Triggers Mojang session verification, syncs any locally-read broadcast IDs to the server,
	 * and fetches the full authenticated inbox (personal + global announcements).
	 */
	public CompletableFuture<MarketplaceModels.NotificationFeed> authenticateSilentlyAndSyncNotifications() {
		if (MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.failedFuture(new IOException("Offline / Placeholder API mode"));
		}
		return CompletableFuture.supplyAsync(() -> {
			try {
				this.auth.ensureSessionToken(this.http, MarketplaceConfig.getApiBaseUrl());
				UUID selfUuid = this.auth.getCurrentSessionUuidOrNull();
				if (selfUuid != null) {
					this.cache.invalidateCreatorProfile(selfUuid.toString());
				}
				List<Long> localReads = this.cache.getLocalReadBroadcastIds();
				if (!localReads.isEmpty()) {
					try {
						JsonObject syncBody = new JsonObject();
						JsonArray idsArr = new JsonArray();
						for (Long id : localReads) {
							idsArr.add(id);
						}
						syncBody.add("notificationIds", idsArr);
						sendAuthorized("POST", "/api/v1/notifications/read", BlueprintJsonCodec.COMPACT_GSON.toJson(syncBody));
					} catch (Exception ignored) {
						// Non-fatal: server read sync can retry later
					}
				}
				String raw = sendAuthorized("GET", "/api/v1/notifications?filter=all", null);
				JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
				MarketplaceModels.NotificationFeed feed = parseNotificationFeed(root, true);
				this.cache.putNotifications(feed);
				return feed;
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	public CompletableFuture<MarketplaceModels.CreatorStanding> fetchOwnCreatorStatus() {
		if (MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.failedFuture(new IOException("Offline / Placeholder API mode"));
		}
		return CompletableFuture.supplyAsync(() -> {
			try {
				String raw = sendAuthorized("GET", "/api/v1/creators/me/status", null);
				JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
				MarketplaceModels.CreatorStanding standing = parseCreatorStanding(root);
				this.auth.updateLifecycleFromStanding(standing);
				return standing;
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	public CompletableFuture<Void> deleteNotification(long notificationId) {
		if (notificationId <= 0) {
			return CompletableFuture.failedFuture(new IllegalArgumentException("Invalid notification ID"));
		}
		if (MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.failedFuture(new IOException("Offline / Placeholder API mode"));
		}
		return CompletableFuture.runAsync(() -> {
			try {
				sendAuthorized("DELETE", "/api/v1/notifications/" + notificationId, null);
				this.cache.removeNotificationOptimistic(notificationId);
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	public CompletableFuture<Void> markNotificationRead(MarketplaceModels.NotificationItem item) {
		if (item == null || item.id() <= 0) {
			return CompletableFuture.completedFuture(null);
		}
		this.cache.markNotificationReadOptimistic(item.id());
		if (item.global()) {
			this.cache.markLocalBroadcastRead(item.id());
		}
		if (!(this.auth.hasActiveSession() || this.auth.hasAuthenticatedThisSession()) || MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.completedFuture(null);
		}
		return CompletableFuture.runAsync(() -> {
			try {
				JsonObject body = new JsonObject();
				body.addProperty("notificationId", item.id());
				sendAuthorized("POST", "/api/v1/notifications/read", BlueprintJsonCodec.COMPACT_GSON.toJson(body));
			} catch (Exception ignored) {
				// Optimistic read state already applied
			}
		}, this.executor);
	}

	public CompletableFuture<Void> markAllNotificationsRead() {
		MarketplaceModels.NotificationFeed snap = this.cache.getCachedNotificationsSnapshot();
		if (snap != null) {
			List<Long> globalIds = new ArrayList<>();
			for (MarketplaceModels.NotificationItem item : snap.items()) {
				if (item.global()) {
					globalIds.add(item.id());
				}
			}
			this.cache.markLocalBroadcastsRead(globalIds);
		}
		this.cache.markAllNotificationsReadOptimistic();
		if (!(this.auth.hasActiveSession() || this.auth.hasAuthenticatedThisSession()) || MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.completedFuture(null);
		}
		return CompletableFuture.runAsync(() -> {
			try {
				JsonObject body = new JsonObject();
				body.addProperty("markAll", true);
				sendAuthorized("POST", "/api/v1/notifications/read", BlueprintJsonCodec.COMPACT_GSON.toJson(body));
			} catch (Exception ignored) {
				// Optimistic read state already applied
			}
		}, this.executor);
	}

	public CompletableFuture<MarketplaceModels.BlueprintSummary> fetchBlueprintSummaryById(String blueprintId) {
		if (blueprintId == null || blueprintId.isBlank()) {
			return CompletableFuture.failedFuture(new IllegalArgumentException("Blueprint ID is required"));
		}
		if (MarketplaceConfig.isPlaceholderUrl()) {
			return CompletableFuture.failedFuture(new IOException("Offline / Placeholder API mode"));
		}
		return CompletableFuture.supplyAsync(() -> {
			try {
				String url = MarketplaceConfig.getApiBaseUrl() + "/api/v1/blueprints/" + enc(blueprintId.trim());
				String raw = getWithRetry(url, resolveOptionalBearer(false));
				JsonObject obj = JsonParser.parseString(raw).getAsJsonObject();
				MarketplaceModels.BlueprintSummary summary = parseBlueprintSummary(obj);
				if (summary.id().isBlank()) {
					throw new IOException("Blueprint not found");
				}
				return summary;
			} catch (Exception e) {
				throw wrapFetchException(e);
			}
		}, this.executor);
	}

	private String resolveOptionalBearer(boolean allowSilentRenew) {
		if (!(this.auth.hasActiveSession() || (allowSilentRenew && this.auth.hasAuthenticatedThisSession()))) {
			return null;
		}
		try {
			return this.auth.ensureSessionToken(this.http, MarketplaceConfig.getApiBaseUrl());
		} catch (Exception ignored) {
			return null;
		}
	}

	private MarketplaceModels.NotificationFeed fetchPublicBroadcastsSync() throws IOException, InterruptedException {
		String raw = getWithRetry(MarketplaceConfig.getApiBaseUrl() + "/api/v1/notifications/broadcasts", null);
		JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
		MarketplaceModels.NotificationFeed rawFeed = parseNotificationFeed(root, false);
		List<MarketplaceModels.NotificationItem> merged = new ArrayList<>(rawFeed.items().size());
		int unread = 0;
		for (MarketplaceModels.NotificationItem item : rawFeed.items()) {
			boolean localRead = this.cache.isLocalBroadcastRead(item.id());
			MarketplaceModels.NotificationItem resolved = item.withRead(localRead);
			if (!localRead) unread++;
			merged.add(resolved);
		}
		MarketplaceModels.NotificationFeed feed = new MarketplaceModels.NotificationFeed(List.copyOf(merged), unread, false);
		this.cache.putNotifications(feed);
		return feed;
	}

	public static MarketplaceModels.NotificationFeed parseNotificationFeed(JsonObject root, boolean authenticated) {
		List<MarketplaceModels.NotificationItem> list = new ArrayList<>();
		JsonArray arr = root.has("items") && root.get("items").isJsonArray() ? root.getAsJsonArray("items") : null;
		int computedUnread = 0;
		if (arr != null) {
			for (JsonElement e : arr) {
				if (e.isJsonObject()) {
					MarketplaceModels.NotificationItem item = parseNotificationItem(e.getAsJsonObject());
					if (!item.read()) computedUnread++;
					list.add(item);
				}
			}
		}
		int unread = root.has("unreadCount") && !root.get("unreadCount").isJsonNull()
			? root.get("unreadCount").getAsInt()
			: computedUnread;
		return new MarketplaceModels.NotificationFeed(List.copyOf(list), Math.max(0, unread), authenticated);
	}

	public static MarketplaceModels.NotificationItem parseNotificationItem(JsonObject o) {
		long id = (o.has("id") && !o.get("id").isJsonNull()) ? o.get("id").getAsLong() : 0L;
		String linkUrl = str(o, "linkUrl", str(o, "link_url", ""));
		String linkLabel = str(o, "linkLabel", str(o, "link_label", ""));
		return new MarketplaceModels.NotificationItem(
			id,
			str(o, "kind", "ANNOUNCEMENT"),
			str(o, "senderLabel", str(o, "sender_label", "Blueprint Marketplace")),
			str(o, "senderBadge", str(o, "sender_badge", "SYSTEM")),
			str(o, "title", "Notification"),
			str(o, "body", ""),
			linkUrl.isBlank() ? null : linkUrl,
			linkLabel.isBlank() ? null : linkLabel,
			bool(o, "global", false),
			bool(o, "pinned", bool(o, "is_pinned", false)),
			bool(o, "read", bool(o, "is_read", false)),
			str(o, "createdAt", str(o, "created_at", "")),
			str(o, "expiresAt", str(o, "expires_at", ""))
		);
	}

	public static MarketplaceModels.CreatorDeletionStatus parseDeletionStatus(JsonObject o) {
		if (o == null) {
			return null;
		}
		String state = str(o, "state", "");
		if (state.isBlank()) {
			return null;
		}
		return new MarketplaceModels.CreatorDeletionStatus(
			state,
			str(o, "requestedAt", str(o, "requested_at", "")),
			str(o, "confirmExpiresAt", str(o, "confirm_expires_at", "")),
			str(o, "scheduledFor", str(o, "scheduled_for", "")),
			str(o, "finalExpiresAt", str(o, "final_expires_at", ""))
		);
	}

	private static String parseNestedRestrictionUntil(JsonObject rest, String key, String snakeKey, JsonObject root) {
		if (rest != null && rest.has(key) && rest.get(key).isJsonObject()) {
			JsonObject nested = rest.getAsJsonObject(key);
			boolean active = bool(nested, "active", false);
			boolean permanent = bool(nested, "permanent", false);
			if (active) {
				if (permanent) return "permanent";
				String until = str(nested, "until", "");
				if (!until.isBlank()) return until;
			}
		}
		return str(rest, key + "RestrictedUntil", str(rest, snakeKey + "_restricted_until",
			str(root, key + "RestrictedUntil", str(root, snakeKey + "_restricted_until", ""))));
	}

	public static MarketplaceModels.CreatorStanding parseCreatorStanding(JsonObject o) {
		if (o == null) {
			return new MarketplaceModels.CreatorStanding(0, 0, false, "", "", "", "");
		}
		JsonObject src = (o.has("standing") && o.get("standing").isJsonObject()) ? o.getAsJsonObject("standing") : o;
		JsonObject rest = (o.has("restrictions") && o.get("restrictions").isJsonObject()) ? o.getAsJsonObject("restrictions") : o;
		int strikeTier = num(src, "strikeTier", num(src, "strike_tier", num(o, "strikeTier", num(o, "strike_tier", 0))));
		int effectiveTier = num(src, "effectiveTier", num(src, "effective_tier", num(o, "effectiveTier", num(o, "effective_tier", strikeTier))));
		boolean banned = bool(o, "banned", bool(o, "is_banned", false));
		String banReason = str(o, "banReason", str(o, "ban_reason", ""));
		String bannedAt = str(o, "bannedAt", str(o, "banned_at", ""));
		boolean accountDeleted = bool(o, "accountDeleted", bool(o, "account_deleted", false));
		String cooldownUntil = str(o, "deletionCooldownUntil", str(o, "deletion_cooldown_until", ""));
		MarketplaceModels.CreatorDeletionStatus deletion = (o.has("deletion") && o.get("deletion").isJsonObject())
			? parseDeletionStatus(o.getAsJsonObject("deletion"))
			: null;
		String pubUntil = parseNestedRestrictionUntil(rest, "publish", "publish", o);
		String repUntil = parseNestedRestrictionUntil(rest, "report", "report", o);
		String profUntil = parseNestedRestrictionUntil(rest, "profile", "profile", o);
		String appealUrl = str(o, "appealUrl", str(o, "appeal_url", ""));
		return new MarketplaceModels.CreatorStanding(
			Math.max(0, strikeTier),
			Math.max(0, effectiveTier),
			banned,
			banReason,
			bannedAt,
			accountDeleted,
			cooldownUntil,
			deletion,
			pubUntil,
			repUntil,
			profUntil,
			appealUrl
		);
	}

	private static String str(JsonObject o, String key, String def) {
		return (o.has(key) && !o.get(key).isJsonNull()) ? o.get(key).getAsString() : def;
	}

	private static int num(JsonObject o, String key, int def) {
		return (o.has(key) && !o.get(key).isJsonNull()) ? o.get(key).getAsInt() : def;
	}

	private static boolean bool(JsonObject o, String key, boolean def) {
		return (o.has(key) && !o.get(key).isJsonNull()) ? o.get(key).getAsBoolean() : def;
	}

	private static String enc(String val) {
		return URLEncoder.encode(val != null ? val : "", StandardCharsets.UTF_8);
	}

	private static RuntimeException wrapFetchException(Exception e) {
		return new RuntimeException(formatFetchErrorMessage(e), e);
	}

	private static Throwable unwrapFetchCause(Throwable t) {
		if (t == null) return null;
		Throwable cur = t;
		while (cur.getCause() != null
			&& !(cur instanceof ApiStatusException)
			&& !(cur instanceof MarketplaceAuthManager.OfflineAccountException)
			&& !(cur instanceof IllegalStateException)
			&& !(cur instanceof IllegalArgumentException)
			&& cur.getCause() != cur) {
			cur = cur.getCause();
		}
		return cur;
	}

	private static boolean isTransientFetchFailure(Throwable t) {
		Throwable cur = unwrapFetchCause(t);
		if (cur == null
			|| cur instanceof MarketplaceAuthManager.OfflineAccountException
			|| cur instanceof IllegalStateException
			|| cur instanceof IllegalArgumentException) {
			return false;
		}
		if (cur instanceof ApiStatusException apiEx) {
			int code = apiEx.getStatusCode();
			return code == 429 || code >= 500;
		}
		return true;
	}

	public static String formatFetchErrorMessage(Throwable t) {
		if (t == null) return "Request failed";
		Throwable cur = unwrapFetchCause(t);
		if (cur instanceof MarketplaceAuthManager.OfflineAccountException) {
			String msg = cur.getMessage();
			return (msg != null && !msg.isBlank()) ? msg : MarketplaceAuthManager.OFFLINE_SESSION_REQUIRED_NOTICE;
		}
		if (cur instanceof ApiStatusException apiEx) {
			int code = apiEx.getStatusCode();
			if (code == 429) {
				return "Rate limited by SBM server — please wait a moment.";
			}
			if (code == 502 || code == 503 || code == 504) {
				return "SBM server waking up or unavailable (" + compactError(apiEx) + ")";
			}
			if (code >= 400 && code < 500) {
				String msg = apiEx.getMessage();
				if (msg == null || msg.isBlank()) {
					return "HTTP " + code;
				}
				return msg.length() > 160 ? msg.substring(0, 157) + "..." : msg;
			}
			return "Server error (" + compactError(apiEx) + ")";
		}
		if (cur instanceof IllegalStateException || cur instanceof IllegalArgumentException) {
			return compactError(cur);
		}
		return "Offline / Network unreachable (" + compactError(cur) + ")";
	}

	private static String compactError(Throwable t) {
		String msg = t.getMessage();
		if (msg == null || msg.isBlank()) return t.getClass().getSimpleName();
		return msg.length() > 70 ? msg.substring(0, 67) + "..." : msg;
	}
}
