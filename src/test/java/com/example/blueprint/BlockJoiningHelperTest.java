package com.example.blueprint;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.block.enums.SlabType;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit & source-contract tests for {@link BlockJoiningHelper} and end-to-end
 * slab stacking, count-stacking, multiface attachment, rail curve/slope updates,
 * dripstone columns, vertical vine/kelp stems, and reverse waterlogging integration.
 */
@DisplayName("BlockJoiningHelper & Multi-Block Stacking Integration")
class BlockJoiningHelperTest {

	@Test
	@DisplayName("computeStackedCount clamps additive stacking to per-block maxima")
	void testComputeStackedCount() {
		assertEquals(2, BlockJoiningHelper.computeStackedCount(1, 1, 2));
		assertEquals(2, BlockJoiningHelper.computeStackedCount(2, 1, 2));
		assertEquals(5, BlockJoiningHelper.computeStackedCount(2, 3, 8));
		assertEquals(8, BlockJoiningHelper.computeStackedCount(6, 5, 8));
		assertEquals(4, BlockJoiningHelper.computeStackedCount(3, 2, 4));
	}

	@Test
	@DisplayName("computeAdditionalCount charges only missing items when merging into existing blocks")
	void testComputeAdditionalCount() {
		assertEquals(2, BlockJoiningHelper.computeAdditionalCount(0, 2));
		assertEquals(1, BlockJoiningHelper.computeAdditionalCount(1, 2));
		assertEquals(0, BlockJoiningHelper.computeAdditionalCount(2, 2));
		assertEquals(3, BlockJoiningHelper.computeAdditionalCount(2, 5));
		assertEquals(0, BlockJoiningHelper.computeAdditionalCount(6, 4));
	}

	@Test
	@DisplayName("computeAreaLayerSlabType fills interior multi-layer slabs as DOUBLE to eliminate air gaps")
	void testComputeAreaLayerSlabType() {
		// Single layer retains half selection
		assertEquals(SlabType.BOTTOM, BlockJoiningHelper.computeAreaLayerSlabType(true, false, true, true, 1));
		assertEquals(SlabType.TOP, BlockJoiningHelper.computeAreaLayerSlabType(false, true, true, true, 1));

		// Multi-layer bottom-slab build: lower layers become DOUBLE, top layer remains BOTTOM
		assertEquals(SlabType.DOUBLE, BlockJoiningHelper.computeAreaLayerSlabType(true, false, true, false, 3));
		assertEquals(SlabType.DOUBLE, BlockJoiningHelper.computeAreaLayerSlabType(true, false, false, false, 3));
		assertEquals(SlabType.BOTTOM, BlockJoiningHelper.computeAreaLayerSlabType(true, false, false, true, 3));

		// Multi-layer top-slab build: bottom layer remains TOP, upper layers become DOUBLE
		assertEquals(SlabType.TOP, BlockJoiningHelper.computeAreaLayerSlabType(false, true, true, false, 3));
		assertEquals(SlabType.DOUBLE, BlockJoiningHelper.computeAreaLayerSlabType(false, true, false, false, 3));
		assertEquals(SlabType.DOUBLE, BlockJoiningHelper.computeAreaLayerSlabType(false, true, false, true, 3));
	}

	@Test
	@DisplayName("computeAreaLayerSnowLayers makes lower layers solid 8-layer snow blocks in multi-layer builds")
	void testComputeAreaLayerSnowLayers() {
		assertEquals(2, BlockJoiningHelper.computeAreaLayerSnowLayers(2, true, 1));
		assertEquals(8, BlockJoiningHelper.computeAreaLayerSnowLayers(2, false, 3));
		assertEquals(2, BlockJoiningHelper.computeAreaLayerSnowLayers(2, true, 3));
	}

