package com.example.entity;

import com.example.entity.custom.MinionDimensionFollowHelper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Verifies cross-dimension minion following, Squad Leader escort preservation,
 * portal bounce-back protection, deferred lava/void arrival recovery, and
 * cross-world teleportation contracts across all dimensions.
 */
public class MinionCrossDimensionFollowTest {

	@Test
	@DisplayName("Eligibility predicate strictly filters following minions vs stationed/busy units")
	void testCrossDimensionFollowEligibilityPredicate() {
		// Active selected follower -> eligible
		Assertions.assertTrue(MinionDimensionFollowHelper.isEligibleForCrossDimensionFollow(
			true, true, true, true, false, false, false, false, -1, false, false));

		// Dead / untamed / non-owner / unselected -> ineligible
		Assertions.assertFalse(MinionDimensionFollowHelper.isEligibleForCrossDimensionFollow(
			false, true, true, true, false, false, false, false, -1, false, false));
		Assertions.assertFalse(MinionDimensionFollowHelper.isEligibleForCrossDimensionFollow(
			true, false, true, true, false, false, false, false, -1, false, false));
		Assertions.assertFalse(MinionDimensionFollowHelper.isEligibleForCrossDimensionFollow(
			true, true, false, true, false, false, false, false, -1, false, false));
		Assertions.assertFalse(MinionDimensionFollowHelper.isEligibleForCrossDimensionFollow(
			true, true, true, false, false, false, false, false, -1, false, false));

		// Sitting, leashed, riding, guarded anchor, patrolling, escorting leader, or actively building -> ineligible
		Assertions.assertFalse(MinionDimensionFollowHelper.isEligibleForCrossDimensionFollow(
			true, true, true, true, true, false, false, false, -1, false, false));
		Assertions.assertFalse(MinionDimensionFollowHelper.isEligibleForCrossDimensionFollow(
			true, true, true, true, false, true, false, false, -1, false, false));
		Assertions.assertFalse(MinionDimensionFollowHelper.isEligibleForCrossDimensionFollow(
			true, true, true, true, false, false, true, false, -1, false, false));
		Assertions.assertFalse(MinionDimensionFollowHelper.isEligibleForCrossDimensionFollow(
			true, true, true, true, false, false, false, true, -1, false, false));
		Assertions.assertFalse(MinionDimensionFollowHelper.isEligibleForCrossDimensionFollow(
			true, true, true, true, false, false, false, false, 0, false, false));
		Assertions.assertFalse(MinionDimensionFollowHelper.isEligibleForCrossDimensionFollow(
			true, true, true, true, false, false, false, false, -1, true, false));
		Assertions.assertFalse(MinionDimensionFollowHelper.isEligibleForCrossDimensionFollow(
			true, true, true, true, false, false, false, false, -1, false, true));
	}

	@Test
	@DisplayName("Null-safety on cross-dimension follow helper predicates and pending tracker")
	void testNullSafetyAndPendingLifecycle() {
		Assertions.assertFalse(MinionDimensionFollowHelper.isCrossDimensionFollower(null, null));
		Assertions.assertFalse(MinionDimensionFollowHelper.isCrossDimensionEscort(null, null));
		Assertions.assertEquals(0, MinionDimensionFollowHelper.getPendingCountForPlayer(null));
		Assertions.assertEquals(0, MinionDimensionFollowHelper.getPendingCountForPlayer(UUID.randomUUID()));
		Assertions.assertEquals(0, MinionDimensionFollowHelper.flushPendingForPlayer(null, false));
		MinionDimensionFollowHelper.onPlayerChangedWorld(null, null, null);
		MinionDimensionFollowHelper.tickPendingTransfers(null);
		MinionDimensionFollowHelper.clearPendingForPlayer(null);
		MinionDimensionFollowHelper.clearAll();
	}

