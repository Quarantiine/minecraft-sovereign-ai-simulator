package com.example.client.gui;

import com.example.barrier.ProtectedStorageManager;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

/**
 * Local client persistence and management for user-created Chest Item Filter presets,
 * stored at {@code <runDir>/config/sovereign-chest-presets.json} so custom sorting templates
 * persist cleanly across all singleplayer worlds and multiplayer servers.
 */
public final class ClientChestPresetManager {

	private static final String CONFIG_DIR = "config";
	private static final String CONFIG_FILE = "sovereign-chest-presets.json";
	private static final String KEY_PRESETS = "presets";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static final int MAX_PRESET_NAME_LENGTH = 28;
	public static final int MAX_CUSTOM_PRESETS = 64;

	private static final Set<String> RESERVED_BUILTIN_NAMES = Set.of(
		"ores", "stone", "wood", "tools", "food"
	);

	public enum SaveStatus {
		SAVED,
		UPDATED,
		EMPTY_TITLE,
		RESERVED_NAME,
		EMPTY_ITEMS
	}

	public record ChestPreset(String name, List<Identifier> items) {
		public ChestPreset {
			name = name == null ? "" : name;
			items = items == null ? List.of() : List.copyOf(items);
		}
	}

	public record SaveResult(SaveStatus status, ChestPreset preset) {}

	private static final List<ChestPreset> presets = new ArrayList<>();
	private static boolean loaded = false;
	private static Path loadedRunDir = null;

	private ClientChestPresetManager() {}

