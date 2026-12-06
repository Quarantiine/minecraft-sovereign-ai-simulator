package com.example.marketplace;

import com.example.ExampleMod;
import com.example.config.SovereignServerConfig;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Server-side administrator kill switches and safety limits for Blueprint Marketplace (SBM) imports.
 *
 * <p>Persists to {@code config/sovereign-sim/marketplace_server.json} so SMP owners and modpack curators can
 * disable marketplace imports, cap imported block counts, or enforce per-player import cooldowns without
 * modifying mod JARs.
 */
public final class MarketplaceServerConfig {

	public static final Path DEFAULT_CONFIG_PATH = Path.of("config", "sovereign-sim", "marketplace_server.json");

	public static final int MIN_IMPORT_BLOCKS_LIMIT = MarketplaceConfig.MIN_PUBLISH_BLOCKS;
	public static final int MAX_IMPORT_BLOCKS_LIMIT = MarketplaceConfig.MAX_BLOCKS;
	public static final int MAX_IMPORT_COOLDOWN_SECONDS = 86_400;

	private static final List<SovereignServerConfig.KeyMetadata> KEY_METADATA = List.of(
		new SovereignServerConfig.KeyMetadata("allowCloudMarketplaceImports", "Marketplace", true, 0, 1, "true", "Allow players to import Blueprint Marketplace builds onto this server."),
		new SovereignServerConfig.KeyMetadata("maxServerImportBlocks", "Marketplace", false, MIN_IMPORT_BLOCKS_LIMIT, MAX_IMPORT_BLOCKS_LIMIT, String.valueOf(MAX_IMPORT_BLOCKS_LIMIT), "Maximum block count allowed per imported Marketplace blueprint."),
		new SovereignServerConfig.KeyMetadata("importCooldownSeconds", "Marketplace", false, 0, MAX_IMPORT_COOLDOWN_SECONDS, "0", "Minimum seconds a player must wait between Marketplace imports (0 = none).")
	);

	private static final MarketplaceServerConfig INSTANCE = new MarketplaceServerConfig();

	private volatile boolean allowCloudMarketplaceImports = true;
	private volatile int maxServerImportBlocks = MarketplaceConfig.MAX_BLOCKS;
	private volatile int importCooldownSeconds = 0;
	private volatile Path activePath = DEFAULT_CONFIG_PATH;

	private MarketplaceServerConfig() {}

	public static MarketplaceServerConfig getInstance() {
		return INSTANCE;
	}

	public boolean isAllowCloudMarketplaceImports() {
		return this.allowCloudMarketplaceImports;
	}

	public int getMaxServerImportBlocks() {
		return this.maxServerImportBlocks;
	}

	public int getImportCooldownSeconds() {
		return this.importCooldownSeconds;
	}

	public synchronized void resetToDefaults() {
		this.allowCloudMarketplaceImports = true;
		this.maxServerImportBlocks = MarketplaceConfig.MAX_BLOCKS;
		this.importCooldownSeconds = 0;
	}

	public synchronized void updateValues(boolean allowImports, int maxBlocks, int cooldownSeconds) {
		this.allowCloudMarketplaceImports = allowImports;
		this.maxServerImportBlocks = clamp(maxBlocks, MIN_IMPORT_BLOCKS_LIMIT, MAX_IMPORT_BLOCKS_LIMIT);
		this.importCooldownSeconds = clamp(cooldownSeconds, 0, MAX_IMPORT_COOLDOWN_SECONDS);
	}

	public synchronized void reload() {
		loadOrCreate(this.activePath);
	}

	/**
	 * Loads server configuration from the default {@code config/sovereign-sim/marketplace_server.json} path,
	 * creating it with safe defaults if it does not yet exist.
	 */
	public synchronized void loadOrCreate() {
		loadOrCreate(DEFAULT_CONFIG_PATH);
	}

