package com.example.config;

import com.example.client.config.ClientServerConfigTracker;
import com.example.component.CommandMode;
import com.example.network.SyncServerConfigPayload;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.network.RegistryByteBuf;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit and source-contract tests validating SovereignServerConfig, SovereignPermissions,
 * SyncServerConfigPayload, ClientServerConfigTracker, world protection, grief controls,
 * and /sovereign admin commands.
 */
public class SovereignServerConfigAndAdminTest {

	@TempDir
	Path tempDir;

	@AfterEach
	void resetSingletons() {
		SovereignServerConfig.getInstance().resetToDefaults();
		com.example.marketplace.MarketplaceServerConfig.getInstance().resetToDefaults();
		ClientServerConfigTracker.clear();
	}

	@Test
	@DisplayName("Default SovereignServerConfig preserves singleplayer gameplay out of the box")
	void testDefaultsAndClamping() {
		SovereignServerConfig cfg = SovereignServerConfig.getInstance();
		cfg.resetToDefaults();

		Assertions.assertTrue(cfg.isAllowPlayerAndMinionPvp());
		Assertions.assertTrue(cfg.isRespectVanillaTeamAlliances());
		Assertions.assertTrue(cfg.isAllowAttackingOfflinePlayerMinions());
		Assertions.assertTrue(cfg.isAllowAttackingRivalBuilders());
		Assertions.assertTrue(cfg.isNotifyDefendingCommanderOnRaid());
		Assertions.assertEquals(0, cfg.getMaxMinionsPerPlayer());
		Assertions.assertEquals(0, cfg.getMaxMinionsServerWide());
		Assertions.assertEquals(0, cfg.getMaxActiveSessionsPerPlayer());
		Assertions.assertEquals(0, cfg.getMaxBarriersPerPlayer());
		Assertions.assertEquals(64, cfg.getMaxAreaDimension());
		Assertions.assertEquals(96, cfg.getMaxAreaHeight());
		Assertions.assertEquals(393_216, cfg.getMaxAreaVolume());
		Assertions.assertTrue(cfg.isAllowBuildFlight());
		Assertions.assertTrue(cfg.isAllowMineFlight());
		Assertions.assertTrue(cfg.isAllowDesignFlight());
		Assertions.assertTrue(cfg.isAllowAreaMining());
		Assertions.assertTrue(cfg.isAllowAreaBuilding());
		Assertions.assertTrue(cfg.isAllowMobRecruitment());
		Assertions.assertTrue(cfg.isAllowTntProjectiles());
		Assertions.assertTrue(cfg.isAllowFrostGrenadeTerrainGrief());
		Assertions.assertTrue(cfg.isAllowBarriers());
		Assertions.assertTrue(cfg.isAllowCrossDimensionFollow());
		Assertions.assertTrue(cfg.isRespectLandClaimProtection());

		// Clamping test
		cfg.applySnapshot(new SovereignServerConfig.Snapshot(
			false, false, false, false, false,
			9999, 99999, 999, -5,
			2, 999, 10,
			false, true, false, false, true, false, false, false, false, false, false
		));
		Assertions.assertEquals(SovereignServerConfig.MAX_MINIONS_PER_PLAYER_LIMIT, cfg.getMaxMinionsPerPlayer());
		Assertions.assertEquals(SovereignServerConfig.MAX_MINIONS_SERVER_WIDE_LIMIT, cfg.getMaxMinionsServerWide());
		Assertions.assertEquals(SovereignServerConfig.MAX_SESSIONS_PER_PLAYER_LIMIT, cfg.getMaxActiveSessionsPerPlayer());
		Assertions.assertEquals(0, cfg.getMaxBarriersPerPlayer());
		Assertions.assertEquals(SovereignServerConfig.MIN_AREA_DIMENSION, cfg.getMaxAreaDimension());
		Assertions.assertEquals(SovereignServerConfig.MAX_AREA_HEIGHT_LIMIT, cfg.getMaxAreaHeight());
		Assertions.assertEquals(SovereignServerConfig.MIN_AREA_VOLUME, cfg.getMaxAreaVolume());
		Assertions.assertFalse(cfg.isAllowTntProjectiles());
		Assertions.assertFalse(cfg.isAllowFrostGrenadeTerrainGrief());
	}

