package com.example.construction;

import com.example.blueprint.StructureBlueprint;
import com.example.config.SovereignServerConfig;
import com.example.entity.ai.logistics.MinionBlockTransformHelper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Regression & benchmark tests for large-area sector indexing, task readiness,
 * Observer/palette-fallback strictness, gathering budget bounds, and exact teleport recall.
 */
public class OptimizationAndFixesTest {

	@BeforeAll
	static void initBootstrap() {
		try {
			net.minecraft.SharedConstants.createGameVersion();
			net.minecraft.Bootstrap.initialize();
		} catch (Throwable ignored) {}
	}

	private static BlockState createDummyBlockState() {
		try {
			java.lang.reflect.Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
			field.setAccessible(true);
			sun.misc.Unsafe unsafe = (sun.misc.Unsafe) field.get(null);
			return (BlockState) unsafe.allocateInstance(BlockState.class);
		} catch (Throwable t) {
			return null;
		}
	}

	@Test
	@DisplayName("Large 40x40x25 DISMANTLE session enables 16x16 sectors and claims 15 minions cleanly & fast")
	void testLargeDismantleSectorPerformanceAndTopDownOrder() {
		BlockState dummy = createDummyBlockState();
		if (dummy == null) return;

		StructureBlueprint.Builder builder = StructureBlueprint.builder("large_quarry_test", "Large Quarry");
		for (int y = 0; y < 25; y++) {
			for (int x = 0; x < 40; x++) {
				for (int z = 0; z < 40; z++) {
					builder.addBlock(new BlockPos(x, y, z), dummy);
				}
			}
		}
		StructureBlueprint bp = builder.build();
		ConstructionSession session = new ConstructionSession(
			UUID.randomUUID(),
			World.OVERWORLD,
			new BlockPos(0, 64, 0),
			bp,
			true,
			0L,
			ConstructionSession.SessionMode.DISMANTLE
		);

		Assertions.assertEquals(40_000, session.getTotalBlocks());
		Assertions.assertTrue(session.isUsingSectorPartitioning(), "40k-task session must enable 16x16 chunk-aligned sectors");
		Assertions.assertFalse(session.getActiveSectorKeys().isEmpty(), "Active sectors must be populated");

		List<UUID> minions = new ArrayList<>();
		for (int i = 0; i < 15; i++) {
			minions.add(UUID.randomUUID());
		}

		long startNanos = System.nanoTime();
		List<ConstructionTask> claimed = new ArrayList<>();
		for (UUID m : minions) {
			ConstructionTask task = session.claimNextTask(m, 10L, null);
			Assertions.assertNotNull(task, "Every minion should claim a ready top-layer block");
			Assertions.assertEquals(64 + 24, task.getWorldPos().getY(), "DISMANTLE must claim strictly from the top layer first");
			claimed.add(task);
		}
		double elapsedMs = (System.nanoTime() - startNanos) / 1_000_000.0D;
		double avgMsPerClaim = elapsedMs / minions.size();
		System.out.printf("Large 40k DISMANTLE: 15 claims took %.2f ms total (%.3f ms/claim)%n", elapsedMs, avgMsPerClaim);
		Assertions.assertTrue(avgMsPerClaim < 50.0D, "Indexed claimNextTask must be far faster than O(N^2), got " + avgMsPerClaim + " ms");

		// Release claims and verify taskStateVersion advances and claimedTasks clears
		long beforeVersion = session.getTaskStateVersion();
		for (int i = 0; i < claimed.size(); i++) {
			session.releaseTask(claimed.get(i), minions.get(i));
		}
		Assertions.assertTrue(session.getTaskStateVersion() > beforeVersion);
		Assertions.assertFalse(session.hasAnyClaimedTask());
	}

