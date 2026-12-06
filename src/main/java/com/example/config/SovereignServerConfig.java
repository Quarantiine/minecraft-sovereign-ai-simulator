package com.example.config;

import com.example.ExampleMod;
import com.example.marketplace.BlueprintJsonCodec;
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
 * Server-side administrator configuration for gameplay balance, performance caps,
 * PvP rival-targeting policy, grief prevention, and world protection.
 *
 * <p>Persists to {@code config/sovereign-sim/server_config.json} so SMP owners and
 * modpack authors can tune every major capability without rebuilding the mod. All
 * defaults preserve standard singleplayer gameplay out of the box.
 */
public final class SovereignServerConfig {

	public static final Path DEFAULT_CONFIG_PATH = Path.of("config", "sovereign-sim", "server_config.json");

	public static final int MAX_MINIONS_PER_PLAYER_LIMIT = 512;
	public static final int MAX_MINIONS_SERVER_WIDE_LIMIT = 4096;
	public static final int MAX_SESSIONS_PER_PLAYER_LIMIT = 64;
	public static final int MAX_BARRIERS_PER_PLAYER_LIMIT = 64;
	public static final int MIN_AREA_DIMENSION = 8;
	public static final int MAX_AREA_DIMENSION_LIMIT = 64;
	public static final int MIN_AREA_HEIGHT = 8;
	public static final int MAX_AREA_HEIGHT_LIMIT = 96;
	public static final int MIN_AREA_VOLUME = 64;
	public static final int MAX_AREA_VOLUME_LIMIT = 393_216;

	public record Snapshot(
		boolean allowPlayerAndMinionPvp,
		boolean respectVanillaTeamAlliances,
		boolean allowAttackingOfflinePlayerMinions,
		boolean allowAttackingRivalBuilders,
		boolean notifyDefendingCommanderOnRaid,
		int maxMinionsPerPlayer,
		int maxMinionsServerWide,
		int maxActiveSessionsPerPlayer,
		int maxBarriersPerPlayer,
		int maxAreaDimension,
		int maxAreaHeight,
		int maxAreaVolume,
		boolean allowBuildFlight,
		boolean allowMineFlight,
		boolean allowDesignFlight,
		boolean allowAreaMining,
		boolean allowAreaBuilding,
		boolean allowMobRecruitment,
		boolean allowTntProjectiles,
		boolean allowFrostGrenadeTerrainGrief,
		boolean allowBarriers,
		boolean allowCrossDimensionFollow,
		boolean respectLandClaimProtection
	) {
		public static Snapshot defaults() {
			return new Snapshot(
				true, true, true, true, true,
				0, 0, 0, 0,
				MAX_AREA_DIMENSION_LIMIT, MAX_AREA_HEIGHT_LIMIT, MAX_AREA_VOLUME_LIMIT,
				true, true, true, true, true, true, true, true, true, true, true
			);
		}
	}

	public record KeyMetadata(
		String key,
		String category,
		boolean isBoolean,
		int min,
		int max,
		String defaultValue,
		String description
	) {
		public String formatRangeHint() {
			if (this.isBoolean) {
				return "true/false (default: " + this.defaultValue + ")";
			}
			if (this.min == 0 && (this.key.startsWith("maxMinions") || this.key.startsWith("maxActive") || this.key.startsWith("maxBarriers"))) {
				return this.min + ".." + this.max + " (0 = unlimited, default: " + this.defaultValue + ")";
			}
			if (this.min == 0 && "importCooldownSeconds".equals(this.key)) {
				return this.min + ".." + this.max + " (0 = none, default: " + this.defaultValue + ")";
			}
			return this.min + ".." + this.max + " (default: " + this.defaultValue + ")";
		}
	}