	@Test
	@DisplayName("shouldSnapSlabClick snaps only on open vertical inner faces")
	void testShouldSnapSlabClick() {
		assertTrue(BlockJoiningHelper.shouldSnapSlabClick(SlabType.BOTTOM, Direction.UP));
		assertTrue(BlockJoiningHelper.shouldSnapSlabClick(SlabType.TOP, Direction.DOWN));

		assertFalse(BlockJoiningHelper.shouldSnapSlabClick(SlabType.BOTTOM, Direction.DOWN));
		assertFalse(BlockJoiningHelper.shouldSnapSlabClick(SlabType.BOTTOM, Direction.NORTH));
		assertFalse(BlockJoiningHelper.shouldSnapSlabClick(SlabType.TOP, Direction.UP));
		assertFalse(BlockJoiningHelper.shouldSnapSlabClick(SlabType.DOUBLE, Direction.UP));
	}

	@Test
	@DisplayName("canMergeHalfSlabs replaces matching halves and merges opposite halves into DOUBLE")
	void testCanMergeHalfSlabsHalfSlotRule() {
		// Same half replaces same half (does NOT turn BOTTOM+BOTTOM or TOP+TOP into DOUBLE)
		assertFalse(BlockJoiningHelper.canMergeHalfSlabs(SlabType.BOTTOM, SlabType.BOTTOM));
		assertFalse(BlockJoiningHelper.canMergeHalfSlabs(SlabType.TOP, SlabType.TOP));
		assertFalse(BlockJoiningHelper.canMergeHalfSlabs(SlabType.DOUBLE, SlabType.BOTTOM));
		assertFalse(BlockJoiningHelper.canMergeHalfSlabs(SlabType.DOUBLE, SlabType.TOP));

		// Opposite halves or explicit DOUBLE target merge into DOUBLE
		assertTrue(BlockJoiningHelper.canMergeHalfSlabs(SlabType.BOTTOM, SlabType.TOP));
		assertTrue(BlockJoiningHelper.canMergeHalfSlabs(SlabType.TOP, SlabType.BOTTOM));
		assertTrue(BlockJoiningHelper.canMergeHalfSlabs(SlabType.BOTTOM, SlabType.DOUBLE));
		assertTrue(BlockJoiningHelper.canMergeHalfSlabs(SlabType.TOP, SlabType.DOUBLE));
	}

	@Test
	@DisplayName("Bed striding, Cactus checkerboard spacing, and non-stackable surface layer fallbacks work cleanly")
	void testSpecialBlockStridingAndSurfaceLayerRules() {
		// Horizontal bed striding along Z for NORTH/SOUTH and along X for EAST/WEST
		assertTrue(BlockJoiningHelper.shouldIncludeStridedBedCell(0, 0, Direction.NORTH));
		assertFalse(BlockJoiningHelper.shouldIncludeStridedBedCell(0, 1, Direction.NORTH));
		assertTrue(BlockJoiningHelper.shouldIncludeStridedBedCell(1, 0, Direction.SOUTH));
		assertTrue(BlockJoiningHelper.shouldIncludeStridedBedCell(0, 1, Direction.EAST));
		assertFalse(BlockJoiningHelper.shouldIncludeStridedBedCell(1, 0, Direction.WEST));

		// Cactus checkerboard spacing in multi-column Area Fills prevents adjacent cacti from breaking
		assertTrue(BlockJoiningHelper.shouldIncludeCactusCell(0, 0, 1, 1));
		assertTrue(BlockJoiningHelper.shouldIncludeCactusCell(0, 0, 3, 3));
		assertFalse(BlockJoiningHelper.shouldIncludeCactusCell(1, 0, 3, 3));
		assertTrue(BlockJoiningHelper.shouldIncludeCactusCell(1, 1, 3, 3));
		assertFalse(BlockJoiningHelper.shouldIncludeCactusCell(0, 1, 3, 3));

		// Surface-only fallback: floor attachments use bottom layer, ceiling attachments use top layer
		assertTrue(BlockJoiningHelper.shouldIncludeSurfaceOnlyLayer(true, false, false));
		assertFalse(BlockJoiningHelper.shouldIncludeSurfaceOnlyLayer(false, true, false));
		assertTrue(BlockJoiningHelper.shouldIncludeSurfaceOnlyLayer(false, true, true));
		assertFalse(BlockJoiningHelper.shouldIncludeSurfaceOnlyLayer(true, false, true));
	}