	@Test
	@DisplayName("Config save/load round-trip, setByKey, and malformed JSON recovery")
	void testPersistenceAndSetByKey() throws IOException {
		SovereignServerConfig cfg = SovereignServerConfig.getInstance();
		Path configFile = tempDir.resolve("server_config.json");

		cfg.setByKey("maxMinionsPerPlayer", "12");
		cfg.setByKey("maxMinionsServerWide", "120");
		cfg.setByKey("allowBuildFlight", "false");
		cfg.setByKey("allowTntProjectiles", "false");
		cfg.setByKey("allowFrostGrenadeTerrainGrief", "false");
		cfg.setByKey("maxAreaDimension", "32");
		cfg.save(configFile);

		cfg.resetToDefaults();
		Assertions.assertTrue(cfg.isAllowBuildFlight());

		cfg.loadOrCreate(configFile);
		Assertions.assertEquals(12, cfg.getMaxMinionsPerPlayer());
		Assertions.assertEquals(120, cfg.getMaxMinionsServerWide());
		Assertions.assertFalse(cfg.isAllowBuildFlight());
		Assertions.assertFalse(cfg.isAllowTntProjectiles());
		Assertions.assertFalse(cfg.isAllowFrostGrenadeTerrainGrief());
		Assertions.assertEquals(32, cfg.getMaxAreaDimension());

		Assertions.assertThrows(IllegalArgumentException.class, () -> cfg.setByKey("unknownKey", "true"));
		Assertions.assertThrows(IllegalArgumentException.class, () -> cfg.setByKey("maxMinionsPerPlayer", "notANumber"));

		Files.writeString(configFile, "{ invalid json");
		cfg.loadOrCreate(configFile);
		Assertions.assertEquals(0, cfg.getMaxMinionsPerPlayer(), "Malformed JSON must fall back cleanly to defaults");
		Assertions.assertTrue(cfg.isAllowBuildFlight());
	}

	@Test
	@DisplayName("SyncServerConfigPayload packet round-trip and ClientServerConfigTracker cache behavior")
	void testSyncServerConfigPayloadAndClientCache() {
		SovereignServerConfig.Snapshot customSnap = new SovereignServerConfig.Snapshot(
			true, false, false, false, false,
			16, 200, 2, 4,
			32, 48, 32768,
			false, true, false, false, true, false, false, false, false, false, true
		);
		SyncServerConfigPayload payload = new SyncServerConfigPayload(customSnap, false, false, true, false, false, 4096);
		Assertions.assertEquals("sync_server_config", payload.getId().id().getPath());

		RegistryByteBuf buf = new RegistryByteBuf(Unpooled.buffer(), null);
		try {
			SyncServerConfigPayload.PACKET_CODEC.encode(buf, payload);
			SyncServerConfigPayload decoded = SyncServerConfigPayload.PACKET_CODEC.decode(buf);
			Assertions.assertEquals(payload, decoded);
			Assertions.assertEquals(0, buf.readableBytes());

			ClientServerConfigTracker.apply(decoded);
			Assertions.assertFalse(ClientServerConfigTracker.isServerPvpEnabled());
			Assertions.assertFalse(ClientServerConfigTracker.isPlayerPvpTargetingActive());
			Assertions.assertFalse(ClientServerConfigTracker.isFlightAllowed(CommandMode.BUILD));
			Assertions.assertTrue(ClientServerConfigTracker.isFlightAllowed(CommandMode.MINE));
			Assertions.assertFalse(ClientServerConfigTracker.isFlightAllowed(CommandMode.DESIGN));
			Assertions.assertEquals(32, ClientServerConfigTracker.getMaxAreaDimension());
			Assertions.assertEquals(48, ClientServerConfigTracker.getMaxAreaHeight());
			Assertions.assertEquals(32768, ClientServerConfigTracker.getMaxAreaVolume());
			Assertions.assertFalse(ClientServerConfigTracker.isAllowCloudMarketplaceImports());
			Assertions.assertEquals(4096, ClientServerConfigTracker.getMaxServerImportBlocks());

			ClientServerConfigTracker.clear();
			Assertions.assertTrue(ClientServerConfigTracker.isServerPvpEnabled());
			Assertions.assertTrue(ClientServerConfigTracker.isFlightAllowed(CommandMode.BUILD));
			Assertions.assertEquals(64, ClientServerConfigTracker.getMaxAreaDimension());
			Assertions.assertTrue(ClientServerConfigTracker.isAllowCloudMarketplaceImports());
			Assertions.assertEquals(com.example.marketplace.MarketplaceConfig.MAX_BLOCKS, ClientServerConfigTracker.getMaxServerImportBlocks());
		} finally {
			buf.release();
		}
	}

