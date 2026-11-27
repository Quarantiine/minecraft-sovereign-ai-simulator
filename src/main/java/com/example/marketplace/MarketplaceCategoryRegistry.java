package com.example.marketplace;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Curated database-driven category and tag registry for SBM.
 * Initializes instantaneously from the bundled offline taxonomy resource, and merges live Neon updates
 * once per game session when online without breaking on unseen slugs.
 */
public final class MarketplaceCategoryRegistry {

	private static final String BUNDLED_RESOURCE_PATH = "/assets/modid-mmcli-agent-modding/marketplace/categories.json";
	private static final Gson GSON = new Gson();
	private static final MarketplaceCategoryRegistry INSTANCE = new MarketplaceCategoryRegistry();

	private final Map<String, MarketplaceCategory> categories = Collections.synchronizedMap(new LinkedHashMap<>());
	private volatile boolean remoteSynced = false;

	private MarketplaceCategoryRegistry() {
		loadBundledDefaults();
	}

	public static MarketplaceCategoryRegistry getInstance() {
		return INSTANCE;
	}

	/**
	 * Reloads the bundled curated starter taxonomy JSON packaged inside the mod resources.
	 */
	public synchronized void loadBundledDefaults() {
		this.categories.clear();
		try (InputStream stream = MarketplaceCategoryRegistry.class.getResourceAsStream(BUNDLED_RESOURCE_PATH)) {
			if (stream == null) {
				seedFallbackHardcoded();
				return;
			}
			try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
				JsonObject root = GSON.fromJson(reader, JsonObject.class);
				if (root != null && root.has("categories") && root.get("categories").isJsonArray()) {
					parseAndStore(root.getAsJsonArray("categories"));
				}
			}
		} catch (Exception e) {
			System.err.println("[MarketplaceCategoryRegistry] Failed to load bundled categories.json: " + e.getMessage());
			seedFallbackHardcoded();
		}
		if (this.categories.isEmpty()) {
			seedFallbackHardcoded();
		}
		this.remoteSynced = false;
	}

	private void seedFallbackHardcoded() {
		registerLocal(new MarketplaceCategory("castle", "Castle", "Defense & Military", 10, true));
		registerLocal(new MarketplaceCategory("watchtower", "Watchtower", "Defense & Military", 30, true));
		registerLocal(new MarketplaceCategory("cottage", "Cottage", "Towns & Housing", 120, true));
		registerLocal(new MarketplaceCategory("bridge", "Bridge", "Marine & Travel", 210, true));
		registerLocal(new MarketplaceCategory("medieval", "Medieval", "Styles & Landmarks", 510, true));
	}

	private void parseAndStore(JsonArray arr) {
		List<MarketplaceCategory> parsed = new ArrayList<>();
		for (JsonElement elem : arr) {
			if (!elem.isJsonObject()) continue;
			JsonObject obj = elem.getAsJsonObject();
			String slug = getString(obj, "slug", "");
			if (slug.isBlank()) continue;
			String display = getString(obj, "displayName", getString(obj, "display_name", ""));
			String group = getString(obj, "groupName", getString(obj, "group_name", "General"));
			int sortOrder = obj.has("sortOrder") ? obj.get("sortOrder").getAsInt()
				: (obj.has("sort_order") ? obj.get("sort_order").getAsInt() : 100);
			boolean active = !obj.has("active") ? (!obj.has("is_active") || obj.get("is_active").getAsBoolean())
				: obj.get("active").getAsBoolean();
			parsed.add(new MarketplaceCategory(slug, display, group, sortOrder, active));
		}
		parsed.sort(Comparator.comparingInt(MarketplaceCategory::sortOrder).thenComparing(MarketplaceCategory::displayName));
		for (MarketplaceCategory cat : parsed) {
			registerLocal(cat);
		}
	}

	private void registerLocal(MarketplaceCategory cat) {
		this.categories.put(cat.slug(), cat);
	}

	/**
	 * Replaces the in-memory category catalog with the authoritative active list fetched from Neon.
	 */
	public synchronized void setRemoteCategories(List<MarketplaceCategory> remoteList) {
		if (remoteList == null || remoteList.isEmpty()) {
			return;
		}
		List<MarketplaceCategory> sorted = new ArrayList<>(remoteList);
		sorted.sort(Comparator.comparingInt(MarketplaceCategory::sortOrder).thenComparing(MarketplaceCategory::displayName));
		this.categories.clear();
		for (MarketplaceCategory cat : sorted) {
			if (!cat.slug().isBlank()) {
				this.categories.put(cat.slug(), cat);
			}
		}
		this.remoteSynced = true;
	}

	public boolean isRemoteSynced() {
		return this.remoteSynced;
	}

	public synchronized List<MarketplaceCategory> getAllCategories() {
		return List.copyOf(this.categories.values());
	}

	public synchronized List<MarketplaceCategory> getActiveCategories() {
		List<MarketplaceCategory> result = new ArrayList<>();
		for (MarketplaceCategory cat : this.categories.values()) {
			if (cat.active()) {
				result.add(cat);
			}
		}
		return result;
	}

	public synchronized List<MarketplaceCategory> searchActive(String query) {
		if (query == null || query.isBlank()) {
			return getActiveCategories();
		}
		String needle = query.trim().toLowerCase(Locale.ROOT);
		List<MarketplaceCategory> result = new ArrayList<>();
		for (MarketplaceCategory cat : this.categories.values()) {
			if (!cat.active()) continue;
			if (cat.displayName().toLowerCase(Locale.ROOT).contains(needle)
				|| cat.slug().contains(needle)
				|| cat.groupName().toLowerCase(Locale.ROOT).contains(needle)) {
				result.add(cat);
			}
		}
		return result;
	}

	public synchronized boolean isActiveSlug(String slug) {
		if (slug == null || slug.isBlank()) return false;
		MarketplaceCategory cat = this.categories.get(slug.trim().toLowerCase(Locale.ROOT));
		return cat != null && cat.active();
	}

	/**
	 * Resolves human display name for a curated slug, safely formatting unseen remote slugs
	 * so older or offline clients never crash or show raw keys.
	 */
	public synchronized String getDisplayName(String slug) {
		if (slug == null || slug.isBlank()) return "All";
		String clean = slug.trim().toLowerCase(Locale.ROOT);
		MarketplaceCategory cat = this.categories.get(clean);
		return cat != null ? cat.displayName() : MarketplaceCategory.formatFallbackDisplayName(clean);
	}

	private static String getString(JsonObject obj, String key, String fallback) {
		return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : fallback;
	}
}