	@Test
	@DisplayName("Source contracts wire BlockJoiningHelper across selection, holograms, blueprints, session, and MinionBuildGoal")
	void testSourceContracts() throws Exception {
		String helperSrc = Files.readString(Path.of("src/main/java/com/example/blueprint/BlockJoiningHelper.java"));
		assertTrue(helperSrc.contains("SlabBlock"));
		assertTrue(helperSrc.contains("SnowBlock.LAYERS"));
		assertTrue(helperSrc.contains("CandleBlock.CANDLES"));
		assertTrue(helperSrc.contains("SeaPickleBlock.PICKLES"));
		assertTrue(helperSrc.contains("TurtleEggBlock.EGGS"));
		assertTrue(helperSrc.contains("FlowerbedBlock.FLOWER_AMOUNT"));
		assertTrue(helperSrc.contains("MultifaceGrowthBlock"));
		assertTrue(helperSrc.contains("VineBlock"));
		assertTrue(helperSrc.contains("AbstractRailBlock"));
		assertTrue(helperSrc.contains("RailPlacementHelper"));
		assertTrue(helperSrc.contains("PointedDripstoneBlock"));
		assertTrue(helperSrc.contains("ScaffoldingBlock"));
		assertTrue(helperSrc.contains("SnowyBlock"));
		assertTrue(helperSrc.contains("BigDripleafBlock"));
		assertTrue(helperSrc.contains("resolveTerrainUnderfillState"));
		assertTrue(helperSrc.contains("isNonVerticallyStackableBlock"));
		assertTrue(helperSrc.contains("shouldIncludeAreaFillCell"));
		assertTrue(helperSrc.contains("attachDirectionalBlockToValidSurface"));
		assertTrue(helperSrc.contains("CampfireBlock.LIT"));
		assertTrue(helperSrc.contains("updateDripstoneColumn"));
		assertTrue(helperSrc.contains("isStemSatisfyingTip"));
		assertTrue(helperSrc.contains("Properties.WATERLOGGED"));
		assertTrue(helperSrc.contains("canSnapFloatingAreaBoxOntoBottomSlabs"));
		assertTrue(helperSrc.contains("shouldSnapCaptureClickOntoBlock"));
		assertTrue(helperSrc.contains("resolveCaptureClickPos"));
		assertTrue(helperSrc.contains("resolveBlueprintAnchorClickPos"));

		String scepterSrc = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterAreaSelectionHelper.java"));
		assertTrue(scepterSrc.contains("resolveBuildAreaClickPos"));

		String worldInteractSrc = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterWorldInteractionHelper.java"));
		assertTrue(worldInteractSrc.contains("resolveBlueprintAnchorClickPos"));

		String modSrc = Files.readString(Path.of("src/main/java/com/example/ExampleMod.java"));
		assertTrue(modSrc.contains("resolveBuildAreaClickPos"));
		assertTrue(modSrc.contains("BUILD_CORNER_ORIGIN_RECORDER"));
		assertTrue(modSrc.contains("shouldSnapCaptureClickOntoBlock"));

		String clientSrc = Files.readString(Path.of("src/client/java/com/example/client/ExampleModClient.java"));
		assertTrue(clientSrc.contains("CLIENT_BUILD_FILL_BLOCK_SUPPLIER"));
		assertTrue(clientSrc.contains("resolveBuildAreaClickPos"));
		assertTrue(clientSrc.contains("recordCornerClickOrigin"));
		assertTrue(clientSrc.contains("resolveCaptureClickPos"));
		assertTrue(clientSrc.contains("resolveBlueprintAnchorClickPos"));

		String trackerSrc = Files.readString(Path.of("src/client/java/com/example/client/renderer/ClientBuildCaptureTracker.java"));
		assertTrue(trackerSrc.contains("reEvaluateCornersForSelectedBlock"));

		String modalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BuildAreaConfirmModalScreen.java"));
		assertTrue(modalSrc.contains("reSyncCornersForSelectedBlock"));

		String hologramSrc = Files.readString(Path.of("src/client/java/com/example/client/renderer/BlueprintHologramRenderer.java"));
		assertTrue(hologramSrc.contains("resolveAreaFillStateAt"));
		assertTrue(hologramSrc.contains("resolveBuildAreaClickPos"));
		assertTrue(hologramSrc.contains("shouldIncludeAreaFillCell"));
		assertTrue(hologramSrc.contains("resolveCaptureClickPos"));
		assertTrue(hologramSrc.contains("resolveBlueprintAnchorClickPos"));
		assertTrue(hologramSrc.contains("ConstructionSession.isSatisfiedBlockState"));

		String blueprintSrc = Files.readString(Path.of("src/main/java/com/example/blueprint/StructureBlueprint.java"));
		assertTrue(blueprintSrc.contains("BlockJoiningHelper.resolveAreaFillStateAt"));
		assertTrue(blueprintSrc.contains("BlockJoiningHelper.shouldIncludeAreaFillCell"));
		assertTrue(blueprintSrc.contains("BlockJoiningHelper.getAdditionalItemCount"));
		assertTrue(blueprintSrc.contains("BlockJoiningHelper.getRequiredItemCountForState"));

		String managerSrc = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionManager.java"));
		assertTrue(managerSrc.contains("createAreaFillBlueprint(\n\t\t\tworld,"));
		assertTrue(managerSrc.contains("canSnapFloatingAreaBoxOntoBottomSlabs"));
		assertTrue(managerSrc.contains("getBlockCount() == 0"));

		String sessionSrc = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionSession.java"));
		assertTrue(sessionSrc.contains("AbstractRailBlock"));
		assertTrue(sessionSrc.contains("PointedDripstoneBlock"));
		assertTrue(sessionSrc.contains("ScaffoldingBlock"));
		assertTrue(sessionSrc.contains("VineBlock"));
		assertTrue(sessionSrc.contains("SnowyBlock"));
		assertTrue(sessionSrc.contains("CampfireBlock"));
		assertTrue(sessionSrc.contains("isStemSatisfyingTip"));
		assertTrue(sessionSrc.contains("MultifaceGrowthBlock"));
		assertTrue(sessionSrc.contains("Properties.WATERLOGGED"));

		String goalSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionBuildGoal.java"));
		assertTrue(goalSrc.contains("BlockJoiningHelper.resolvePlacementState"));
		assertTrue(goalSrc.contains("BlockJoiningHelper.getAdditionalItemCount"));
		assertTrue(goalSrc.contains("BlockJoiningHelper.updateJoinedNeighbors"));
		assertTrue(goalSrc.contains("preserveExistingJoinTarget"));
		assertTrue(goalSrc.contains("partialMultiItemPlacement"));
		assertTrue(goalSrc.contains("withStackCount"));
		assertTrue(goalSrc.contains("FluidFillable"));
		assertTrue(goalSrc.contains("PitcherCropBlock"));
	}