	@Test
	@DisplayName("Source contracts: MinionEntity, MinionDimensionFollowHelper, ExampleMod, and ModNetworking support all-dimension following")
	void testCrossDimensionWiringContracts() throws IOException {
		String minionSrc = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionEntity.java"));
		String helperSrc = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionDimensionFollowHelper.java"));
		String modSrc = Files.readString(Path.of("src/main/java/com/example/ExampleMod.java"));
		String netSrc = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"));

		// 1. MinionEntity cross-dimension TeleportTarget + portal cooldown & portal-block avoidance
		Assertions.assertTrue(minionSrc.contains("public MinionEntity teleportToPlayerAndResolve(ServerPlayerEntity player)"),
			"MinionEntity must expose teleportToPlayerAndResolve returning the live destination entity");
		Assertions.assertTrue(minionSrc.contains("ServerWorld targetWorld = player.getServerWorld();"),
			"MinionEntity must resolve targetWorld from player.getServerWorld()");
		Assertions.assertTrue(minionSrc.contains("new TeleportTarget(") && minionSrc.contains("TeleportTarget.ADD_PORTAL_CHUNK_TICKET"),
			"MinionEntity must transfer across dimensions using TeleportTarget.ADD_PORTAL_CHUNK_TICKET");
		Assertions.assertTrue(minionSrc.contains("transferred.resetPortalCooldown()"),
			"MinionEntity must reset portal cooldown after cross-dimension transfer to prevent bounce-back");
		Assertions.assertTrue(minionSrc.contains("private static boolean isPortalBlock(World world, BlockPos pos)"),
			"MinionEntity must prefer non-portal adjacent blocks when choosing a safe landing spot");

		// 2. MinionDimensionFollowHelper handles world changes, escort squads, formation anchor refresh, and deferred recovery
		Assertions.assertTrue(helperSrc.contains("MinionFormationFollowGoal.refreshFormationAnchor(player)"),
			"onPlayerChangedWorld must refresh formation anchor in the new dimension");
		Assertions.assertTrue(helperSrc.contains("isCrossDimensionEscort(minion, transferredLeaderUuids)"),
			"onPlayerChangedWorld must preserve Squad Leader escort formations across dimensions");
		Assertions.assertTrue(helperSrc.contains("enqueuePendingTransfer("),
			"onPlayerChangedWorld must defer minions safely when arrival has no safe solid/water landing");

		// 3. ExampleMod registers Fabric AFTER_PLAYER_CHANGE_WORLD, END_SERVER_TICK, and disconnect/stop cleanup
		Assertions.assertTrue(modSrc.contains("ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register(MinionDimensionFollowHelper::onPlayerChangedWorld)"),
			"ExampleMod must register AFTER_PLAYER_CHANGE_WORLD for automatic cross-dimension following");
		Assertions.assertTrue(modSrc.contains("ServerTickEvents.END_SERVER_TICK.register(MinionDimensionFollowHelper::tickPendingTransfers)"),
			"ExampleMod must register END_SERVER_TICK to flush deferred cross-dimension minions");
		Assertions.assertTrue(modSrc.contains("MinionDimensionFollowHelper.clearPendingForPlayer("),
			"ExampleMod must clean up pending cross-dimension state on player disconnect");

		// 4. ModNetworking handleTeleportMinion applies state to returned live entity and scans loaded dimensions
		Assertions.assertTrue(netSrc.contains("MinionEntity moved = minion.teleportToPlayerAndResolve(player);"),
			"ModNetworking.handleTeleportMinion must mutate the returned live destination MinionEntity");
		Assertions.assertTrue(netSrc.contains("MinionDimensionFollowHelper.flushPendingForPlayer(player, true)"),
			"ModNetworking.handleTeleportMinion must flush any deferred cross-dimension minions");
		Assertions.assertTrue(netSrc.contains("player.getServer().getWorlds()"),
			"ModNetworking.handleTeleportMinion must support pulling loaded selected minions across dimensions");
	}
}