	public static Path resolveDefaultRunDir() {
		try {
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc != null && mc.runDirectory != null) {
				return mc.runDirectory.toPath();
			}
		} catch (Throwable ignored) {}
		return null;
	}

	public static String normalizeTitle(String rawTitle) {
		if (rawTitle == null) return "";
		String collapsed = rawTitle.trim().replaceAll("\\s+", " ");
		if (collapsed.length() > MAX_PRESET_NAME_LENGTH) {
			collapsed = collapsed.substring(0, MAX_PRESET_NAME_LENGTH).trim();
		}
		return collapsed;
	}

	public static boolean isReservedBuiltinName(String rawTitle) {
		String norm = normalizeTitle(rawTitle);
		return !norm.isEmpty() && RESERVED_BUILTIN_NAMES.contains(norm.toLowerCase(Locale.ROOT));
	}

	public static List<Identifier> sanitizeItems(Collection<Identifier> rawItems) {
		if (rawItems == null || rawItems.isEmpty()) return List.of();
		Set<Identifier> clean = new LinkedHashSet<>();
		for (Identifier id : rawItems) {
			if (id == null) continue;
			if ("minecraft".equals(id.getNamespace()) && "air".equals(id.getPath())) continue;
			clean.add(id);
			if (clean.size() >= ProtectedStorageManager.MAX_FILTER_ITEMS_PER_CONTAINER) {
				break;
			}
		}
		return List.copyOf(clean);
	}

	public static synchronized void ensureLoaded(Path runDir) {
		if (runDir == null) return;
		if (loaded && runDir.equals(loadedRunDir)) {
			return;
		}
		presets.clear();
		Path configPath = resolveConfigPath(runDir);
		if (Files.isRegularFile(configPath)) {
			try {
				String raw = Files.readString(configPath, StandardCharsets.UTF_8);
				JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
				if (root != null && root.has(KEY_PRESETS) && root.get(KEY_PRESETS).isJsonArray()) {
					Set<String> seenNamesLower = new LinkedHashSet<>();
					JsonArray arr = root.getAsJsonArray(KEY_PRESETS);
					for (JsonElement el : arr) {
						if (!el.isJsonObject()) continue;
						JsonObject obj = el.getAsJsonObject();
						String name = obj.has("name") && obj.get("name").isJsonPrimitive()
							? normalizeTitle(obj.get("name").getAsString())
							: "";
						if (name.isEmpty() || isReservedBuiltinName(name)) continue;
						String lower = name.toLowerCase(Locale.ROOT);
						if (!seenNamesLower.add(lower)) continue;

						List<Identifier> parsedItems = new ArrayList<>();
						if (obj.has("items") && obj.get("items").isJsonArray()) {
							for (JsonElement itemEl : obj.getAsJsonArray("items")) {
								if (!itemEl.isJsonPrimitive()) continue;
								Identifier parsed = Identifier.tryParse(itemEl.getAsString());
								if (parsed != null) {
									parsedItems.add(parsed);
								}
							}
						}
						List<Identifier> sanitized = sanitizeItems(parsedItems);
						if (!sanitized.isEmpty()) {
							presets.add(new ChestPreset(name, sanitized));
							if (presets.size() >= MAX_CUSTOM_PRESETS) {
								break;
							}
						}
					}
				}
			} catch (Exception ignored) {
				// Keep empty/clean list if file is malformed
			}
		}
		loadedRunDir = runDir;
		loaded = true;
	}

	public static synchronized List<ChestPreset> getPresets() {
		return getPresets(resolveDefaultRunDir());
	}

	public static synchronized List<ChestPreset> getPresets(Path runDir) {
		ensureLoaded(runDir);
		return Collections.unmodifiableList(new ArrayList<>(presets));
	}

	public static synchronized List<ChestPreset> searchPresets(String rawQuery) {
		return searchPresets(rawQuery, resolveDefaultRunDir());
	}

	/**
	 * Filters saved custom presets using multi-token case-insensitive matching against each
	 * preset's title as well as every included item's registry ID and display name.
	 */
	public static synchronized List<ChestPreset> searchPresets(String rawQuery, Path runDir) {
		List<ChestPreset> all = getPresets(runDir);
		if (rawQuery == null || rawQuery.trim().isEmpty()) {
			return all;
		}
		String[] tokens = rawQuery.trim().toLowerCase(Locale.ROOT).split("\\s+");
		List<ChestPreset> matched = new ArrayList<>();
		for (ChestPreset preset : all) {
			if (matchesSearch(preset, tokens)) {
				matched.add(preset);
			}
		}
		return Collections.unmodifiableList(matched);
	}

	public static boolean matchesSearch(ChestPreset preset, String rawQuery) {
		if (preset == null) return false;
		if (rawQuery == null || rawQuery.trim().isEmpty()) return true;
		String[] tokens = rawQuery.trim().toLowerCase(Locale.ROOT).split("\\s+");
		return matchesSearch(preset, tokens);
	}

	private static boolean matchesSearch(ChestPreset preset, String[] tokens) {
		if (preset == null) return false;
		StringBuilder haystack = new StringBuilder();
		haystack.append(preset.name().toLowerCase(Locale.ROOT));
		for (Identifier id : preset.items()) {
			if (id == null) continue;
			haystack.append(' ').append(id.toString().toLowerCase(Locale.ROOT));
			haystack.append(' ').append(id.getPath().replace('_', ' ').toLowerCase(Locale.ROOT));
			try {
				if (Registries.ITEM.containsId(id)) {
					haystack.append(' ').append(Registries.ITEM.get(id).getName().getString().toLowerCase(Locale.ROOT));
				}
			} catch (Throwable ignored) {
				// Isolated headless test environment without bootstrapped Registries
			}
		}
		String combined = haystack.toString();
		for (String token : tokens) {
			if (!token.isEmpty() && !combined.contains(token)) {
				return false;
			}
		}
		return true;
	}

	public static synchronized ChestPreset findPreset(String rawTitle) {
		return findPreset(rawTitle, resolveDefaultRunDir());
	}

	public static synchronized ChestPreset findPreset(String rawTitle, Path runDir) {
		ensureLoaded(runDir);
		String norm = normalizeTitle(rawTitle);
		if (norm.isEmpty()) return null;
		String targetLower = norm.toLowerCase(Locale.ROOT);
		for (ChestPreset preset : presets) {
			if (preset.name().toLowerCase(Locale.ROOT).equals(targetLower)) {
				return preset;
			}
		}
		return null;
	}

	public static synchronized SaveResult savePreset(String rawTitle, Collection<Identifier> rawItems) {
		return savePreset(rawTitle, rawItems, resolveDefaultRunDir());
	}

	public static synchronized SaveResult savePreset(String rawTitle, Collection<Identifier> rawItems, Path runDir) {
		ensureLoaded(runDir);
		String title = normalizeTitle(rawTitle);
		if (title.isEmpty()) {
			return new SaveResult(SaveStatus.EMPTY_TITLE, null);
		}
		if (isReservedBuiltinName(title)) {
			return new SaveResult(SaveStatus.RESERVED_NAME, null);
		}
		List<Identifier> cleanItems = sanitizeItems(rawItems);
		if (cleanItems.isEmpty()) {
			return new SaveResult(SaveStatus.EMPTY_ITEMS, null);
		}

		String lower = title.toLowerCase(Locale.ROOT);
		boolean existed = false;
		for (int i = presets.size() - 1; i >= 0; i--) {
			if (presets.get(i).name().toLowerCase(Locale.ROOT).equals(lower)) {
				presets.remove(i);
				existed = true;
			}
		}

		ChestPreset created = new ChestPreset(title, cleanItems);
		presets.add(0, created);
		while (presets.size() > MAX_CUSTOM_PRESETS) {
			presets.remove(presets.size() - 1);
		}
		loadedRunDir = runDir;
		loaded = true;
		save(runDir);
		return new SaveResult(existed ? SaveStatus.UPDATED : SaveStatus.SAVED, created);
	}

	public static synchronized boolean deletePreset(String rawTitle) {
		return deletePreset(rawTitle, resolveDefaultRunDir());
	}

	public static synchronized boolean deletePreset(String rawTitle, Path runDir) {
		ensureLoaded(runDir);
		String norm = normalizeTitle(rawTitle);
		if (norm.isEmpty()) return false;
		String lower = norm.toLowerCase(Locale.ROOT);
		boolean removed = presets.removeIf(p -> p.name().toLowerCase(Locale.ROOT).equals(lower));
		if (removed) {
			save(runDir);
		}
		return removed;
	}

	/**
	 * Returns true when every available (registered) item in {@code preset} is currently present
	 * in {@code selectedItems} (with at least one valid item present).
	 */
	public static boolean isPresetApplied(ChestPreset preset, Collection<Identifier> selectedItems) {
		if (preset == null || preset.items().isEmpty() || selectedItems == null || selectedItems.isEmpty()) {
			return false;
		}
		int validCount = 0;
		for (Identifier id : preset.items()) {
			if (id == null) continue;
			boolean inRegistry;
			try {
				inRegistry = Registries.ITEM.size() == 0 || Registries.ITEM.containsId(id);
			} catch (Throwable ignored) {
				// Isolated headless unit test environment without bootstrapped Registries
				inRegistry = true;
			}
			if (!inRegistry) {
				continue;
			}
			validCount++;
			if (!selectedItems.contains(id)) {
				return false;
			}
		}
		return validCount > 0;
	}

	/**
	 * Resolves which item IDs in a saved preset are valid & unloaded-safe in the running registry,
	 * adding them into {@code targetSelection} up to {@link ProtectedStorageManager#MAX_FILTER_ITEMS_PER_CONTAINER}.
	 *
	 * @return Array {@code [addedCount, skippedMissingModCount, cappedCount]}.
	 */
	public static int[] mergePresetIntoSelection(ChestPreset preset, Set<Identifier> targetSelection) {
		if (preset == null || targetSelection == null) {
			return new int[] { 0, 0, 0 };
		}
		int added = 0;
		int missing = 0;
		int capped = 0;
		for (Identifier id : preset.items()) {
			if (id == null) continue;
			boolean inRegistry;
			try {
				inRegistry = Registries.ITEM.size() == 0 || Registries.ITEM.containsId(id);
			} catch (Throwable ignored) {
				// Isolated unit test environment without bootstrapped Registries
				inRegistry = true;
			}
			if (!inRegistry) {
				missing++;
				continue;
			}
			if (targetSelection.contains(id)) {
				continue;
			}
			if (targetSelection.size() >= ProtectedStorageManager.MAX_FILTER_ITEMS_PER_CONTAINER) {
				capped++;
				continue;
			}
			if (targetSelection.add(id)) {
				added++;
			}
		}
		return new int[] { added, missing, capped };
	}

	public static synchronized void resetForTesting() {
		presets.clear();
		loaded = false;
		loadedRunDir = null;
	}

	private static Path resolveConfigPath(Path runDir) {
		return runDir.resolve(CONFIG_DIR).resolve(CONFIG_FILE);
	}

	private static void save(Path runDir) {
		if (runDir == null) return;
		try {
			Path configPath = resolveConfigPath(runDir);
			Files.createDirectories(configPath.getParent());
			JsonObject root = new JsonObject();
			JsonArray arr = new JsonArray();
			for (ChestPreset preset : presets) {
				JsonObject obj = new JsonObject();
				obj.addProperty("name", preset.name());
				JsonArray itemsArr = new JsonArray();
				for (Identifier id : preset.items()) {
					itemsArr.add(id.toString());
				}
				obj.add("items", itemsArr);
				arr.add(obj);
			}
			root.add(KEY_PRESETS, arr);
			Files.writeString(configPath, GSON.toJson(root), StandardCharsets.UTF_8);
		} catch (Exception ignored) {}
	}
}