	@Test
	@DisplayName("Area Mode supports vanilla & modded plants, non-BlockItem placeables, category tabs, and sizeY >= 1 surface checks")
	void testPlantsAndSurfaceRestrictedAreaSupport() throws Exception {
		// Null-safe classification & requirement fallbacks (safe in headless unit tests without full registry bootstrap)
		assertFalse(BlueprintBlock.isPlantOrSurfaceRestrictedBlock(null));
		assertNull(BlueprintBlock.describeSurfaceRequirement(null));
		assertTrue(BlueprintBlock.isAreaPickerHiddenInternalVariant(null));
		assertFalse(BlockJoiningHelper.isNonVerticallyStackableBlock(null));
		assertFalse(BlockJoiningHelper.shouldIncludeAreaFillCell(
			null, net.minecraft.util.math.BlockPos.ORIGIN, null, null, true, true, 1, 1, 1, 0, 0, 0
		));

		// Complete category filter tabs exist cleanly in BlockPickerModalScreen
		assertEquals("All", com.example.client.gui.BlockPickerModalScreen.CategoryFilter.ALL.label());
		assertEquals("Blocks", com.example.client.gui.BlockPickerModalScreen.CategoryFilter.BLOCKS.label());
		assertEquals("Plants & Items", com.example.client.gui.BlockPickerModalScreen.CategoryFilter.PLANTS_AND_ITEMS.label());

		// Wiring & non-BlockItem / modded item / surface-check contracts across modules
		String bpBlockSrc = Files.readString(Path.of("src/main/java/com/example/blueprint/BlueprintBlock.java"));
		assertTrue(bpBlockSrc.contains("Blocks.TRIPWIRE"));
		assertTrue(bpBlockSrc.contains("Blocks.POWDER_SNOW"));
		assertTrue(bpBlockSrc.contains("Items.POWDER_SNOW_BUCKET"));
		assertTrue(bpBlockSrc.contains("isAreaPickerHiddenInternalVariant"));
		assertTrue(bpBlockSrc.contains("isPlantOrSurfaceRestrictedBlock"));
		assertTrue(bpBlockSrc.contains("describeSurfaceRequirement"));
		assertTrue(bpBlockSrc.contains("public static BlueprintBlock of(BlockState state)"));

		String pickerSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BlockPickerModalScreen.java"));
		assertTrue(pickerSrc.contains("PLANTS_AND_ITEMS"));
		assertTrue(pickerSrc.contains("Blocks.TRIPWIRE"));
		assertTrue(pickerSrc.contains("Blocks.POWDER_SNOW"));
		assertTrue(pickerSrc.contains("describeSurfaceRequirement"));
		assertTrue(pickerSrc.contains("isAreaPickerHiddenInternalVariant"));

		String confirmSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BuildAreaConfirmModalScreen.java"));
		assertTrue(confirmSrc.contains("Blocks.TRIPWIRE"));
		assertTrue(confirmSrc.contains("Blocks.POWDER_SNOW"));
		assertTrue(confirmSrc.contains("describeSurfaceRequirement"));

		String helperSrc = Files.readString(Path.of("src/main/java/com/example/blueprint/BlockJoiningHelper.java"));
		assertTrue(helperSrc.contains("canStackVerticalGroundPlantAt"));
		assertTrue(helperSrc.contains("canStackVerticalCeilingPlantAt"));
		assertTrue(helperSrc.contains("canCactusExistInArea"));
		assertTrue(helperSrc.contains("SugarCaneBlock"));
		assertTrue(helperSrc.contains("BambooBlock"));
		assertTrue(helperSrc.contains("TwistingVinesBlock"));
		assertTrue(helperSrc.contains("WeepingVinesBlock"));
		assertTrue(helperSrc.contains("ChorusFlowerBlock"));

		String editorSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/Area3DEditorWidget.java"));
		assertTrue(editorSrc.contains("isCellAllowedForPlacement"));
		assertTrue(editorSrc.contains("resolveCellTargetState"));

		String sessionSrc = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionSession.java"));
		assertTrue(sessionSrc.contains("&& !targetState.canPlaceAt(world, targetPos)"),
			"Modded crops planted on custom modded farmland must validate via canPlaceAt");

		String goalSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionBuildGoal.java"));
		assertTrue(goalSrc.contains("Items.POWDER_SNOW_BUCKET"));

		String hologramSrc = Files.readString(Path.of("src/client/java/com/example/client/renderer/BlueprintHologramRenderer.java"));
		assertTrue(hologramSrc.contains("isAllSurfaceRestrictedBlueprint"));
		assertTrue(hologramSrc.contains("!isSurfaceRestricted"));
		assertTrue(hologramSrc.contains("ClientConstructionTracker.getAreaBlueprint"));

		String cmSrc = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionManager.java"));
		assertTrue(cmSrc.contains("resolveSyncAreaBlocks"));
	}
}