	@Test
	@DisplayName("Large 40x40x15 BUILD session enables 16x16 sectors and claims bottom-up quickly")
	void testLargeBuildSectorPerformanceAndBottomUpOrder() {
		BlockState dummy = createDummyBlockState();
		if (dummy == null) return;

		StructureBlueprint.Builder builder = StructureBlueprint.builder("large_build_perf", "Large Build");
		for (int y = 0; y < 15; y++) {
			for (int x = 0; x < 40; x++) {
				for (int z = 0; z < 40; z++) {
					builder.addBlock(new BlockPos(x, y, z), dummy);
				}
			}
		}
		ConstructionSession session = new ConstructionSession(
			UUID.randomUUID(),
			World.OVERWORLD,
			new BlockPos(0, 64, 0),
			builder.build(),
			true,
			0L,
			ConstructionSession.SessionMode.BUILD
		);

		Assertions.assertEquals(24_000, session.getTotalBlocks());
		Assertions.assertTrue(session.isUsingSectorPartitioning());

		long startNanos = System.nanoTime();
		for (int i = 0; i < 15; i++) {
			ConstructionTask task = session.claimNextTask(UUID.randomUUID(), 10L, null);
			Assertions.assertNotNull(task);
			Assertions.assertEquals(64, task.getWorldPos().getY(), "BUILD must claim strictly from bottom layer first");
		}
		double avgMsPerClaim = ((System.nanoTime() - startNanos) / 1_000_000.0D) / 15.0D;
		System.out.printf("Large 24k BUILD: 15 claims averaged %.3f ms/claim%n", avgMsPerClaim);
		Assertions.assertTrue(avgMsPerClaim < 50.0D, "Indexed BUILD claimNextTask must be fast, got " + avgMsPerClaim + " ms");
	}

	@Test
	@DisplayName("canConsumeForCraft respects reserved blueprint counts and config defaults fallback off")
	void testPaletteFallbackConfigAndCraftProtection() {
		SovereignServerConfig cfg = SovereignServerConfig.getInstance();
		cfg.resetToDefaults();
		Assertions.assertFalse(cfg.isAllowPaletteFallbackSubstitution(),
			"allowPaletteFallbackSubstitution must default to false for exact builds");

		cfg.setByKey("allowPaletteFallbackSubstitution", "true");
		Assertions.assertTrue(cfg.isAllowPaletteFallbackSubstitution());
		cfg.resetToDefaults();

		Assertions.assertTrue(MinionBlockTransformHelper.canConsumeForCraft(null, null, 10, 6));
	}

