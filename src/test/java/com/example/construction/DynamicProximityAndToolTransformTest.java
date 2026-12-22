package com.example.construction;

import static org.junit.jupiter.api.Assertions.*;

import com.example.entity.ai.logistics.MinionToolTransformHelper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit & source-contract tests for:
 * 1. Dynamic proximity-based construction commuting, workspace spreading, and fast takeover.
 * 2. Survival tool-transformed block creation (Axe stripping, copper scraping/de-waxing, Shears carving, Hoe de-coarsing).
 */
@DisplayName("Dynamic Proximity Construction & Tool-Transformed Block Creation")
class DynamicProximityAndToolTransformTest {

	@Test
	@DisplayName("isWithinOnSiteClaimRadius measures distance to nearest edge of large blueprint bounding boxes")
	void testBoundingBoxOnSiteProximity() {
		BlockBox box = new BlockBox(0, 64, 0, 30, 74, 30);

		// Inside box -> distance 0 (on-site)
		assertEquals(0.0D, ConstructionSession.squaredDistanceToBoundingBox(15.0D, 66.0D, 15.0D, box), 1.0E-6D);
		assertTrue(ConstructionSession.isWithinOnSiteClaimRadius(15.0D, 66.0D, 15.0D, box));

		// 10 blocks outside the far X edge (x = 41 vs maxX+1 = 31) -> on-site (<= 14)
		assertTrue(ConstructionSession.isWithinOnSiteClaimRadius(41.0D, 66.0D, 15.0D, box));

		// 20 blocks outside the X edge (x = 51 vs maxX+1 = 31) -> commuting (> 14)
		assertFalse(ConstructionSession.isWithinOnSiteClaimRadius(51.0D, 66.0D, 15.0D, box));
	}

	@Test
	@DisplayName("scoreCandidateTaskForMinion prefers closer blocks while spreading away from active peers")
	void testWorkspaceSpreadingScore() {
		BlockPos crowded = new BlockPos(10, 64, 10);
		BlockPos openSpace = new BlockPos(13, 64, 10);
		List<BlockPos> peers = List.of(new BlockPos(10, 64, 11));

		double crowdedScore = ConstructionSession.scoreCandidateTaskForMinion(10.5D, 64.5D, 10.5D, crowded, peers);
		double openScore = ConstructionSession.scoreCandidateTaskForMinion(10.5D, 64.5D, 10.5D, openSpace, peers);

		assertTrue(openScore < crowdedScore,
			"Joining minions should prefer open nearby workspace over crowding onto a peer's immediate block");
	}

	@Test
	@DisplayName("shouldAllowProximityTakeover enables fast on-site takeover without breaking stalled/absent rules")
	void testFastProximityTakeoverRules() {
		// Too fresh (< 15 ticks): never thrash
		assertFalse(ConstructionSession.shouldAllowProximityTakeover(10L, 4.0D, 400.0D));

		// Fast takeover: age >= 15, requester <= 6m (36 sq), claimant >= 12m (144 sq)
		assertTrue(ConstructionSession.shouldAllowProximityTakeover(20L, 9.0D, 225.0D));

		// Both on-site (claimant 8m = 64 sq): wait for stalled lease (> 200)
		assertFalse(ConstructionSession.shouldAllowProximityTakeover(80L, 4.0D, 64.0D));
		assertTrue(ConstructionSession.shouldAllowProximityTakeover(205L, 4.0D, 64.0D));

		// Standard absent takeover: age >= 60, claimant > 24m (576 sq), requester closer (10m = 100 sq)
		assertFalse(ConstructionSession.shouldAllowProximityTakeover(40L, 100.0D, 900.0D));
		assertTrue(ConstructionSession.shouldAllowProximityTakeover(65L, 100.0D, 900.0D));
	}

	@Test
	@DisplayName("resolveStrippedBasePath handles vanilla and modded stripped_* wood/log/stem/bamboo paths")
	void testResolveStrippedBasePath() {
		assertEquals("oak_log", MinionToolTransformHelper.resolveStrippedBasePath("stripped_oak_log"));
		assertEquals("spruce_wood", MinionToolTransformHelper.resolveStrippedBasePath("stripped_spruce_wood"));
		assertEquals("crimson_stem", MinionToolTransformHelper.resolveStrippedBasePath("stripped_crimson_stem"));
		assertEquals("warped_hyphae", MinionToolTransformHelper.resolveStrippedBasePath("stripped_warped_hyphae"));
		assertEquals("bamboo_block", MinionToolTransformHelper.resolveStrippedBasePath("stripped_bamboo_block"));
		assertNull(MinionToolTransformHelper.resolveStrippedBasePath("oak_log"));
		assertNull(MinionToolTransformHelper.resolveStrippedBasePath("stripped_"));
		assertNull(MinionToolTransformHelper.resolveStrippedBasePath(null));
	}

