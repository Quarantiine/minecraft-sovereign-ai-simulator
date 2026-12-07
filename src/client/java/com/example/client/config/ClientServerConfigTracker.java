package com.example.client.config;

import com.example.component.CommandMode;
import com.example.config.SovereignServerConfig;
import com.example.network.SyncServerConfigPayload;

/**
 * Client-side cache of the server's active {@link SovereignServerConfig}, live server PvP state,
 * and effective per-player flight permissions synchronized on join and admin config updates.
 */
public final class ClientServerConfigTracker {

	private static volatile SovereignServerConfig.Snapshot snapshot = SovereignServerConfig.Snapshot.defaults();
	private static volatile boolean serverPvpEnabled = true;
	private static volatile boolean effectiveBuildFlight = true;
	private static volatile boolean effectiveMineFlight = true;
	private static volatile boolean effectiveDesignFlight = true;
	private static volatile boolean allowCloudMarketplaceImports = true;
	private static volatile int maxServerImportBlocks = com.example.marketplace.MarketplaceConfig.MAX_BLOCKS;

	private ClientServerConfigTracker() {}

	public static void apply(SyncServerConfigPayload payload) {
		if (payload == null) {
			clear();
			return;
		}
		snapshot = payload.config() != null ? payload.config() : SovereignServerConfig.Snapshot.defaults();
		serverPvpEnabled = payload.serverPvpEnabled();
		effectiveBuildFlight = payload.effectiveBuildFlight();
		effectiveMineFlight = payload.effectiveMineFlight();
		effectiveDesignFlight = payload.effectiveDesignFlight();
		allowCloudMarketplaceImports = payload.allowCloudMarketplaceImports();
		maxServerImportBlocks = payload.maxServerImportBlocks();
	}

	public static void clear() {
		snapshot = SovereignServerConfig.Snapshot.defaults();
		serverPvpEnabled = true;
		effectiveBuildFlight = true;
		effectiveMineFlight = true;
		effectiveDesignFlight = true;
		allowCloudMarketplaceImports = true;
		maxServerImportBlocks = com.example.marketplace.MarketplaceConfig.MAX_BLOCKS;
	}

	public static SovereignServerConfig.Snapshot getSnapshot() {
		return snapshot;
	}

	public static boolean isServerPvpEnabled() {
		return serverPvpEnabled;
	}

	public static boolean isPlayerPvpTargetingActive() {
		return serverPvpEnabled && snapshot.allowPlayerAndMinionPvp();
	}

	public static boolean isFlightAllowed(CommandMode mode) {
		if (mode == null) return false;
		return switch (mode) {
			case BUILD -> effectiveBuildFlight;
			case MINE -> effectiveMineFlight;
			case DESIGN -> effectiveDesignFlight;
			default -> false;
		};
	}

	public static int getMaxAreaDimension() {
		return snapshot.maxAreaDimension();
	}

	public static int getMaxAreaHeight() {
		return snapshot.maxAreaHeight();
	}

	public static int getMaxAreaVolume() {
		return snapshot.maxAreaVolume();
	}

	public static boolean isAllowCloudMarketplaceImports() {
		return allowCloudMarketplaceImports;
	}

	public static int getMaxServerImportBlocks() {
		return maxServerImportBlocks;
	}

	public static int getMinionBuildSpeedPercent() {
		return snapshot.minionBuildSpeedPercent();
	}

	public static int getMinionMineSpeedPercent() {
		return snapshot.minionMineSpeedPercent();
	}

	public static int getMinionHarvestSpeedPercent() {
		return snapshot.minionHarvestSpeedPercent();
	}

	public static int getMinionMoveSpeedPercent() {
		return snapshot.minionMoveSpeedPercent();
	}

	public static int getMinionCombatSpeedPercent() {
		return snapshot.minionCombatSpeedPercent();
	}
}