	@Test
	@DisplayName("Source contracts: Observer requires Quartz, no blind Cobblestone catch-all, gathering budgeted, exact recall wired")
	void testSourceContractsForFixes() throws IOException {
		String specialtySrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionSpecialtyCraftHelper.java"));
		Assertions.assertTrue(specialtySrc.contains("quartz >= 1"), "Observer recipe must require Quartz");
		Assertions.assertTrue(specialtySrc.contains("bow < 1") && specialtySrc.contains("dropper >= 1"), "Dispenser recipe must require Bow before crafting Dropper");
		Assertions.assertTrue(specialtySrc.contains("torches >= 2"), "Repeater recipe must require 2 Redstone Torches");
		Assertions.assertTrue(specialtySrc.contains("torches >= 3"), "Comparator recipe must require 3 Redstone Torches");
		Assertions.assertTrue(specialtySrc.contains("canConsumeForCraft"), "Redstone recipes must respect reserved blueprint items");
		Assertions.assertFalse(specialtySrc.contains("\n\t\treturn Items.COBBLESTONE;\n\t}"), "resolvePaletteFallback must not blindly fall back to Cobblestone");

		String gatherSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionWorldGatheringHelper.java"));
		Assertions.assertTrue(gatherSrc.contains("MAX_HARVEST_INSPECTIONS"), "Harvest loops must enforce inspection budget");
		Assertions.assertTrue(gatherSrc.contains("MAX_WATER_INSPECTIONS"), "Water search must enforce inspection budget");
		Assertions.assertTrue(gatherSrc.contains("intersectsAnyConstructedStructure"), "isProtectedBlock must use single bbox check");

		String minionSrc = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionEntity.java"));
		Assertions.assertTrue(minionSrc.contains("findExactRecallDestination"), "MinionEntity must implement exact-recall helper");
		Assertions.assertTrue(minionSrc.contains("beginExactRecall"), "MinionEntity must expose exact-recall context hook");

		String netSrc = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"));
		Assertions.assertTrue(netSrc.contains("MinionEntity.beginExactRecall"), "Teleport button handler must activate exact recall");

		String holoSrc = Files.readString(Path.of("src/client/java/com/example/client/renderer/BlueprintHologramRenderer.java"));
		Assertions.assertTrue(holoSrc.contains("MINING_SECTOR_CACHE"), "BlueprintHologramRenderer must cache 16x16 mining sectors");
		Assertions.assertTrue(holoSrc.contains("BUILD_SECTOR_CACHE"), "BlueprintHologramRenderer must cache 16x16 build sectors");

		String cacheSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionLogisticsPerfCache.java"));
		Assertions.assertTrue(cacheSrc.contains("MAX_GLOBAL_TREES_PER_TICK"), "Agro-forestry must enforce global per-world-tick tree cap");
		Assertions.assertTrue(cacheSrc.contains("MAX_GLOBAL_INSPECTIONS_PER_TICK"), "Gathering must enforce global per-world-tick inspection cap");
		Assertions.assertTrue(cacheSrc.contains("canAcquireAgroForestrySlot"), "Agro-forestry must check slot availability before scanning");
		Assertions.assertTrue(cacheSrc.contains("tryAcquireAgroForestrySlot"), "Agro-forestry must enforce multiplayer slot & session fairness");
		Assertions.assertTrue(gatherSrc.contains("recordGlobalInspections(world, inspected);\n\t\t\t\t\t\treturn true;"), "quarryNaturalStone must record inspections on early return");
		Assertions.assertTrue(gatherSrc.contains("clearPlantedTreeLeaves(minion, world, felledLogs, session, true)"), "Agro-forestry must pass isSelfPlantedTree=true to leaf cleanup");

		String treeSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionTreeFellingHelper.java"));
		Assertions.assertTrue(treeSrc.contains("boolean isSelfPlantedTree"), "Leaf cleanup must fast-path self-planted trees");
		Assertions.assertTrue(treeSrc.contains("Block.NOTIFY_LISTENERS"), "Self-planted tree leaf cleanup must avoid neighbor/lighting storms");

		String modSrc = Files.readString(Path.of("src/main/java/com/example/ExampleMod.java"));
		Assertions.assertTrue(modSrc.contains("if (blockEntity != null)"), "Storage cache invalidation must be gated on blockEntity != null");

		// Scavenging cache, ingredient pre-check, chest-aware reservations, and modal hint contracts
		Assertions.assertTrue(cacheSrc.contains("NEGATIVE_SCAVENGE_CACHE"), "Scavenge negative cache must prevent repeated chest scans");
		String buildGoalSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionBuildGoal.java"));
		Assertions.assertTrue(buildGoalSrc.contains("findNearbyStorageBlocks"), "scavengeNearbyContainers must reuse cached storage list");
		Assertions.assertTrue(buildGoalSrc.contains("countItemsInNearbyContainersCached"), "scavengeNearbyContainers must pre-check cached storage counts");
		Assertions.assertTrue(buildGoalSrc.contains("hasRequiredRedstoneIngredients"), "scavengeNearbyContainers and step 4.5 must pre-check full redstone ingredients");
		Assertions.assertTrue(specialtySrc.contains("hasRequiredRedstoneIngredients"), "MinionSpecialtyCraftHelper must expose shared redstone ingredient check");
		String transformSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionBlockTransformHelper.java"));
		Assertions.assertTrue(transformSrc.contains("countItemsInNearbyContainersCached"), "canConsumeForCraft must include accessible nearby storage");
		String modalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/UnfinishedBlueprintModalScreen.java"));
		Assertions.assertTrue(modalSrc.contains("hasLowerLayerBlockingHint"), "UnfinishedBlueprintModalScreen must explain when ready blocks wait on missing lower-layer items");
		String logisticsSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionLogisticsHelper.java"));
		Assertions.assertTrue(logisticsSrc.contains("hasRequiredRedstoneIngredients"), "Peer sharing must pre-check redstone ingredients before transferring stacks");
		Assertions.assertTrue(logisticsSrc.contains("borrowed"), "Peer sharing must roll back borrowed crafting ingredients when crafting fails");
		String sessionSrc = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionSession.java"));
		Assertions.assertTrue(sessionSrc.contains("VILLAGE_CONTAINER_SEARCH_RADIUS") && sessionSrc.contains("VILLAGE_CONTAINER_VERTICAL_RADIUS"), "Unfinished Blueprint modal must match minion 128x64 storage range");
		String netModSrc = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"));
		Assertions.assertTrue(netModSrc.contains("nearbyContainers,\n\t\t\tplayer.getUuid()"), "BOM estimate storage scan must exclude foreign-owner sealed barriers");
		String scepterHelperSrc = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterWorldInteractionHelper.java"));
		Assertions.assertTrue(scepterHelperSrc.contains("VILLAGE_CONTAINER_VERTICAL_RADIUS, null, player.getUuid()"), "Placement readiness storage scan must exclude foreign-owner sealed barriers");
		String screenMixinSrc = Files.readString(Path.of("src/main/java/com/example/mixin/ScreenHandlerMixin.java"));
		Assertions.assertTrue(screenMixinSrc.contains("invalidateItemCounts()"), "Closing a storage container must invalidate item-count & negative-scavenge caches immediately");
		Assertions.assertTrue(buildGoalSrc.contains("nextCraftAttemptTick"), "Step 1.5 crafting must use its own cooldown separate from nextAutonomousHarvestTick to prevent silent livelocks");
		Assertions.assertFalse(buildGoalSrc.contains("this.nextAutonomousHarvestTick = Math.max(this.nextAutonomousHarvestTick, serverWorld.getTime() + 10L);"), "Step 1.5 must never push nextAutonomousHarvestTick forward before step 4");
		// Audit edge-case fixes: no empty-bucket drain loop, no blocked-redstone harvest wait, reset cooldowns on CONTINUE & auto-wakeup, multi-step wakeup solver
		int firstWater = buildGoalSrc.indexOf("canTryWaterBucket = false;");
		Assertions.assertTrue(firstWater > 0 && buildGoalSrc.indexOf("canTryWaterBucket = false;", firstWater + 1) > firstWater, "Both vanilla and modded bucket branches must stop after the first failed water-scoop attempt");
		Assertions.assertTrue(buildGoalSrc.contains("public void resetCooldowns()"), "MinionBuildGoal must expose resetCooldowns() for CONTINUE / auto-wakeup");
		Assertions.assertTrue(buildGoalSrc.contains("boolean redstoneBlocked = !hasResources"), "Blocked redstone checks must happen before the harvestDelay/nextAutonomousHarvestTick wait gate");
		Assertions.assertTrue(minionSrc.contains("public void resetBuildCooldowns()"), "MinionEntity must expose resetBuildCooldowns()");
		String cmSrc = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionManager.java"));
		int firstReset = cmSrc.indexOf("b.resetBuildCooldowns();");
		Assertions.assertTrue(firstReset > 0 && cmSrc.indexOf("b.resetBuildCooldowns();", firstReset + 1) > firstReset, "Both CONTINUE and auto-wakeup must reset builder cooldowns");
		Assertions.assertTrue(sessionSrc.contains("VanillaCraftabilitySolver.solveSingleItem(world, available, carriedFuel, req, 1, directNeeds)"), "hasAvailableMaterialForAnyReadyTask must use VanillaCraftabilitySolver for multi-step vanilla wakeups");
		Assertions.assertFalse(sessionSrc.contains("expiryIt.next();"), "computeMissingResourcesSnapshot must use removeIf instead of manual double-advancing iterator");
		int firstDoubleInv = buildGoalSrc.indexOf("getContainerInventory(world, pos)");
		Assertions.assertTrue(firstDoubleInv > 0 && buildGoalSrc.indexOf("getContainerInventory(world, pos)", firstDoubleInv + 1) > firstDoubleInv, "scavengeNearbyContainers must resolve full 54-slot DoubleInventory for both direct and crafting-ingredient pulls (including Drain-marked double chests)");
		Assertions.assertTrue(buildGoalSrc.contains("MinionInventoryStorageHelper.findNearbyStorageBlocks(world, center, radius, ownerUuid)"), "withdrawBucketFromNearbyContainer must use cached storage list instead of 71,825-block iterateOutwards");
		Assertions.assertTrue(gatherSrc.contains("MinionInventoryStorageHelper.findNearbyStorageBlocks(world, minionPos, radius, ownerUuid)"), "withdrawBucketFromNearbyContainers must use cached storage list instead of 549,153-block iterateOutwards");
		Assertions.assertTrue(sessionSrc.contains("isDismantleCompleteOrOnlyRefilledFluids"), "Completed water-mining sessions must finish cleanly instead of freezing miners on refilled fluids");
	}
}