	@Test
	@DisplayName("resolveWoodLogPrecursorPath resolves *_wood -> *_log and *_hyphae -> *_stem for chest synthesis")
	void testResolveWoodLogPrecursorPath() {
		assertEquals("oak_log", MinionToolTransformHelper.resolveWoodLogPrecursorPath("oak_wood"));
		assertEquals("spruce_log", MinionToolTransformHelper.resolveWoodLogPrecursorPath("spruce_wood"));
		assertEquals("crimson_stem", MinionToolTransformHelper.resolveWoodLogPrecursorPath("crimson_hyphae"));
		assertEquals("warped_stem", MinionToolTransformHelper.resolveWoodLogPrecursorPath("warped_hyphae"));
		assertNull(MinionToolTransformHelper.resolveWoodLogPrecursorPath("oak_log"));
		assertNull(MinionToolTransformHelper.resolveWoodLogPrecursorPath("_wood"));
		assertNull(MinionToolTransformHelper.resolveWoodLogPrecursorPath(null));
	}

	@Test
	@DisplayName("isLikelyStrippableWoodPath limits axe stripping to real wood/log/stem/hyphae/bamboo families")
	void testIsLikelyStrippableWoodPath() {
		assertTrue(MinionToolTransformHelper.isLikelyStrippableWoodPath("oak_log"));
		assertTrue(MinionToolTransformHelper.isLikelyStrippableWoodPath("spruce_wood"));
		assertTrue(MinionToolTransformHelper.isLikelyStrippableWoodPath("crimson_stem"));
		assertTrue(MinionToolTransformHelper.isLikelyStrippableWoodPath("warped_hyphae"));
		assertTrue(MinionToolTransformHelper.isLikelyStrippableWoodPath("bamboo_block"));
		assertTrue(MinionToolTransformHelper.isLikelyStrippableWoodPath("giant_bamboo_block"));
		assertFalse(MinionToolTransformHelper.isLikelyStrippableWoodPath("copper_wire"));
		assertFalse(MinionToolTransformHelper.isLikelyStrippableWoodPath("oak_planks"));
		assertFalse(MinionToolTransformHelper.isLikelyStrippableWoodPath(""));
		assertFalse(MinionToolTransformHelper.isLikelyStrippableWoodPath(null));
	}