	@Test
	@DisplayName("SovereignPermissions gracefully falls back to SovereignServerConfig when LuckPerms is absent")
	void testPermissionsFallback() {
		SovereignServerConfig cfg = SovereignServerConfig.getInstance();
		cfg.setByKey("allowBuildFlight", "false");
		cfg.setByKey("allowMineFlight", "true");
		cfg.setByKey("allowTntProjectiles", "false");

		Assertions.assertFalse(SovereignPermissions.canUseFlight(null, CommandMode.BUILD));
		Assertions.assertTrue(SovereignPermissions.canUseFlight(null, CommandMode.MINE));
		Assertions.assertFalse(SovereignPermissions.canUseTnt(null));
		Assertions.assertFalse(SovereignPermissions.isAdmin((net.minecraft.server.network.ServerPlayerEntity) null));
	}

	@Test
	@DisplayName("Source contracts: enforcement across flight, caps, TNT, frost grenades, land claims, cross-dim, and admin commands")
	void testEnforcementAndAdminSourceContracts() throws IOException {
		String modSource = Files.readString(Path.of("src/main/java/com/example/ExampleMod.java"));
		Assertions.assertTrue(modSource.contains("SovereignServerConfig.getInstance().loadOrCreate()"));
		Assertions.assertTrue(modSource.contains("SovereignAdminCommands::register"));
		Assertions.assertTrue(modSource.contains("SyncServerConfigPayload.forPlayer"));

		String adminSource = Files.readString(Path.of("src/main/java/com/example/command/SovereignAdminCommands.java"));
		Assertions.assertTrue(adminSource.contains("CommandManager.literal(\"sovereign\")"));
		Assertions.assertTrue(adminSource.contains("CommandManager.literal(\"help\")"));
		Assertions.assertTrue(adminSource.contains("CommandManager.literal(\"get\")"));
		Assertions.assertTrue(adminSource.contains("CONFIG_VALUE_SUGGESTIONS"));
		Assertions.assertTrue(adminSource.contains("clamped from"), "Admin config set should warn explicitly when numeric input is clamped");
		String marketScreenSource = Files.readString(Path.of("src/client/java/com/example/client/gui/MarketplaceScreen.java"));
		Assertions.assertTrue(marketScreenSource.contains("isAllowCloudMarketplaceImports()"));
		Assertions.assertTrue(marketScreenSource.contains("getMaxServerImportBlocks()"));
		Assertions.assertTrue(adminSource.contains("CommandManager.literal(\"barriers\")"));
		Assertions.assertTrue(adminSource.contains("CommandManager.literal(\"targets\")"));
		Assertions.assertTrue(adminSource.contains("CommandManager.literal(\"sessions\")"));
		Assertions.assertTrue(adminSource.contains("CommandManager.literal(\"minions\")"));
		Assertions.assertTrue(adminSource.contains("[SovereignAdmin]"), "Mutating admin actions must emit structured audit logs");

		String scepterInteraction = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterWorldInteractionHelper.java"));
		Assertions.assertTrue(scepterInteraction.contains("SovereignPermissions.canUseFlight"));

		String flightMgr = Files.readString(Path.of("src/client/java/com/example/client/BuildFlightManager.java"));
		Assertions.assertTrue(flightMgr.contains("ClientServerConfigTracker.isFlightAllowed"));

		String raycastHelper = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterTargetingAndRaycastHelper.java"));
		Assertions.assertTrue(raycastHelper.contains("checkMinionCapAndRecruitmentAllowed"));
		Assertions.assertTrue(raycastHelper.contains("getMaxMinionsPerPlayer"));
		Assertions.assertTrue(raycastHelper.contains("getMaxMinionsServerWide"));

		String spawnEgg = Files.readString(Path.of("src/main/java/com/example/item/custom/MinionSpawnEggItem.java"));
		Assertions.assertTrue(spawnEgg.contains("checkMinionCapAndRecruitmentAllowed"));

		String tntStick = Files.readString(Path.of("src/main/java/com/example/item/custom/TntStickItem.java"));
		Assertions.assertTrue(tntStick.contains("isAllowTntProjectiles()"));

		String tntProj = Files.readString(Path.of("src/main/java/com/example/entity/custom/TntProjectileEntity.java"));
		Assertions.assertTrue(tntProj.contains("isAllowTntProjectiles()"));
		Assertions.assertTrue(tntProj.contains("ExplosionBehavior"), "TNT projectiles must gate explosion block damage through ExplosionBehavior");
		Assertions.assertTrue(tntProj.contains("MinionWorldProtectionHelper.canModifyBlock"), "TNT projectiles must respect Sovereign Barriers & claims");

		String worldProt = Files.readString(Path.of("src/main/java/com/example/config/MinionWorldProtectionHelper.java"));
		Assertions.assertTrue(worldProt.contains("getSpawnProtectionRadius()"), "Offline-owner world edits must still respect dedicated server spawn protection");

		String adminCmd = Files.readString(Path.of("src/main/java/com/example/command/SovereignAdminCommands.java"));
		Assertions.assertTrue(adminCmd.contains("pruneUncheckedPlayerTargetsForOwner(server, null, true)"));
		Assertions.assertTrue(adminCmd.contains("pruneUncheckedPlayerTargetsForOwner(server, ownerUuid, true)"));

		String buildModal = Files.readString(Path.of("src/client/java/com/example/client/gui/BuildAreaConfirmModalScreen.java"));
		Assertions.assertTrue(buildModal.contains("AreaSelectionHeightHelper.isWithinConfiguredAreaLimits"));
		String mineModal = Files.readString(Path.of("src/client/java/com/example/client/gui/MiningConfirmModalScreen.java"));
		Assertions.assertTrue(mineModal.contains("AreaSelectionHeightHelper.isWithinConfiguredAreaLimits"));
		String designModal = Files.readString(Path.of("src/client/java/com/example/client/gui/BlueprintCaptureModalScreen.java"));
		Assertions.assertTrue(designModal.contains("AreaSelectionHeightHelper.isWithinConfiguredAreaLimits"));

		String frost = Files.readString(Path.of("src/main/java/com/example/entity/custom/FrostGrenadeEntity.java"));
		Assertions.assertTrue(frost.contains("isAllowFrostGrenadeTerrainGrief()"));
		Assertions.assertTrue(frost.contains("MinionWorldProtectionHelper.canModifyBlock"));
		Assertions.assertTrue(frost.contains("MinionPvpTargetingHelper.canDamageRivalEntity"));

		String dimHelper = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionDimensionFollowHelper.java"));
		Assertions.assertTrue(dimHelper.contains("SovereignPermissions.canCrossDimensionFollow"));

		String buildGoal = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionBuildGoal.java"));
		Assertions.assertTrue(buildGoal.contains("MinionWorldProtectionHelper.canModifyClaimOrSpawn"));

		String gatherHelper = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionWorldGatheringHelper.java"));
		Assertions.assertTrue(gatherHelper.contains("MinionWorldProtectionHelper.canModifyBlock"));
	}