	private static final List<KeyMetadata> KEY_METADATA = List.of(
		new KeyMetadata("allowPlayerAndMinionPvp", "PvP", true, 0, 1, "true", "Master toggle for player-vs-player and minion-vs-rival PvP targeting."),
		new KeyMetadata("respectVanillaTeamAlliances", "PvP", true, 0, 1, "true", "Protect players/minions sharing a vanilla scoreboard /team from targeting each other."),
		new KeyMetadata("allowAttackingOfflinePlayerMinions", "PvP", true, 0, 1, "true", "Allow opted-in rivals to attack parked minions belonging to offline owners."),
		new KeyMetadata("allowAttackingRivalBuilders", "PvP", true, 0, 1, "true", "Allow opted-in rivals to damage targeted enemies' Builder minions."),
		new KeyMetadata("notifyDefendingCommanderOnRaid", "PvP", true, 0, 1, "true", "Send rate-limited chat alerts to commanders when rivals attack them or their minions."),
		new KeyMetadata("maxMinionsPerPlayer", "Caps", false, 0, MAX_MINIONS_PER_PLAYER_LIMIT, "0", "Maximum loaded minions per player (0 = unlimited)."),
		new KeyMetadata("maxMinionsServerWide", "Caps", false, 0, MAX_MINIONS_SERVER_WIDE_LIMIT, "0", "Maximum loaded minions across the entire server (0 = unlimited)."),
		new KeyMetadata("maxActiveSessionsPerPlayer", "Caps", false, 0, MAX_SESSIONS_PER_PLAYER_LIMIT, "0", "Maximum concurrent build/mine sessions per player (0 = unlimited)."),
		new KeyMetadata("maxBarriersPerPlayer", "Caps", false, 0, MAX_BARRIERS_PER_PLAYER_LIMIT, "0", "Maximum Sovereign Barrier zones per player (0 = unlimited)."),
		new KeyMetadata("maxAreaDimension", "Area", false, MIN_AREA_DIMENSION, MAX_AREA_DIMENSION_LIMIT, String.valueOf(MAX_AREA_DIMENSION_LIMIT), "Maximum X/Z width of Build/Mine/Design selections."),
		new KeyMetadata("maxAreaHeight", "Area", false, MIN_AREA_HEIGHT, MAX_AREA_HEIGHT_LIMIT, String.valueOf(MAX_AREA_HEIGHT_LIMIT), "Maximum vertical height of Build/Mine/Design selections."),
		new KeyMetadata("maxAreaVolume", "Area", false, MIN_AREA_VOLUME, MAX_AREA_VOLUME_LIMIT, String.valueOf(MAX_AREA_VOLUME_LIMIT), "Maximum total block volume of Build/Mine/Design selections."),
		new KeyMetadata("allowBuildFlight", "Capabilities", true, 0, 1, "true", "Allow Survival scepter flight while using Build mode."),
		new KeyMetadata("allowMineFlight", "Capabilities", true, 0, 1, "true", "Allow Survival scepter flight while using Mine mode."),
		new KeyMetadata("allowDesignFlight", "Capabilities", true, 0, 1, "true", "Allow Survival scepter flight while using Design capture mode."),
		new KeyMetadata("allowAreaMining", "Capabilities", true, 0, 1, "true", "Allow Area Mine / Quarry demolition jobs."),
		new KeyMetadata("allowAreaBuilding", "Capabilities", true, 0, 1, "true", "Allow Area Fill / Blueprint construction jobs."),
		new KeyMetadata("allowMobRecruitment", "Capabilities", true, 0, 1, "true", "Allow recruiting minions from villagers or spawn eggs."),
		new KeyMetadata("allowTntProjectiles", "Protection", true, 0, 1, "true", "Allow player TNT Sticks and minion-thrown TNT projectiles."),
		new KeyMetadata("allowFrostGrenadeTerrainGrief", "Protection", true, 0, 1, "true", "Allow Frost Grenades to freeze/place ice on unprotected terrain."),
		new KeyMetadata("allowBarriers", "Protection", true, 0, 1, "true", "Allow creating and using Sovereign Barrier protection zones."),
		new KeyMetadata("allowCrossDimensionFollow", "Capabilities", true, 0, 1, "true", "Allow minions to follow commanders through portals across dimensions."),
		new KeyMetadata("respectLandClaimProtection", "Protection", true, 0, 1, "true", "Honor server spawn protection and Fabric land-claim block hooks for minions and projectiles.")
	);