	@Test
	@DisplayName("Source contracts wire dynamic proximity commuting, double-chest tool/source lookup, multi-unit stripping, and Survival mainhand preservation")
	void testSourceContracts() throws Exception {
		String sessionSrc = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionSession.java"));
		assertTrue(sessionSrc.contains("ON_SITE_CLAIM_RADIUS"));
		assertTrue(sessionSrc.contains("isMinionWithinOnSiteRadius"));
		assertTrue(sessionSrc.contains("scoreCandidateTaskForMinion"));
		assertTrue(sessionSrc.contains("findApproachPointForMinion"));
		assertTrue(sessionSrc.contains("FAST_TAKEOVER_GRACE_TICKS"));

		String goalSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionBuildGoal.java"));
		assertTrue(goalSrc.contains("tickApproachConstructionSite"));
		assertTrue(goalSrc.contains("isMinionWithinOnSiteRadius"));
		assertFalse(goalSrc.contains(": ItemStack.EMPTY);"),
			"Survival BUILD mode must never overwrite minion mainhand tool with ItemStack.EMPTY after claiming tasks");

		String toolHelperSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionToolTransformHelper.java"));
		assertTrue(toolHelperSrc.contains("ITEM_AXE_STRIP"));
		assertTrue(toolHelperSrc.contains("ITEM_AXE_SCRAPE"));
		assertTrue(toolHelperSrc.contains("ITEM_AXE_WAX_OFF"));
		assertTrue(toolHelperSrc.contains("ITEM_HONEYCOMB_WAX_ON"));
		assertTrue(toolHelperSrc.contains("BLOCK_PUMPKIN_CARVE"));
		assertTrue(toolHelperSrc.contains("ACTIVE_TRANSFORMS"));
		assertTrue(toolHelperSrc.contains("isLikelyStrippableWoodPath"));
		assertTrue(toolHelperSrc.contains("isStrictToolTransformIngredient"));
		assertTrue(toolHelperSrc.contains("getContainerInventory(world, pos)"),
			"Source chest lookup must use getContainerInventory to inspect both halves of double chests");
		assertTrue(toolHelperSrc.contains("resolveWoodLogPrecursorItem"),
			"Stripped wood synthesis must pull raw logs/stems from chests to craft intermediate wood/hyphae");
		assertTrue(toolHelperSrc.contains("int minDesiredCount"),
			"Multi-unit tool transform must support producing >1 unit without early-returning at count == 1");
		assertTrue(toolHelperSrc.contains("ensureRoomForOutputItem"),
			"Full 9-slot backpacks must offload/size pulls so transformed outputs stay in backpack instead of dropping");
		assertTrue(toolHelperSrc.contains("Math.min(16, Math.max(1, minNeeded))"),
			"Source chest pull must size to exact needed count instead of always draining 16 logs");
		int axeToolIdx = toolHelperSrc.indexOf("MinionToolCraftingHelper.ensureTool(minion, world, AxeItem.class, session)", toolHelperSrc.indexOf("// 1. Axe stripping:"));
		int axeSourceIdx = toolHelperSrc.indexOf("ensureSourceItemAvailable(minion, world, strippedSource", toolHelperSrc.indexOf("// 1. Axe stripping:"));
		assertTrue(axeToolIdx > 0 && axeSourceIdx > axeToolIdx,
			"Axe stripping must verify/obtain an axe before pulling logs from chests or crafting wood");

		String toolCraftSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionToolCraftingHelper.java"));
		assertTrue(toolCraftSrc.contains("pullToolFromNearbyContainers"));
		assertTrue(toolCraftSrc.contains("getContainerInventory(world, pos)"),
			"Tool chest lookup must use getContainerInventory to inspect both halves of double chests");
		assertTrue(toolCraftSrc.contains("VILLAGE_CONTAINER_SEARCH_RADIUS"),
			"Tool chest lookup must match full village container search radius (128 blocks) around minion and anchor");
		assertTrue(toolCraftSrc.contains("GOLDEN_AXE"),
			"Modded storage tool extraction must include golden tool variants");

		String storageSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionInventoryStorageHelper.java"));
		int accessibleIdx = storageSrc.indexOf("if (!isAccessibleStorage(world, pos, be))", storageSrc.indexOf("getContainerInventory("));
		int chestInvIdx = storageSrc.indexOf("ChestBlock.getInventory(", storageSrc.indexOf("getContainerInventory("));
		assertTrue(accessibleIdx > 0 && chestInvIdx > accessibleIdx,
			"getContainerInventory must verify isAccessibleStorage (locked chest check) before opening ChestBlock.getInventory");

		String blockTransformSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionBlockTransformHelper.java"));
		assertTrue(blockTransformSrc.contains("MinionToolTransformHelper.tryTransformBlockWithTool"));
		assertTrue(blockTransformSrc.contains("MinionToolTransformHelper.getToolTransformSourceItems"));

		String recipeCraftSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/ModRecipeCraftHelper.java"));
		assertTrue(recipeCraftSrc.contains("MinionToolTransformHelper.tryTransformBlockWithTool"));
		assertTrue(recipeCraftSrc.contains("beforeCount + missing"),
			"RecipeManager tool-transform loop must request exact missing count (beforeCount + missing) for multi-log recipes like stripped wood and hanging signs");
		assertTrue(recipeCraftSrc.contains("tryPrepareRequiredToolTransformedIngredients"),
			"RecipeManager must only trigger tool transforms for direct recipe slots that strictly require transformed items");
		assertTrue(recipeCraftSrc.contains("canSatisfyNonTransformRequirements"),
			"RecipeManager must verify non-transformed slots and fuel are satisfiable before stripping logs or damaging tools");
		assertTrue(recipeCraftSrc.contains("isStrictToolTransformIngredient"),
			"BFS ingredient scavenging must only expand tool-transform sources at depth 0 or for strict transformed ingredients");
		assertTrue(recipeCraftSrc.contains("MinionToolTransformHelper.getToolTransformSourceItems"));

		String gatheringSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionWorldGatheringHelper.java"));
		assertTrue(gatheringSrc.contains("!state.isAir() && !state.isIn(BlockTags.LOGS) && isNaturalStoneOrEarth(state)"),
			"isProtectedBlock solidity check must apply only to quarryable stone/earth, never standing trees or air planting spots");
		assertTrue(gatheringSrc.contains("TREE_HARVEST_SEARCH_RADIUS"),
			"harvestWoodOrAgroForestry must search up to 32 blocks outside chest/build buffers for matching trees");
		assertTrue(gatheringSrc.contains("resolveStrippedSourceItem(item) == null"),
			"isNaturallyOccurringWorldResource must exclude stripped_* logs so minions harvest raw trees instead of hunting wild stripped trees");
		assertTrue(gatheringSrc.contains("Item logItem = stack.getItem();"),
			"convertLogsToPlanks must capture logItem before decrementing so last bamboo block yields 2 planks, not 4");

		String modStorageSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/ModStorageCompat.java"));
		assertTrue(modStorageSrc.contains("if (world == null || pos == null || be == null || be instanceof Inventory)"),
			"ModStorageCompat.isModdedStorage must reject null BlockEntities (such as Composters) to match server storage validation");
	}
}
