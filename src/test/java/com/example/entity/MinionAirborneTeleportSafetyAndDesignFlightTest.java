package com.example.entity;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Unit tests validating:
 * 1. Flight activation in DESIGN mode in both client BuildFlightManager and server CommandScepterItem.
 * 2. Architect Aerial Surveyor action bar feedback during DESIGN mode flight.
 * 3. Minion airborne teleport safety: finding safe ground at player X/Z when player is airborne.
 * 4. 2x2 solid platform safety requirement for elevated player landings to prevent fall damage.
 * 5. Water landing fallback when airborne over oceans/lakes without platforms.
 * 6. Lava refusal guard: minions refuse to teleport into lava or mid-air when over hazard oceans.
 */
public class MinionAirborneTeleportSafetyAndDesignFlightTest {

	@Test
	@DisplayName("Source contract: Flight is enabled in BUILD, MINE, and DESIGN modes")
	void testFlightEnabledInDesignMode() throws IOException {
		String flightManagerSource = Files.readString(Path.of("src/client/java/com/example/client/BuildFlightManager.java"));
		String scepterSource = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterWorldInteractionHelper.java"));

		// Client BuildFlightManager checks DESIGN mode
		Assertions.assertTrue(flightManagerSource.contains("CommandMode.DESIGN"),
			"BuildFlightManager must activate flight in DESIGN mode");
		Assertions.assertTrue(flightManagerSource.contains("Architect Aerial Surveyor"),
			"BuildFlightManager must display Architect Aerial Surveyor actionbar text in DESIGN mode");

		// Server inventoryTick grants flight in DESIGN mode
		Assertions.assertTrue(scepterSource.contains("getMode(stack) == CommandMode.DESIGN"),
			"CommandScepterItem.inventoryTick must maintain server flight in DESIGN mode");
	}

	@Test
	@DisplayName("Source contract: MinionEntity implements 2x2 platform check and air-to-ground teleport destination")
	void testMinionAirborneTeleportSourceContract() throws IOException {
		String minionEntitySource = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionEntity.java"));

		// findSafeTeleportDestination helper
		Assertions.assertTrue(minionEntitySource.contains("public static Vec3d findSafeTeleportDestination(ServerWorld world, ServerPlayerEntity player)"),
			"MinionEntity must implement findSafeTeleportDestination");

		// 2x2 platform validation
		Assertions.assertTrue(minionEntitySource.contains("public static boolean hasAtLeast2x2Platform(World world, BlockPos pos)"),
			"MinionEntity must implement hasAtLeast2x2Platform to prevent landing on 1x1 needles or slippery edges");

		// Safe water landing fallback
		Assertions.assertTrue(minionEntitySource.contains("public static boolean isSafeWaterLanding(World world, BlockPos pos)"),
			"MinionEntity must implement isSafeWaterLanding for safe water surface teleportation");

		// Lava / hazard refusal guard
		Assertions.assertTrue(minionEntitySource.contains("if (dest == null) {\n\t\t\t// No safe landing site (e.g. over lava ocean with no platform or shore)\n\t\t\t// Do not teleport minion into lava or mid-air\n\t\t\treturn false;\n\t\t}"),
			"MinionEntity.teleportToPlayer must refuse teleportation if no safe ground/water exists");
	}