	@Test
	@DisplayName("AreaSelectionHeightHelper enforces synced server area limits dynamically")
	void testSyncedAreaLimitsHelper() {
		SovereignServerConfig.Snapshot limitedSnap = new SovereignServerConfig.Snapshot(
			true, true, true, true, true,
			0, 0, 0, 0,
			16, 12, 512,
			true, true, true, true, true, true, true, true, true, true, true
		);
		ClientServerConfigTracker.apply(new SyncServerConfigPayload(limitedSnap, true, true, true, true));

		Assertions.assertTrue(com.example.client.renderer.AreaSelectionHeightHelper.isWithinConfiguredAreaLimits(16, 12, 2, 384));
		Assertions.assertFalse(com.example.client.renderer.AreaSelectionHeightHelper.isWithinConfiguredAreaLimits(17, 1, 1, 17));
		Assertions.assertFalse(com.example.client.renderer.AreaSelectionHeightHelper.isWithinConfiguredAreaLimits(4, 13, 4, 208));
		Assertions.assertFalse(com.example.client.renderer.AreaSelectionHeightHelper.isWithinConfiguredAreaLimits(10, 10, 10, 1000));
	}

	@Test
	@DisplayName("Config key metadata, MarketplaceServerConfig CLI mutations, and README_SERVER_ADMIN generation")
	void testMetadataMarketplaceCliAndReadme() throws IOException {
		SovereignServerConfig cfg = SovereignServerConfig.getInstance();
		Assertions.assertEquals(cfg.describeAll().size(), SovereignServerConfig.getAllKeyMetadata().size());
		for (String key : cfg.describeAll().keySet()) {
			SovereignServerConfig.KeyMetadata meta = SovereignServerConfig.getKeyMetadata(key.toUpperCase());
			Assertions.assertNotNull(meta, "Missing metadata for key: " + key);
			Assertions.assertFalse(meta.description().isBlank());
			Assertions.assertFalse(meta.formatRangeHint().isBlank());
		}

		Path cfgPath = tempDir.resolve("config/sovereign-sim/server_config.json");
		cfg.save(cfgPath);
		Path readme = cfgPath.getParent().resolve("README_SERVER_ADMIN.txt");
		Assertions.assertTrue(Files.isRegularFile(readme), "Saving config should write companion README_SERVER_ADMIN.txt");
		String readmeText = Files.readString(readme);
		Assertions.assertTrue(readmeText.contains("/sovereign config get <key>"));
		Assertions.assertTrue(readmeText.contains("allowPlayerAndMinionPvp"));
		Assertions.assertTrue(readmeText.contains("allowCloudMarketplaceImports"));

		com.example.marketplace.MarketplaceServerConfig market = com.example.marketplace.MarketplaceServerConfig.getInstance();
		Assertions.assertEquals(3, com.example.marketplace.MarketplaceServerConfig.getAllKeyMetadata().size());
		Assertions.assertEquals("false", market.setByKey("allowcloudmarketplaceimports", "false"));
		Assertions.assertEquals("4096", market.setByKey("maxServerImportBlocks", "4096"));
		Assertions.assertEquals("120", market.setByKey("importCooldownSeconds", "120"));
		Assertions.assertFalse(market.isAllowCloudMarketplaceImports());
		Assertions.assertEquals(4096, market.getMaxServerImportBlocks());
		Assertions.assertEquals(120, market.getImportCooldownSeconds());

		// Reloading an existing server_config.json without README_SERVER_ADMIN.txt still refreshes the README guide
		Files.deleteIfExists(readme);
		cfg.loadOrCreate(cfgPath);
		Assertions.assertTrue(Files.isRegularFile(readme), "loadOrCreate on existing config should recreate README_SERVER_ADMIN.txt");
	}
}