	private static final SovereignServerConfig INSTANCE = new SovereignServerConfig();

	private volatile Snapshot snapshot = Snapshot.defaults();
	private volatile Path activePath = DEFAULT_CONFIG_PATH;

	private SovereignServerConfig() {}

	public static SovereignServerConfig getInstance() {
		return INSTANCE;
	}

	public Snapshot getSnapshot() {
		return this.snapshot;
	}

	public Path getActivePath() {
		return this.activePath;
	}

	public boolean isAllowPlayerAndMinionPvp() { return this.snapshot.allowPlayerAndMinionPvp(); }
	public boolean isRespectVanillaTeamAlliances() { return this.snapshot.respectVanillaTeamAlliances(); }
	public boolean isAllowAttackingOfflinePlayerMinions() { return this.snapshot.allowAttackingOfflinePlayerMinions(); }
	public boolean isAllowAttackingRivalBuilders() { return this.snapshot.allowAttackingRivalBuilders(); }
	public boolean isNotifyDefendingCommanderOnRaid() { return this.snapshot.notifyDefendingCommanderOnRaid(); }
	public int getMaxMinionsPerPlayer() { return this.snapshot.maxMinionsPerPlayer(); }
	public int getMaxMinionsServerWide() { return this.snapshot.maxMinionsServerWide(); }
	public int getMaxActiveSessionsPerPlayer() { return this.snapshot.maxActiveSessionsPerPlayer(); }
	public int getMaxBarriersPerPlayer() { return this.snapshot.maxBarriersPerPlayer(); }
	public int getMaxAreaDimension() { return this.snapshot.maxAreaDimension(); }
	public int getMaxAreaHeight() { return this.snapshot.maxAreaHeight(); }
	public int getMaxAreaVolume() { return this.snapshot.maxAreaVolume(); }
	public boolean isAllowBuildFlight() { return this.snapshot.allowBuildFlight(); }
	public boolean isAllowMineFlight() { return this.snapshot.allowMineFlight(); }
	public boolean isAllowDesignFlight() { return this.snapshot.allowDesignFlight(); }
	public boolean isAllowAreaMining() { return this.snapshot.allowAreaMining(); }
	public boolean isAllowAreaBuilding() { return this.snapshot.allowAreaBuilding(); }
	public boolean isAllowMobRecruitment() { return this.snapshot.allowMobRecruitment(); }
	public boolean isAllowTntProjectiles() { return this.snapshot.allowTntProjectiles(); }
	public boolean isAllowFrostGrenadeTerrainGrief() { return this.snapshot.allowFrostGrenadeTerrainGrief(); }
	public boolean isAllowBarriers() { return this.snapshot.allowBarriers(); }
	public boolean isAllowCrossDimensionFollow() { return this.snapshot.allowCrossDimensionFollow(); }
	public boolean isRespectLandClaimProtection() { return this.snapshot.respectLandClaimProtection(); }

	public synchronized void resetToDefaults() {
		this.snapshot = Snapshot.defaults();
	}

	public synchronized void applySnapshot(Snapshot raw) {
		if (raw == null) {
			resetToDefaults();
			return;
		}
		this.snapshot = new Snapshot(
			raw.allowPlayerAndMinionPvp(),
			raw.respectVanillaTeamAlliances(),
			raw.allowAttackingOfflinePlayerMinions(),
			raw.allowAttackingRivalBuilders(),
			raw.notifyDefendingCommanderOnRaid(),
			clamp(raw.maxMinionsPerPlayer(), 0, MAX_MINIONS_PER_PLAYER_LIMIT),
			clamp(raw.maxMinionsServerWide(), 0, MAX_MINIONS_SERVER_WIDE_LIMIT),
			clamp(raw.maxActiveSessionsPerPlayer(), 0, MAX_SESSIONS_PER_PLAYER_LIMIT),
			clamp(raw.maxBarriersPerPlayer(), 0, MAX_BARRIERS_PER_PLAYER_LIMIT),
			clamp(raw.maxAreaDimension(), MIN_AREA_DIMENSION, MAX_AREA_DIMENSION_LIMIT),
			clamp(raw.maxAreaHeight(), MIN_AREA_HEIGHT, MAX_AREA_HEIGHT_LIMIT),
			clamp(raw.maxAreaVolume(), MIN_AREA_VOLUME, MAX_AREA_VOLUME_LIMIT),
			raw.allowBuildFlight(),
			raw.allowMineFlight(),
			raw.allowDesignFlight(),
			raw.allowAreaMining(),
			raw.allowAreaBuilding(),
			raw.allowMobRecruitment(),
			raw.allowTntProjectiles(),
			raw.allowFrostGrenadeTerrainGrief(),
			raw.allowBarriers(),
			raw.allowCrossDimensionFollow(),
			raw.respectLandClaimProtection()
		);
	}