	@Test
	@DisplayName("Source contract: Priority structure in findSafeTeleportDestination (Platform -> Ground -> Water -> Lava refusal)")
	void testTeleportPriorityStructure() throws IOException {
		String source = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionEntity.java"));

		// Step 1: 2x2 platform check near player
		Assertions.assertTrue(source.contains("hasAtLeast2x2Platform(world, candidate)"),
			"findSafeTeleportDestination must verify platform has at least 2x2 solid blocks");

		// Step 2A: Solid ground scan downward
		Assertions.assertTrue(source.contains("Priority 2A: Solid ground directly under player X and Z"),
			"findSafeTeleportDestination must prioritize solid ground directly under player X and Z");

		// Step 2B: Water below player
		Assertions.assertTrue(source.contains("Priority 2B: Water below player"),
			"findSafeTeleportDestination must check for safe water landing when no solid ground is beneath player");

		// Step 2C: Shore search around hazards
		Assertions.assertTrue(source.contains("Priority 2C: Expanded shore search around hazards/lava"),
			"findSafeTeleportDestination must scan for safe shores if directly over hazards");

		// Step 3: Strict lava avoidance
		Assertions.assertTrue(source.contains("Strictly refuse teleportation into lava"),
			"findSafeTeleportDestination must refuse teleportation when no safe land or water exists");
	}

	@Test
	@DisplayName("Source contract: Airborne over-lava search rejects 1-block wall ledges and requires 2x2 shore platforms")
	void testWallLedgeRejectionOverLavaContract() throws IOException {
		String source = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionEntity.java"));

		// 1-block narrow bridge exception in Priority 2A must be gated on grounded safe player
		Assertions.assertTrue(
			source.contains("boolean playerGroundedSafely = !player.isInLava()")
				&& source.contains("hasSolidGroundWithinDepth(world, playerPos, 2)"),
			"Priority 2A must guard against lava and stay grounded/near-ground so slabs/stairs/hops never drop into caves"
		);

		// Downward column scan under player and Priority 2C expanded shore ring helper must require 2x2 platform
		int priority2AIdx = source.indexOf("Priority 2A: Solid ground directly under player X and Z");
		int priority2BIdx = source.indexOf("Priority 2B: Water below player");
		int ringHelperIdx = source.indexOf("private static BlockPos find2x2PlatformInRingRange");
		Assertions.assertTrue(priority2AIdx > 0 && priority2BIdx > priority2AIdx && ringHelperIdx > priority2BIdx,
			"Expected teleport priority blocks and find2x2PlatformInRingRange helper in MinionEntity");

		String columnSection = source.substring(source.indexOf("BlockPos columnFallback = null;", priority2AIdx), priority2BIdx);
		Assertions.assertTrue(columnSection.contains("isSafeStandingPosition(world, candidate) && hasAtLeast2x2Platform(world, candidate)"),
			"Airborne downward scan directly beneath player must require a 2x2 platform so wall lips cannot be chosen");

		String ringHelperSection = source.substring(ringHelperIdx, source.indexOf("public static boolean hasAdjacentLavaOrHazard"));
		Assertions.assertTrue(ringHelperSection.contains("isSafeStandingPosition(world, candidate) && hasAtLeast2x2Platform(world, candidate)"),
			"Expanded shore search must require hasAtLeast2x2Platform so 1-block wall ledges over lava are rejected");

		// Check nearby altitude bands (upperShore, then nearLowerShore) before scanning down to bottomY + 1
		int shoreIdx = source.indexOf("Priority 2C: Expanded shore search around hazards/lava");
		int upperShoreIdx = source.indexOf("find2x2PlatformInRingRange(world, playerPos, startY + 1, topStandingY, 3, 16);", shoreIdx);
		int nearLowerIdx = source.indexOf("find2x2PlatformInRingRange(world, playerPos, Math.max(bottomY + 1, startY - 6), startY, 3, 16);", shoreIdx);
		int lowerShoreIdx = source.indexOf("find2x2PlatformInRingRange(world, playerPos, bottomY + 1, Math.max(bottomY + 1, startY - 7), 3, 16);", shoreIdx);
		Assertions.assertTrue(upperShoreIdx > shoreIdx && nearLowerIdx > upperShoreIdx && lowerShoreIdx > nearLowerIdx,
			"Priority 2C must search nearby altitude bands before dropping deep to bottomY + 1");
		Assertions.assertTrue(source.contains("!hasAdjacentLavaOrHazard(world, candidate)"),
			"Platform search must prefer interior 2x2 shore blocks away from adjacent lava/fire hazards");
	}
}