	public synchronized void loadOrCreate(Path path) {
		resetToDefaults();
		this.activePath = path != null ? path : DEFAULT_CONFIG_PATH;
		if (path == null) {
			return;
		}
		if (!Files.isRegularFile(path)) {
			saveQuietly(path);
			return;
		}
		try {
			String raw = Files.readString(path, StandardCharsets.UTF_8);
			JsonObject obj = JsonParser.parseString(raw).getAsJsonObject();
			boolean allow = !obj.has("allowCloudMarketplaceImports") || obj.get("allowCloudMarketplaceImports").getAsBoolean();
			int maxBlocks = obj.has("maxServerImportBlocks")
				? obj.get("maxServerImportBlocks").getAsInt()
				: MarketplaceConfig.MAX_BLOCKS;
			int cooldown = obj.has("importCooldownSeconds")
				? obj.get("importCooldownSeconds").getAsInt()
				: 0;
			updateValues(allow, maxBlocks, cooldown);
		} catch (Exception e) {
			ExampleMod.LOGGER.warn("Failed to parse {}, falling back to defaults: {}", path, e.getMessage());
			resetToDefaults();
		}
	}

	public Path getActivePath() {
		return this.activePath;
	}

	public synchronized void save() throws IOException {
		save(this.activePath);
	}

	public synchronized void save(Path path) throws IOException {
		if (path == null) return;
		if (path.getParent() != null) {
			Files.createDirectories(path.getParent());
		}
		JsonObject obj = new JsonObject();
		obj.addProperty("allowCloudMarketplaceImports", this.allowCloudMarketplaceImports);
		obj.addProperty("maxServerImportBlocks", this.maxServerImportBlocks);
		obj.addProperty("importCooldownSeconds", this.importCooldownSeconds);
		Files.writeString(path, BlueprintJsonCodec.PRETTY_GSON.toJson(obj), StandardCharsets.UTF_8);
	}

	public synchronized String setByKey(String key, String rawValue) {
		if (key == null || key.isBlank() || rawValue == null || rawValue.isBlank()) {
			throw new IllegalArgumentException("Key and value are required.");
		}
		String normalized = key.trim().toLowerCase(Locale.ROOT);
		switch (normalized) {
			case "allowcloudmarketplaceimports" -> {
				updateValues(SovereignServerConfig.parseBool(rawValue), this.maxServerImportBlocks, this.importCooldownSeconds);
				return String.valueOf(this.allowCloudMarketplaceImports);
			}
			case "maxserverimportblocks" -> {
				updateValues(this.allowCloudMarketplaceImports, SovereignServerConfig.parseInt(rawValue), this.importCooldownSeconds);
				return String.valueOf(this.maxServerImportBlocks);
			}
			case "importcooldownseconds" -> {
				updateValues(this.allowCloudMarketplaceImports, this.maxServerImportBlocks, SovereignServerConfig.parseInt(rawValue));
				return String.valueOf(this.importCooldownSeconds);
			}
			default -> throw new IllegalArgumentException("Unknown marketplace config key: " + key);
		}
	}

	public Map<String, String> describeAll() {
		Map<String, String> out = new LinkedHashMap<>();
		out.put("allowCloudMarketplaceImports", String.valueOf(this.allowCloudMarketplaceImports));
		out.put("maxServerImportBlocks", String.valueOf(this.maxServerImportBlocks));
		out.put("importCooldownSeconds", String.valueOf(this.importCooldownSeconds));
		return out;
	}

	public static List<SovereignServerConfig.KeyMetadata> getAllKeyMetadata() {
		return KEY_METADATA;
	}

	public static SovereignServerConfig.KeyMetadata getKeyMetadata(String key) {
		if (key == null || key.isBlank()) {
			return null;
		}
		String normalized = key.trim().toLowerCase(Locale.ROOT);
		for (SovereignServerConfig.KeyMetadata meta : KEY_METADATA) {
			if (meta.key().toLowerCase(Locale.ROOT).equals(normalized)) {
				return meta;
			}
		}
		return null;
	}

	private void saveQuietly(Path path) {
		try {
			save(path);
		} catch (Exception e) {
			ExampleMod.LOGGER.warn("Could not write default {}: {}", path, e.getMessage());
		}
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}
}