	public synchronized void reload() {
		loadOrCreate(this.activePath);
	}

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
			Snapshot d = Snapshot.defaults();
			applySnapshot(new Snapshot(
				readBool(obj, "allowPlayerAndMinionPvp", d.allowPlayerAndMinionPvp()),
				readBool(obj, "respectVanillaTeamAlliances", d.respectVanillaTeamAlliances()),
				readBool(obj, "allowAttackingOfflinePlayerMinions", d.allowAttackingOfflinePlayerMinions()),
				readBool(obj, "allowAttackingRivalBuilders", d.allowAttackingRivalBuilders()),
				readBool(obj, "notifyDefendingCommanderOnRaid", d.notifyDefendingCommanderOnRaid()),
				readInt(obj, "maxMinionsPerPlayer", d.maxMinionsPerPlayer()),
				readInt(obj, "maxMinionsServerWide", d.maxMinionsServerWide()),
				readInt(obj, "maxActiveSessionsPerPlayer", d.maxActiveSessionsPerPlayer()),
				readInt(obj, "maxBarriersPerPlayer", d.maxBarriersPerPlayer()),
				readInt(obj, "maxAreaDimension", d.maxAreaDimension()),
				readInt(obj, "maxAreaHeight", d.maxAreaHeight()),
				readInt(obj, "maxAreaVolume", d.maxAreaVolume()),
				readBool(obj, "allowBuildFlight", d.allowBuildFlight()),
				readBool(obj, "allowMineFlight", d.allowMineFlight()),
				readBool(obj, "allowDesignFlight", d.allowDesignFlight()),
				readBool(obj, "allowAreaMining", d.allowAreaMining()),
				readBool(obj, "allowAreaBuilding", d.allowAreaBuilding()),
				readBool(obj, "allowMobRecruitment", d.allowMobRecruitment()),
				readBool(obj, "allowTntProjectiles", d.allowTntProjectiles()),
				readBool(obj, "allowFrostGrenadeTerrainGrief", d.allowFrostGrenadeTerrainGrief()),
				readBool(obj, "allowBarriers", d.allowBarriers()),
				readBool(obj, "allowCrossDimensionFollow", d.allowCrossDimensionFollow()),
				readBool(obj, "respectLandClaimProtection", d.respectLandClaimProtection())
			));
		} catch (Exception e) {
			ExampleMod.LOGGER.warn("Failed to parse {}, falling back to defaults: {}", path, e.getMessage());
			resetToDefaults();
		}
		writeAdminReadmeQuietly(path.getParent());
	}

	public synchronized void save() throws IOException {
		save(this.activePath);
	}

	public synchronized void save(Path path) throws IOException {
		if (path == null) return;
		if (path.getParent() != null) {
			Files.createDirectories(path.getParent());
		}
		Snapshot s = this.snapshot;
		JsonObject obj = new JsonObject();
		obj.addProperty("allowPlayerAndMinionPvp", s.allowPlayerAndMinionPvp());
		obj.addProperty("respectVanillaTeamAlliances", s.respectVanillaTeamAlliances());
		obj.addProperty("allowAttackingOfflinePlayerMinions", s.allowAttackingOfflinePlayerMinions());
		obj.addProperty("allowAttackingRivalBuilders", s.allowAttackingRivalBuilders());
		obj.addProperty("notifyDefendingCommanderOnRaid", s.notifyDefendingCommanderOnRaid());
		obj.addProperty("maxMinionsPerPlayer", s.maxMinionsPerPlayer());
		obj.addProperty("maxMinionsServerWide", s.maxMinionsServerWide());
		obj.addProperty("maxActiveSessionsPerPlayer", s.maxActiveSessionsPerPlayer());
		obj.addProperty("maxBarriersPerPlayer", s.maxBarriersPerPlayer());
		obj.addProperty("maxAreaDimension", s.maxAreaDimension());
		obj.addProperty("maxAreaHeight", s.maxAreaHeight());
		obj.addProperty("maxAreaVolume", s.maxAreaVolume());
		obj.addProperty("allowBuildFlight", s.allowBuildFlight());
		obj.addProperty("allowMineFlight", s.allowMineFlight());
		obj.addProperty("allowDesignFlight", s.allowDesignFlight());
		obj.addProperty("allowAreaMining", s.allowAreaMining());
		obj.addProperty("allowAreaBuilding", s.allowAreaBuilding());
		obj.addProperty("allowMobRecruitment", s.allowMobRecruitment());
		obj.addProperty("allowTntProjectiles", s.allowTntProjectiles());
		obj.addProperty("allowFrostGrenadeTerrainGrief", s.allowFrostGrenadeTerrainGrief());
		obj.addProperty("allowBarriers", s.allowBarriers());
		obj.addProperty("allowCrossDimensionFollow", s.allowCrossDimensionFollow());
		obj.addProperty("respectLandClaimProtection", s.respectLandClaimProtection());
		Files.writeString(path, BlueprintJsonCodec.PRETTY_GSON.toJson(obj), StandardCharsets.UTF_8);
		writeAdminReadmeQuietly(path.getParent());
	}

	/**
	 * Updates a single configuration key by name (case-insensitive) from string input.
	 *
	 * @return Human-readable confirmation summary, or throws {@link IllegalArgumentException} on invalid key/value.
	 */
	public synchronized String setByKey(String key, String rawValue) {
		if (key == null || key.isBlank() || rawValue == null || rawValue.isBlank()) {
			throw new IllegalArgumentException("Key and value are required.");
		}
		String normalized = key.trim().toLowerCase(Locale.ROOT);
		Snapshot s = this.snapshot;
		Snapshot updated = switch (normalized) {
			case "allowplayerandminionpvp" -> new Snapshot(parseBool(rawValue), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "respectvanillateamalliances" -> new Snapshot(s.allowPlayerAndMinionPvp(), parseBool(rawValue), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "allowattackingofflineplayerminions" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), parseBool(rawValue), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "allowattackingrivalbuilders" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), parseBool(rawValue), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "notifydefendingcommanderonraid" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), parseBool(rawValue), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "maxminionsperplayer" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), parseInt(rawValue), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "maxminionsserverwide" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), parseInt(rawValue), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "maxactivesessionsperplayer" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), parseInt(rawValue), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "maxbarriersperplayer" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), parseInt(rawValue), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "maxareadimension" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), parseInt(rawValue), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "maxareaheight" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), parseInt(rawValue), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "maxareavolume" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), parseInt(rawValue), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "allowbuildflight" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), parseBool(rawValue), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "allowmineflight" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), parseBool(rawValue), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "allowdesignflight" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), parseBool(rawValue), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "allowareamining" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), parseBool(rawValue), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "allowareabuilding" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), parseBool(rawValue), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "allowmobrecruitment" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), parseBool(rawValue), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "allowtntprojectiles" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), parseBool(rawValue), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "allowfrostgrenadeterraingrief" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), parseBool(rawValue), s.allowBarriers(), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "allowbarriers" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), parseBool(rawValue), s.allowCrossDimensionFollow(), s.respectLandClaimProtection());
			case "allowcrossdimensionfollow" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), parseBool(rawValue), s.respectLandClaimProtection());
			case "respectlandclaimprotection" -> new Snapshot(s.allowPlayerAndMinionPvp(), s.respectVanillaTeamAlliances(), s.allowAttackingOfflinePlayerMinions(), s.allowAttackingRivalBuilders(), s.notifyDefendingCommanderOnRaid(), s.maxMinionsPerPlayer(), s.maxMinionsServerWide(), s.maxActiveSessionsPerPlayer(), s.maxBarriersPerPlayer(), s.maxAreaDimension(), s.maxAreaHeight(), s.maxAreaVolume(), s.allowBuildFlight(), s.allowMineFlight(), s.allowDesignFlight(), s.allowAreaMining(), s.allowAreaBuilding(), s.allowMobRecruitment(), s.allowTntProjectiles(), s.allowFrostGrenadeTerrainGrief(), s.allowBarriers(), s.allowCrossDimensionFollow(), parseBool(rawValue));
			default -> throw new IllegalArgumentException("Unknown config key: " + key);
		};
		applySnapshot(updated);
		return describeAll().getOrDefault(findCanonicalKey(normalized), rawValue);
	}

	public Map<String, String> describeAll() {
		Snapshot s = this.snapshot;
		Map<String, String> out = new LinkedHashMap<>();
		out.put("allowPlayerAndMinionPvp", String.valueOf(s.allowPlayerAndMinionPvp()));
		out.put("respectVanillaTeamAlliances", String.valueOf(s.respectVanillaTeamAlliances()));
		out.put("allowAttackingOfflinePlayerMinions", String.valueOf(s.allowAttackingOfflinePlayerMinions()));
		out.put("allowAttackingRivalBuilders", String.valueOf(s.allowAttackingRivalBuilders()));
		out.put("notifyDefendingCommanderOnRaid", String.valueOf(s.notifyDefendingCommanderOnRaid()));
		out.put("maxMinionsPerPlayer", String.valueOf(s.maxMinionsPerPlayer()));
		out.put("maxMinionsServerWide", String.valueOf(s.maxMinionsServerWide()));
		out.put("maxActiveSessionsPerPlayer", String.valueOf(s.maxActiveSessionsPerPlayer()));
		out.put("maxBarriersPerPlayer", String.valueOf(s.maxBarriersPerPlayer()));
		out.put("maxAreaDimension", String.valueOf(s.maxAreaDimension()));
		out.put("maxAreaHeight", String.valueOf(s.maxAreaHeight()));
		out.put("maxAreaVolume", String.valueOf(s.maxAreaVolume()));
		out.put("allowBuildFlight", String.valueOf(s.allowBuildFlight()));
		out.put("allowMineFlight", String.valueOf(s.allowMineFlight()));
		out.put("allowDesignFlight", String.valueOf(s.allowDesignFlight()));
		out.put("allowAreaMining", String.valueOf(s.allowAreaMining()));
		out.put("allowAreaBuilding", String.valueOf(s.allowAreaBuilding()));
		out.put("allowMobRecruitment", String.valueOf(s.allowMobRecruitment()));
		out.put("allowTntProjectiles", String.valueOf(s.allowTntProjectiles()));
		out.put("allowFrostGrenadeTerrainGrief", String.valueOf(s.allowFrostGrenadeTerrainGrief()));
		out.put("allowBarriers", String.valueOf(s.allowBarriers()));
		out.put("allowCrossDimensionFollow", String.valueOf(s.allowCrossDimensionFollow()));
		out.put("respectLandClaimProtection", String.valueOf(s.respectLandClaimProtection()));
		return out;
	}

	public static List<KeyMetadata> getAllKeyMetadata() {
		return KEY_METADATA;
	}

	public static KeyMetadata getKeyMetadata(String key) {
		if (key == null || key.isBlank()) {
			return null;
		}
		String normalized = key.trim().toLowerCase(Locale.ROOT);
		for (KeyMetadata meta : KEY_METADATA) {
			if (meta.key().toLowerCase(Locale.ROOT).equals(normalized)) {
				return meta;
			}
		}
		return null;
	}

	private String findCanonicalKey(String lowerKey) {
		for (String k : describeAll().keySet()) {
			if (k.toLowerCase(Locale.ROOT).equals(lowerKey)) {
				return k;
			}
		}
		return lowerKey;
	}

	private void writeAdminReadmeQuietly(Path dir) {
		if (dir == null) return;
		try {
			Files.createDirectories(dir);
			StringBuilder sb = new StringBuilder();
			sb.append("Sovereign AI Simulator - Server & SMP Admin Quick Reference\n");
			sb.append("=========================================================\n\n");
			sb.append("Files in this folder:\n");
			sb.append("  - server_config.json        : Core PvP, caps, flight, and protection settings.\n");
			sb.append("  - marketplace_server.json   : Cloud blueprint import toggle, block cap, and cooldown.\n\n");
			sb.append("In-game / console commands (OP level 2 or LuckPerms node `sovereign.admin`):\n");
			sb.append("  /sovereign help\n");
			sb.append("  /sovereign config show [category]\n");
			sb.append("  /sovereign config get <key>\n");
			sb.append("  /sovereign config set <key> <value>   (saves + syncs live without restart)\n");
			sb.append("  /sovereign config reload | reset\n");
			sb.append("  /sovereign status [player]\n");
			sb.append("  /sovereign sessions clear <all|player>\n");
			sb.append("  /sovereign barriers clear <all|player>\n");
			sb.append("  /sovereign targets clear <all|player>\n");
			sb.append("  /sovereign minions dismiss <player>\n\n");
			sb.append("Permission nodes (optional Fabric Permissions API / LuckPerms / FTB Ranks):\n");
			sb.append("  sovereign.admin, sovereign.bypass.limits, sovereign.pvp,\n");
			sb.append("  sovereign.flight.build, sovereign.flight.mine, sovereign.flight.design,\n");
			sb.append("  sovereign.area.build, sovereign.area.mine, sovereign.recruit,\n");
			sb.append("  sovereign.tnt, sovereign.frost_terrain, sovereign.barriers, sovereign.cross_dimension\n\n");
			sb.append("server_config.json keys:\n");
			for (KeyMetadata meta : KEY_METADATA) {
				sb.append("  - ").append(meta.key())
					.append(" [").append(meta.category()).append(", ").append(meta.formatRangeHint()).append("]\n")
					.append("    ").append(meta.description()).append('\n');
			}
			sb.append("\nmarketplace_server.json keys (also editable via `/sovereign config set`):\n");
			for (KeyMetadata meta : com.example.marketplace.MarketplaceServerConfig.getAllKeyMetadata()) {
				sb.append("  - ").append(meta.key())
					.append(" [").append(meta.category()).append(", ").append(meta.formatRangeHint()).append("]\n")
					.append("    ").append(meta.description()).append('\n');
			}
			Files.writeString(dir.resolve("README_SERVER_ADMIN.txt"), sb.toString(), StandardCharsets.UTF_8);
		} catch (Exception ignored) {
		}
	}

	private void saveQuietly(Path path) {
		try {
			save(path);
		} catch (Exception e) {
			ExampleMod.LOGGER.warn("Could not write default {}: {}", path, e.getMessage());
		}
	}

	private static boolean readBool(JsonObject obj, String key, boolean def) {
		return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsBoolean() : def;
	}

	private static int readInt(JsonObject obj, String key, int def) {
		return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsInt() : def;
	}

	public static boolean parseBool(String raw) {
		String s = raw.trim().toLowerCase(Locale.ROOT);
		if ("true".equals(s) || "1".equals(s) || "yes".equals(s) || "on".equals(s)) return true;
		if ("false".equals(s) || "0".equals(s) || "no".equals(s) || "off".equals(s)) return false;
		throw new IllegalArgumentException("Expected boolean (true/false), got: " + raw);
	}

	public static int parseInt(String raw) {
		try {
			return Integer.parseInt(raw.trim());
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("Expected integer, got: " + raw);
		}
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}
}
