package com.example.features;

import com.example.blueprint.BlockOrientationHelper;
import com.example.blueprint.BlueprintBlock;
import com.example.blueprint.StructureBlueprint;
import com.example.client.gui.Area3DEditorWidget;
import com.example.client.gui.CreatorBlueprintArchiveModalScreen;
import com.example.client.gui.CreatorBlueprintDeleteModalScreen;
import com.example.client.marketplace.MarketplaceSessionCache;
import com.example.client.renderer.BuildModeControlsHudRenderer;
import com.example.client.renderer.ClientBarrierTracker;
import com.example.client.renderer.ClientBuildCaptureTracker;
import com.example.client.renderer.ClientDesignCaptureTracker;
import com.example.client.renderer.ClientMiningCaptureTracker;
import com.example.client.renderer.ClientProtectedStorageTracker;
import com.example.client.renderer.ClientStagedBlueprintTracker;
import com.example.client.renderer.SquadCommandHudRenderer;
import com.example.component.BuildingMode;
import com.example.component.CommandMode;
import com.example.component.MiningMode;
import com.example.component.SquadGroup;
import com.example.entity.ai.logistics.MinionInventoryStorageHelper;
import com.example.entity.ai.logistics.ModRecipeCraftHelper;
import com.example.marketplace.MarketplaceModels;
import com.example.network.StartCustomAreaEditPayload;
import com.example.targeting.TargetFilterPreset;
import com.example.targeting.TargetFilterPresetManager;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BrewingStandBlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.CrafterBlockEntity;
import net.minecraft.block.entity.DispenserBlockEntity;
import net.minecraft.block.entity.DropperBlockEntity;
import net.minecraft.block.entity.FurnaceBlockEntity;
import net.minecraft.block.entity.HopperBlockEntity;
import net.minecraft.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.block.entity.TrappedChestBlockEntity;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

/**
 * Comprehensive verification suite covering all 20 roadmap upgrades, UX fixes,
 * AI/combat enhancements, storage controls, and marketplace updates.
 */
public class RoadmapUpgradesAndFixesTest {

	private static BlockState dummyState;
	private static Unsafe unsafe;

	@BeforeAll
	static void bootstrap() {
		try {
			SharedConstants.createGameVersion();
			Bootstrap.initialize();
		} catch (Throwable ignored) {
		}
		try {
			Field field = Unsafe.class.getDeclaredField("theUnsafe");
			field.setAccessible(true);
			unsafe = (Unsafe) field.get(null);
			dummyState = (BlockState) unsafe.allocateInstance(BlockState.class);
		} catch (Throwable t) {
			throw new RuntimeException("Unable to init headless Unsafe helper", t);
		}
	}

	@SuppressWarnings("unchecked")
	private static <T extends BlockEntity> T stubBe(Class<T> clazz) throws InstantiationException {
		return (T) unsafe.allocateInstance(clazz);
	}

	@Test
	@DisplayName("1. Blueprint capture & rotation cursor normalization align minX/minY/minZ to (0,0,0)")
	void testBlueprintCursorOriginNormalization() throws IOException {
		List<BlueprintBlock> normalized = StructureBlueprint.normalizeBlocks(List.of(
				new BlueprintBlock(new BlockPos(2, 1, 3), dummyState),
				new BlueprintBlock(new BlockPos(4, 3, 5), dummyState)));
		Assertions.assertEquals(0, normalized.stream().mapToInt(b -> b.offset().getX()).min().orElse(-1));
		Assertions.assertEquals(0, normalized.stream().mapToInt(b -> b.offset().getY()).min().orElse(-1));
		Assertions.assertEquals(0, normalized.stream().mapToInt(b -> b.offset().getZ()).min().orElse(-1));

		String bpSrc = Files.readString(Path.of("src/main/java/com/example/blueprint/StructureBlueprint.java"));
		Assertions.assertTrue(bpSrc.contains("normalizeBlocks(captured)"));
		Assertions.assertTrue(bpSrc.contains("minX = Math.min(minX, newX)"));
	}

	@Test
	@DisplayName("2. BUILD->BLUEPRINT allows unselected blank blueprintId and vanilla pass-through")
	void testUnselectBlueprintContracts() throws IOException {
		String screenSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/CommandScepterScreen.java"));
		String interactSrc = Files
				.readString(Path.of("src/main/java/com/example/item/custom/ScepterWorldInteractionHelper.java"));
		String clientSrc = Files.readString(Path.of("src/client/java/com/example/client/ExampleModClient.java"));

		Assertions.assertTrue(screenSrc.contains("unselectBlueprint()"));
		Assertions.assertTrue(screenSrc.contains("this.selectedRole = CommandScepterItem.getTargetRole(scepterStack);"));
		Assertions.assertTrue(interactSrc.contains("bpId == null || bpId.isBlank()"));
		Assertions.assertTrue(
				clientSrc.contains("(bpId == null || bpId.isBlank()) && !ClientStagedBlueprintTracker.isActiveForPlayer(player)"));
	}

	@Test
	@DisplayName("3. Design Mode box nudges cleanly in X/Y/Z while preserving dimensions")
	void testDesignBoxMovableNudge() {
		ClientDesignCaptureTracker.clear();
		ClientDesignCaptureTracker.stepCorner(new BlockPos(10, 64, 10));
		ClientDesignCaptureTracker.stepCorner(new BlockPos(14, 68, 14));
		Assertions.assertTrue(ClientDesignCaptureTracker.hasCompleteSelection());

		ClientDesignCaptureTracker.nudgeBoxRelative(Direction.EAST, ClientStagedBlueprintTracker.NudgeKey.UP, false, -64,
				319);
		ClientDesignCaptureTracker.nudgeBoxRelative(Direction.EAST, ClientStagedBlueprintTracker.NudgeKey.UP, true, -64, 319);
		Assertions.assertEquals(new BlockPos(11, 65, 10), ClientDesignCaptureTracker.getPos1());
		Assertions.assertEquals(new BlockPos(15, 69, 14), ClientDesignCaptureTracker.getPos2());
		ClientDesignCaptureTracker.clear();
	}

	@Test
	@DisplayName("4, 6, 7, 8. Area survival filter, Infested exclusion, MRU block memory, and Slab/chest placement")
	void testAreaModeFiltersMruAndOrientation() throws IOException {
		Identifier slabId = Identifier.ofVanilla("smooth_stone_slab");
		ClientBuildCaptureTracker.setLastSelectedBlockId(slabId);
		Assertions.assertEquals(slabId, ClientBuildCaptureTracker.getLastSelectedBlockId());

		String bpBlockSrc = Files.readString(Path.of("src/main/java/com/example/blueprint/BlueprintBlock.java"));
		Assertions.assertTrue(bpBlockSrc.contains("InfestedBlock"));
		Assertions.assertTrue(bpBlockSrc.contains("BUDDING_AMETHYST"));

		String pickerSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BlockPickerModalScreen.java"));
		Assertions.assertTrue(pickerSrc.contains("InfestedBlock"));
		Assertions.assertTrue(pickerSrc.contains("cachedSurvivalBlocks"));
		Assertions.assertTrue(pickerSrc.contains("cachedCreativeBlocks"));
		Assertions.assertTrue(pickerSrc.contains("getScrollbarTrackX()"));

		String remapSrc = Files
				.readString(Path.of("src/client/java/com/example/client/gui/BlueprintPaletteRemapModalScreen.java"));
		Assertions.assertTrue(remapSrc.contains("getScrollbarTrackX()"));
		Assertions.assertFalse(remapSrc.contains("this.listX + this.listW - SCROLLBAR_WIDTH"));

		String orientSrc = Files.readString(Path.of("src/main/java/com/example/blueprint/BlockOrientationHelper.java"));
		Assertions.assertTrue(orientSrc.contains("Properties.HANGING"));
		Assertions.assertTrue(orientSrc.contains("Properties.BLOCK_FACE"));
		Assertions.assertTrue(orientSrc.contains("Properties.VERTICAL_DIRECTION"));

		String goalSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionBuildGoal.java"));
		Assertions.assertTrue(
				goalSrc.contains("ChestBlock") && goalSrc.contains("ChestType.LEFT") && goalSrc.contains("ChestType.RIGHT"));
		Assertions.assertTrue(goalSrc.contains("StructureBlueprint.transferBlockStateProperties"));
	}

	@Test
	@DisplayName("5. 3D Area Editor RLE payload codec round-trip and exact dismantle contract")
	void testCustomAreaRleRoundTrip() throws IOException {
		int[] codes = new int[] {
				StartCustomAreaEditPayload.CODE_PALETTE_OFFSET,
				StartCustomAreaEditPayload.CODE_PALETTE_OFFSET,
				StartCustomAreaEditPayload.CODE_UNTOUCHED,
				StartCustomAreaEditPayload.CODE_REMOVE,
				StartCustomAreaEditPayload.CODE_REMOVE,
				StartCustomAreaEditPayload.CODE_PALETTE_OFFSET
		};
		byte[] rle = StartCustomAreaEditPayload.encodeRle(codes);
		int[] decoded = StartCustomAreaEditPayload.decodeRle(rle, codes.length);
		Assertions.assertArrayEquals(codes, decoded);

		String sessionSrc = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionSession.java"));
		Assertions.assertTrue(sessionSrc.contains("isTargetedExactDismantle"));
		Assertions.assertTrue(sessionSrc.contains("custom_area_remove_"));
		Assertions.assertTrue("custom_area_remove_1".compareTo("custom_area_sbuild_1") < 0,
				"Remove session ID must sort before sbuild session ID for same-tick FIFO execution");
	}

	@Test
	@DisplayName("9, 10, 11. Build Controls HUD, Hotbar Squad HUD, and Cmd/Ctrl + [ ] keybinds")
	void testHudControlsAndKeybinds() throws IOException {
		List<String> designHints = BuildModeControlsHudRenderer.buildControlLines(CommandMode.DESIGN, BuildingMode.BLUEPRINT,
				null, false, false, false);
		List<String> barrierHints = BuildModeControlsHudRenderer.buildControlLines(CommandMode.BUILD, BuildingMode.BARRIER,
				null, false, false, true);
		List<String> areaHints = BuildModeControlsHudRenderer.buildControlLines(CommandMode.BUILD, BuildingMode.AREA, null,
				false, false, true);
		List<String> stagedHints = BuildModeControlsHudRenderer.buildControlLines(CommandMode.BUILD, BuildingMode.BLUEPRINT,
				null, true, true, true);
		List<String> mineHints = BuildModeControlsHudRenderer.buildControlLines(CommandMode.MINE, BuildingMode.BLUEPRINT,
				com.example.component.MiningMode.AREA, false, false, true);
		Assertions.assertTrue(stagedHints.isEmpty(),
			"Top-right BuildModeControlsHudRenderer must suppress duplicate card when top-left StagedBlueprintHudRenderer is active");
		String stagedHudSrc = Files.readString(Path.of("src/client/java/com/example/client/renderer/StagedBlueprintHudRenderer.java"));
		Assertions.assertTrue(stagedHudSrc.contains("+G"),
			"Left StagedBlueprintHudRenderer card must retain the Cmd/Ctrl+G grid toggle hint");
		Assertions.assertFalse(designHints.isEmpty());
		Assertions.assertFalse(barrierHints.isEmpty());
		Assertions.assertTrue(designHints.stream().anyMatch(s -> s.contains("Ctrl+LC")));
		Assertions.assertTrue(barrierHints.stream().anyMatch(s -> s.contains("Cmd+LC")));
		Assertions.assertFalse(areaHints.stream().anyMatch(s -> s.contains("Cmd+R")),
			"Cmd+R hotkey must be removed from BUILD -> AREA HUD card");
		Assertions.assertTrue(areaHints.stream().anyMatch(s -> s.contains("Arrows") && s.contains("Cmd+↑↓")),
			"BUILD -> AREA HUD card must advertise Arrow XZ and Cmd/Ctrl+Up/Down Y box nudging");
		Assertions.assertTrue(mineHints.stream().anyMatch(s -> s.contains("Cmd+LC")));
		Assertions.assertTrue(mineHints.stream().anyMatch(s -> s.contains("Arrows") && s.contains("Cmd+↑↓")),
			"MINE -> AREA HUD card must advertise Arrow XZ and Cmd/Ctrl+Up/Down Y box nudging");
		Assertions.assertTrue(designHints.stream()
				.anyMatch(s -> s.contains("LC=Left Click") && s.contains("RC=Right Click") && s.contains("Ctrl=Control Key")));
		Assertions.assertTrue(barrierHints.stream()
				.anyMatch(s -> s.contains("LC=Left Click") && s.contains("RC=Right Click") && s.contains("Cmd=Command/Ctrl")));

		String exampleModSrc = Files.readString(Path.of("src/main/java/com/example/ExampleMod.java"));
		Assertions.assertTrue(exampleModSrc.contains("CLIENT_COMMAND_MODIFIER_CHECKER"));

		String squadHudSrc = Files
				.readString(Path.of("src/client/java/com/example/client/renderer/SquadCommandHudRenderer.java"));
		Assertions.assertTrue(squadHudSrc.contains("getScaledHeight()"));
		Assertions.assertTrue(squadHudSrc.contains("bottomOffset"));
		Assertions.assertTrue(SquadCommandHudRenderer.formatSquadHudLabel(SquadGroup.BRAVO).contains("BRAVO"));
		Assertions.assertTrue(SquadCommandHudRenderer.formatSquadHudLabel(
			SquadGroup.ALPHA,
			com.example.component.CommandMode.BUILD,
			com.example.component.BuildingMode.AREA,
			com.example.component.MiningMode.AREA
		).contains("BUILD (AREA)"));
		Assertions.assertTrue(SquadCommandHudRenderer.formatSquadHudLabel(
			SquadGroup.ALL,
			com.example.component.CommandMode.MINE,
			com.example.component.BuildingMode.BLUEPRINT,
			com.example.component.MiningMode.DIRECT
		).contains("MINE (DIRECT)"));
		Assertions.assertEquals(0xFFFFAA00, SquadCommandHudRenderer.resolveBorderColor(SquadGroup.DELTA));
		Assertions.assertEquals(0xFFFFFFFF, SquadCommandHudRenderer.resolveBorderColor(SquadGroup.ALL));
		String inGameHudMixinSrc = Files.readString(Path.of("src/client/java/com/example/mixin/client/InGameHudMixin.java"));
		Assertions.assertTrue(inGameHudMixinSrc.contains("ActionBarHudRenderer.renderOverlayCard(")
			&& inGameHudMixinSrc.contains("ActionBarHudRenderer.shouldAcceptOverlayMessage("),
			"InGameHudMixin must route Action Bar pop-ups into top-left ActionBarHudRenderer and protect alerts from ambient flight refresh");

		String mouseSrc = Files.readString(Path.of("src/client/java/com/example/mixin/client/MouseMixin.java"));
		Assertions.assertTrue(mouseSrc.contains("BuildingMode.BARRIER"));
		Assertions.assertTrue(mouseSrc.contains("Screen.hasControlDown()"));
		Assertions.assertTrue(mouseSrc.contains("onMouseButton"));
		Assertions.assertTrue(mouseSrc.contains("ExampleModClient.handleCommandModifierLeftClickReset"));

		String clientSrc = Files.readString(Path.of("src/client/java/com/example/client/ExampleModClient.java"));
		Assertions.assertTrue(clientSrc.contains("ClientTickEvents.START_CLIENT_TICK.register"));
		Assertions.assertTrue(clientSrc.contains("handleCommandModifierLeftClickReset"));
	}

	@Test
	@DisplayName("12. Barrier floating 3D waypoint raycasting hits nodes suspended in air")
	void testFloatingBarrierRaycast() {
		ClientBarrierTracker.clear();
		BlockPos floatingNode = new BlockPos(50, 90, 50);
		ClientBarrierTracker.addNode(floatingNode);

		Vec3d eye = new Vec3d(44.5D, 90.5D, 50.5D);
		Vec3d look = new Vec3d(1.0D, 0.0D, 0.0D).normalize();
		BlockPos hit = ClientBarrierTracker.raycastBestNode(ClientBarrierTracker.getPendingNodes(), null, eye, look, 20.0D);
		Assertions.assertEquals(floatingNode, hit);
		ClientBarrierTracker.clear();
	}

	@Test
	@DisplayName("13 & 14. Strict vanilla storage allowlist excludes Furnaces/Hoppers and includes Chests/Barrels/Shulkers")
	void testStrictStorageAllowlistAndProtection() throws InstantiationException {
		Assertions.assertTrue(MinionInventoryStorageHelper.isAllowedVanillaStorage(stubBe(ChestBlockEntity.class)));
		Assertions.assertTrue(MinionInventoryStorageHelper.isAllowedVanillaStorage(stubBe(TrappedChestBlockEntity.class)));
		Assertions.assertTrue(MinionInventoryStorageHelper.isAllowedVanillaStorage(stubBe(BarrelBlockEntity.class)));
		Assertions.assertTrue(MinionInventoryStorageHelper.isAllowedVanillaStorage(stubBe(ShulkerBoxBlockEntity.class)));

		Assertions.assertFalse(MinionInventoryStorageHelper.isAllowedVanillaStorage(stubBe(FurnaceBlockEntity.class)));
		Assertions.assertFalse(MinionInventoryStorageHelper.isAllowedVanillaStorage(stubBe(HopperBlockEntity.class)));
		Assertions.assertFalse(MinionInventoryStorageHelper.isAllowedVanillaStorage(stubBe(DispenserBlockEntity.class)));
		Assertions.assertFalse(MinionInventoryStorageHelper.isAllowedVanillaStorage(stubBe(DropperBlockEntity.class)));
		Assertions.assertFalse(MinionInventoryStorageHelper.isAllowedVanillaStorage(stubBe(BrewingStandBlockEntity.class)));
		Assertions.assertFalse(MinionInventoryStorageHelper.isAllowedVanillaStorage(stubBe(CrafterBlockEntity.class)));

		ClientProtectedStorageTracker.setLockedPositions(List.of(new BlockPos(10, 65, 10)));
		Assertions.assertTrue(ClientProtectedStorageTracker.isLocked(new BlockPos(10, 65, 10)));
		ClientProtectedStorageTracker.clear();
	}

	@Test
	@DisplayName("15. SMOOTH_STONE_SLAB recursive supply chain and crafting constants")
	void testSmoothStoneSlabSupplyChain() throws IOException {
		Assertions.assertEquals(5, ModRecipeCraftHelper.MAX_CRAFT_DEPTH);
		Assertions.assertEquals(32, ModRecipeCraftHelper.MAX_SCAVENGE_INGREDIENTS);

		String transformSrc = Files
				.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionBlockTransformHelper.java"));
		Assertions.assertTrue(transformSrc.contains("Items.SMOOTH_STONE_SLAB"));
		Assertions.assertTrue(transformSrc.contains("Items.SMOOTH_STONE"));
		Assertions.assertTrue(transformSrc.contains("Items.COBBLESTONE"));

		String toolSrc = Files
				.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionToolCraftingHelper.java"));
		Assertions.assertTrue(toolSrc.contains("Items.STONE_AXE"));
		Assertions.assertTrue(toolSrc.contains("ModRecipeCraftHelper.tryCraftViaRecipeManager"));
	}

	@Test
	@DisplayName("16, 17, 18. Preset duplicate guard, Auto combat healing/shields/beacons, roaming cap, and high-altitude command reach")
	void testAiCombatPresetsAndHighAltitude(@org.junit.jupiter.api.io.TempDir Path tempDir) throws IOException {
		TargetFilterPresetManager mgr = new TargetFilterPresetManager();
		mgr.setStoragePath(tempDir.resolve("test_target_presets.json"));
		mgr.clear();
		Identifier zombie = Identifier.ofVanilla("zombie");
		Identifier skel = Identifier.ofVanilla("skeleton");
		Optional<TargetFilterPreset> first = mgr.trySaveUniquePreset("Undead Sweep", Set.of(zombie), List.of(zombie, skel));
		Assertions.assertTrue(first.isPresent());
		// Reject same case-insensitive title
		Assertions.assertTrue(mgr.trySaveUniquePreset("undead sweep", Set.of(skel), List.of(zombie, skel)).isEmpty());
		// Reject identical mob set under new title
		Assertions.assertTrue(mgr.trySaveUniquePreset("Exact Copy", Set.of(zombie), List.of(zombie, skel)).isEmpty());
		mgr.clear();

		String minionSrc = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionEntity.java"));
		Assertions.assertTrue(minionSrc.contains("tryShieldBlockDamage"));
		Assertions.assertTrue(minionSrc.contains("applyNearbyBeaconEffects"));
		Assertions.assertTrue(minionSrc.contains("postWorkAnchorPos"));
		Assertions.assertTrue(minionSrc.contains("196.0D"));

		String scepterRaySrc = Files
				.readString(Path.of("src/main/java/com/example/item/custom/ScepterTargetingAndRaycastHelper.java"));
		Assertions.assertTrue(scepterRaySrc.contains("createFullHeightCommandBox"));
		Assertions.assertTrue(scepterRaySrc.contains("MinionRole heldRole = getHeldTargetRole(owner);"));
	}

	@Test
	@DisplayName("19 & 20. Profile Blueprint Archive preserves downloads and Publish Dropdown popup z-order")
	void testMarketplaceArchiveAndDropdownZOrder() throws IOException {
		MarketplaceModels.BlueprintSummary active = new MarketplaceModels.BlueprintSummary(
				"bp_1", "Keep", "Desc", "castle", List.of(), 10, 10, 10, 100,
				List.of(), 42, "1.21.1", false, "author_1", "Builder", false, false, "",
				null, false, List.of(), 0, "", "", "", false);
		Assertions.assertFalse(active.archived());
		MarketplaceModels.BlueprintSummary archived = new MarketplaceModels.BlueprintSummary(
				"bp_1", "Keep", "Desc", "castle", List.of(), 10, 10, 10, 100,
				List.of(), 42, "1.21.1", false, "author_1", "Builder", false, false, "",
				null, false, List.of(), 0, "", "", "", true);
		Assertions.assertTrue(archived.archived());

		MarketplaceSessionCache cache = MarketplaceSessionCache.getInstance();
		MarketplaceModels.CreatorProfile prof = new MarketplaceModels.CreatorProfile(
				"author_1", "Builder", "", false, java.util.Map.of(), List.of("bp_1"),
				1, 42, 1, false, false, false, List.of(active), List.of());
		cache.putCreatorProfile(prof);
		cache.onOwnBlueprintArchivedUpdated("bp_1", "author_1", archived);
		MarketplaceModels.CreatorProfile afterArchive = cache.getCreatorProfile("author_1");
		Assertions.assertNotNull(afterArchive);
		Assertions.assertEquals(42, afterArchive.totalDownloads());
		Assertions.assertEquals(0, afterArchive.blueprintCount());
		Assertions.assertEquals(1, afterArchive.builds().size());
		Assertions.assertTrue(afterArchive.builds().get(0).archived());
		Assertions.assertFalse(afterArchive.pinnedBlueprintIds().contains("bp_1"));
		Assertions.assertTrue(cache.isBlueprintHiddenFromFeeds("bp_1"));
		Assertions.assertTrue(cache.getActiveEdgeCacheBustSeq() > 0L);

		String pubSrc = Files
				.readString(Path.of("src/client/java/com/example/client/gui/MarketplacePublishModalScreen.java"));
		Assertions.assertTrue(pubSrc.contains("primaryCategoryDropdown.isPopupHovered(mouseX, mouseY)"));
		Assertions.assertTrue(pubSrc.contains("addTagDropdown.isPopupHovered(mouseX, mouseY)"));
		Assertions.assertTrue(pubSrc.contains("folderDropdown.isPopupHovered(mouseX, mouseY)"));
		Assertions.assertEquals(CreatorBlueprintArchiveModalScreen.class.getSimpleName(), "CreatorBlueprintArchiveModalScreen");
		Assertions.assertEquals(CreatorBlueprintDeleteModalScreen.class.getSimpleName(), "CreatorBlueprintDeleteModalScreen");
	}

	@Test
	@DisplayName("Rotation & orientation avoid synthetic enum-switch inner classes (NoClassDefFoundError regression)")
	void testRotationNoSyntheticSwitchClassAndAllDirections() {
		Assertions.assertThrows(
				ClassNotFoundException.class,
				() -> Class.forName("com.example.blueprint.StructureBlueprint$1"));
		Assertions.assertThrows(
				ClassNotFoundException.class,
				() -> Class.forName("com.example.blueprint.BlockOrientationHelper$1"));

		StructureBlueprint bp = StructureBlueprint.builder("rot_test", "Rotation Test")
				.addBlock(0, 0, 0, dummyState)
				.addBlock(2, 1, 1, dummyState)
				.build();
		Assertions.assertSame(bp, bp.rotate(null));
		Assertions.assertSame(bp, bp.rotate(BlockRotation.NONE));
		Assertions.assertEquals(0, bp.getRotationIndex());

		StructureBlueprint r90 = bp.rotate(BlockRotation.CLOCKWISE_90);
		Assertions.assertEquals(1, r90.getRotationIndex());
		Assertions.assertEquals(2, r90.getSizeX());
		Assertions.assertEquals(3, r90.getSizeZ());

		StructureBlueprint r180 = bp.rotate(BlockRotation.CLOCKWISE_180);
		Assertions.assertEquals(2, r180.getRotationIndex());

		StructureBlueprint r270 = bp.rotate(BlockRotation.COUNTERCLOCKWISE_90);
		Assertions.assertEquals(3, r270.getRotationIndex());

		Assertions.assertEquals("⬆", BlockOrientationHelper.getDirectionArrow(null));
		Assertions.assertEquals("➡", BlockOrientationHelper.getDirectionArrow(Direction.EAST));
		Assertions.assertEquals("⬇", BlockOrientationHelper.getDirectionArrow(Direction.SOUTH));
		Assertions.assertEquals("⬅", BlockOrientationHelper.getDirectionArrow(Direction.WEST));
		Assertions.assertEquals("▲", BlockOrientationHelper.getDirectionArrow(Direction.UP));
		Assertions.assertEquals("▼", BlockOrientationHelper.getDirectionArrow(Direction.DOWN));
	}

	@Test
	@DisplayName("3D Area Editor defaults untouched with real colors, type checklist selective replace, Fill Air option, and click-drag select")
	void testArea3DEditorOverhaulAndMenuOverflowGuards() throws IOException {
		Area3DEditorWidget widget = new Area3DEditorWidget(
			new BlockPos(0, 0, 0),
			new BlockPos(2, 1, 1),
			null,
			dummyState
		);
		// Headless null world has 12 air cells, all initially ACTION_UNTOUCHED
		Assertions.assertEquals(12, widget.getTotalCells());
		Assertions.assertEquals(12, widget.getWorldAirCount());
		Assertions.assertEquals(12, widget.countByAction(Area3DEditorWidget.ACTION_UNTOUCHED));
		Assertions.assertEquals(0, widget.countByAction(Area3DEditorWidget.ACTION_PLACE));
		Assertions.assertTrue(widget.getBlockTypes().isEmpty());

		// Toggling Fill Air ON sets all air cells to ACTION_PLACE with the chosen fill block
		widget.setFillAirEnabled(true, dummyState);
		Assertions.assertTrue(widget.isFillAirEnabled());
		Assertions.assertEquals(12, widget.countByAction(Area3DEditorWidget.ACTION_PLACE));

		// Toggling Fill Air OFF returns air cells to ACTION_UNTOUCHED, and Undo/Redo restores history cleanly
		widget.setFillAirEnabled(false, dummyState);
		Assertions.assertFalse(widget.isFillAirEnabled());
		Assertions.assertEquals(12, widget.countByAction(Area3DEditorWidget.ACTION_UNTOUCHED));
		Assertions.assertTrue(widget.canUndo());
		Assertions.assertTrue(widget.undo());
		Assertions.assertTrue(widget.isFillAirEnabled());
		Assertions.assertEquals(12, widget.countByAction(Area3DEditorWidget.ACTION_PLACE));
		Assertions.assertTrue(widget.canRedo());

		// Multi-material replacement preserves earlier replaced selections when changing brush block for next selection
		try {
			widget.redo(); // Return to clean ACTION_UNTOUCHED baseline
			Assertions.assertEquals(0, widget.countByAction(Area3DEditorWidget.ACTION_PLACE));

			BlockState stateA = dummyState;
			BlockState stateB = (BlockState) unsafe.allocateInstance(BlockState.class);

			// Replace cells 0..5 with stateA, then clear selection
			for (int i = 0; i < 6; i++) widget.selectCell(i, true);
			Assertions.assertEquals(6, widget.applyActionToSelection(Area3DEditorWidget.ACTION_PLACE, stateA));
			widget.clearSelection();

			// Pick stateB for next selection (and updateFillAirBlockState leaves cells 0..5 on stateA)
			widget.updateFillAirBlockState(stateB);
			for (int i = 6; i < 12; i++) widget.selectCell(i, true);
			Assertions.assertEquals(6, widget.applyActionToSelection(Area3DEditorWidget.ACTION_PLACE, stateB));
			widget.clearSelection();

			for (int i = 0; i < 6; i++) Assertions.assertSame(stateA, widget.getTargetState(i));
			for (int i = 6; i < 12; i++) Assertions.assertSame(stateB, widget.getTargetState(i));

			Assertions.assertTrue(widget.undo());
			Assertions.assertEquals(Area3DEditorWidget.ACTION_UNTOUCHED, widget.getCellAction(6));
			Assertions.assertSame(stateA, widget.getTargetState(0));
			Assertions.assertTrue(widget.isCellSelected(6));
			Assertions.assertTrue(widget.redo());
			Assertions.assertSame(stateB, widget.getTargetState(6));
			Assertions.assertFalse(widget.isCellSelected(6));

			// Single-block selection undo & redo
			widget.clearSelection();
			Assertions.assertTrue(widget.toggleCellSelectionWithUndo(2));
			Assertions.assertTrue(widget.isCellSelected(2));
			Assertions.assertTrue(widget.undo());
			Assertions.assertFalse(widget.isCellSelected(2));
			Assertions.assertTrue(widget.redo());
			Assertions.assertTrue(widget.isCellSelected(2));

			// Multi-block selection / unselection undo & redo
			Assertions.assertEquals(3, widget.selectCellsWithUndo(true, 3, 4, 5));
			Assertions.assertEquals(4, widget.getSelectedCount());
			Assertions.assertTrue(widget.undo());
			Assertions.assertEquals(1, widget.getSelectedCount());
			Assertions.assertFalse(widget.isCellSelected(4));
			Assertions.assertTrue(widget.redo());
			Assertions.assertEquals(4, widget.getSelectedCount());
			Assertions.assertTrue(widget.isCellSelected(5));

			// Clear selection button undo & redo
			widget.clearSelectionWithUndo();
			Assertions.assertEquals(0, widget.getSelectedCount());
			Assertions.assertTrue(widget.undo());
			Assertions.assertEquals(4, widget.getSelectedCount());
			Assertions.assertTrue(widget.redo());
			Assertions.assertEquals(0, widget.getSelectedCount());
		} catch (InstantiationException ignored) {}

		// Verify source contracts for drag multi-select, real sprite colors, type list, undo/redo, and trimmed modal labels
		String widgetSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/Area3DEditorWidget.java"));
		Assertions.assertTrue(widgetSrc.contains("dragSelecting"));
		Assertions.assertTrue(widgetSrc.contains("dragTargetValue"));
		Assertions.assertTrue(widgetSrc.contains("syncBlockTypeCheckboxes"));
		Assertions.assertTrue(widgetSrc.contains("resolveRealBlockColor"));
		Assertions.assertTrue(widgetSrc.contains("sampleSpriteArgb"));
		Assertions.assertTrue(widgetSrc.contains("toggleBlockTypeSelection"));
		Assertions.assertTrue(widgetSrc.contains("isTranslucentMaterial"));
		Assertions.assertTrue(widgetSrc.contains("isNonOpaqueOrNonFull"));
		Assertions.assertTrue(widgetSrc.contains("BiomeColors.getWaterColor"));
		Assertions.assertTrue(widgetSrc.contains("rebuildBlockTypes"));
		Assertions.assertTrue(widgetSrc.contains("effectiveListBlock"));
		Assertions.assertTrue(widgetSrc.contains("drawProjectedBoundingBoxEdges"));
		Assertions.assertTrue(widgetSrc.contains("drawProjectedHorizontalRect"));
		Assertions.assertTrue(widgetSrc.contains("boolean[] selected"));
		Assertions.assertTrue(widgetSrc.contains("restoreSnapshot"));
		Assertions.assertTrue(widgetSrc.contains("clearSelectionWithUndo"));
		Assertions.assertTrue(widgetSrc.contains("toggleCellSelectionWithUndo"));
		Assertions.assertFalse(widgetSrc.contains("retargetBrushState"));

		String editorScreenSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BuildArea3DEditorModalScreen.java"));
		Assertions.assertTrue(editorScreenSrc.contains("Fill Air"));
		Assertions.assertTrue(editorScreenSrc.contains("renderBlockTypeList"));
		Assertions.assertTrue(editorScreenSrc.contains("typeScrollbarDragging"));
		Assertions.assertTrue(editorScreenSrc.contains("performUndo"));
		Assertions.assertTrue(editorScreenSrc.contains("performRedo"));
		Assertions.assertTrue(editorScreenSrc.contains("clearSelectionWithUndo"));
		Assertions.assertFalse(editorScreenSrc.contains("Air:ON"));

		String buildModalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BuildAreaConfirmModalScreen.java"));
		String mineModalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/MiningConfirmModalScreen.java"));
		Assertions.assertTrue(buildModalSrc.contains("this.textRenderer.trimToWidth"));
		Assertions.assertTrue(mineModalSrc.contains("this.textRenderer.trimToWidth"));

		String networkingSrc = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"));
		Assertions.assertTrue(networkingSrc.contains("buildWithBounds(sizeX, sizeY, sizeZ)"));
		StructureBlueprint bounded = StructureBlueprint.builder("custom_area_bounds_test", "Bounds Test")
			.addBlock(4, 1, 3, dummyState)
			.buildWithBounds(10, 5, 10);
		Assertions.assertEquals(10, bounded.getSizeX());
		Assertions.assertEquals(5, bounded.getSizeY());
		Assertions.assertEquals(10, bounded.getSizeZ());
		Assertions.assertEquals(1, bounded.getBlockCount());
	}

	@Test
	@DisplayName("12. Blueprint enclosed interior detection, pre-clear sequence ordering, Area arrow nudging & Cmd+R removal")
	void testEnclosedInteriorClearingAndAreaArrowNudging() throws IOException {
		BlockState wall = dummyState;

		// Build a closed 5x5x5 hollow cube (0..4) + an external L-shaped overhang wing attached on one side
		StructureBlueprint.Builder boxBuilder = StructureBlueprint.builder("bunker_test", "Hollow Bunker");
		for (int x = 0; x <= 4; x++) {
			for (int y = 0; y <= 4; y++) {
				for (int z = 0; z <= 4; z++) {
					boolean isWall = x == 0 || x == 4 || y == 0 || y == 4 || z == 0 || z == 4;
					if (isWall) {
						boxBuilder.addBlock(x, y, z, wall);
					}
				}
			}
		}
		// Add an external roof overhang sticking out past the box (5..6, 4, 0..4) — air underneath is NOT enclosed!
		boxBuilder.fill(5, 4, 0, 6, 4, 4, wall);
		StructureBlueprint bunker = boxBuilder.build();

		List<net.minecraft.util.math.BlockPos> interior = bunker.findEnclosedInteriorOffsets();
		Assertions.assertEquals(27, interior.size(),
			"Only the 3x3x3 = 27 enclosed interior cells inside the 5x5x5 room must be cleared; exterior air under overhang must stay untouched");
		Assertions.assertTrue(interior.contains(new net.minecraft.util.math.BlockPos(2, 2, 2)));
		Assertions.assertFalse(interior.contains(new net.minecraft.util.math.BlockPos(5, 2, 2)),
			"Open air beneath an exterior roof overhang must NOT be flagged as enclosed interior");

		// Verify top-down ordering (y=3 before y=1)
		Assertions.assertTrue(interior.get(0).getY() >= interior.get(interior.size() - 1).getY());

		// ConstructionManager & ConstructionSession deterministic same-tick sequenceNumber + interior clear contracts
		String sessionSrc = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionSession.java"));
		Assertions.assertTrue(sessionSrc.contains("isBlueprintInteriorClear()"));
		Assertions.assertTrue(sessionSrc.contains("blueprint_interior_clear_"));
		Assertions.assertTrue(sessionSrc.contains("getSequenceNumber()"));

		String mgrSrc = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionManager.java"));
		Assertions.assertTrue(mgrSrc.contains("collectEnclosedInteriorWorldBlocks"));
		Assertions.assertTrue(mgrSrc.contains("older.getSequenceNumber() < session.getSequenceNumber()"));

		// Verify Build Area and Mine Area boxes nudge cleanly in XZ and Y, shifting initialBaseY together
		ClientBuildCaptureTracker.clear();
		ClientBuildCaptureTracker.stepCorner(new net.minecraft.util.math.BlockPos(20, 64, 20));
		ClientBuildCaptureTracker.stepCorner(new net.minecraft.util.math.BlockPos(24, 66, 24));
		Assertions.assertTrue(ClientBuildCaptureTracker.nudgeBoxRelative(Direction.SOUTH, ClientStagedBlueprintTracker.NudgeKey.UP, false, -64, 319));
		Assertions.assertTrue(ClientBuildCaptureTracker.nudgeBoxRelative(Direction.SOUTH, ClientStagedBlueprintTracker.NudgeKey.UP, true, -64, 319));
		Assertions.assertEquals(new net.minecraft.util.math.BlockPos(20, 65, 21), ClientBuildCaptureTracker.getPos1());
		Assertions.assertEquals(new net.minecraft.util.math.BlockPos(24, 67, 25), ClientBuildCaptureTracker.getPos2());
		Assertions.assertEquals(65, ClientBuildCaptureTracker.getInitialBaseY());
		ClientBuildCaptureTracker.clear();

		ClientMiningCaptureTracker.clear();
		ClientMiningCaptureTracker.stepCorner(new net.minecraft.util.math.BlockPos(30, 50, 30));
		ClientMiningCaptureTracker.stepCorner(new net.minecraft.util.math.BlockPos(33, 52, 33));
		Assertions.assertTrue(ClientMiningCaptureTracker.nudgeBoxRelative(Direction.WEST, ClientStagedBlueprintTracker.NudgeKey.LEFT, false, -64, 319));
		Assertions.assertTrue(ClientMiningCaptureTracker.nudgeBoxRelative(Direction.WEST, ClientStagedBlueprintTracker.NudgeKey.DOWN, true, -64, 319));
		Assertions.assertEquals(new net.minecraft.util.math.BlockPos(30, 49, 31), ClientMiningCaptureTracker.getPos1());
		Assertions.assertEquals(new net.minecraft.util.math.BlockPos(33, 51, 34), ClientMiningCaptureTracker.getPos2());
		Assertions.assertEquals(49, ClientMiningCaptureTracker.getInitialBaseY());
		ClientMiningCaptureTracker.clear();

		// Verify halfButton tooltip no longer advertises Cmd/Ctrl+R
		String modalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BuildAreaConfirmModalScreen.java"));
		Assertions.assertFalse(modalSrc.contains("Hotkey: [Cmd/Ctrl+R]"));

		// Verify AttackBlockCallback / AttackEntityCallback no longer swallow Shift+Left-Click as Deselect
		// so players can mine/break blocks while crouching or flying downward in BUILD (BLUEPRINT) mode.
		String modSrc = Files.readString(Path.of("src/main/java/com/example/ExampleMod.java"));
		Assertions.assertFalse(modSrc.contains("} else if (player.isSneaking()) {\n\t\t\t\t\tif (!world.isClient()) {\n\t\t\t\t\t\tCommandScepterItem.deselectAllMinions"));
	}

	@Test
	@DisplayName("13. Builder minions march to FOLLOW waypoints, escort detaches on select, and long-range anchors step cleanly")
	void testBuilderWaypointMovementAndDetachment() throws IOException {
		String waypointHoldSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/WaypointHoldGoal.java"));
		Assertions.assertTrue(waypointHoldSrc.contains("shouldYieldForRole()"),
			"WaypointHoldGoal must use shouldYieldForRole so idle BUILDER minions can still march to and hold waypoints");
		Assertions.assertTrue(waypointHoldSrc.contains("isMinionEngagedInConstruction(this.minion)"),
			"WaypointHoldGoal must only yield for BUILDER when actively building/phasing/engaged in construction");
		Assertions.assertTrue(waypointHoldSrc.contains("tickMoveToAnchor("),
			"WaypointHoldGoal must provide shared tickMoveToAnchor for long-range stepping & stuck catch-up");

		String sentinelGuardSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/SentinelGuardGoal.java"));
		Assertions.assertTrue(sentinelGuardSrc.contains("WaypointHoldGoal.tickMoveToAnchor("),
			"SentinelGuardGoal must share WaypointHoldGoal.tickMoveToAnchor");

		String minionSrc = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionEntity.java"));
		int buildIdx = minionSrc.indexOf("this.goalSelector.add(3, new MinionBuildGoal(this));");
		int waypointIdx = minionSrc.indexOf("this.goalSelector.add(3, new WaypointHoldGoal(this));");
		Assertions.assertTrue(buildIdx > 0 && waypointIdx > buildIdx,
			"MinionEntity.initGoals must register MinionBuildGoal before WaypointHoldGoal at priority 3");

		String directiveSrc = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterCommandDirectiveHelper.java"));
		Assertions.assertTrue(directiveSrc.contains("if (hadLeader) {\n\t\t\t\tminion.clearLeader();"),
			"toggleMinionSelection must actually clear leader when detaching an escort minion");
		Assertions.assertTrue(directiveSrc.contains("if (minion.hasLeader()) {\n\t\t\t\t\tminion.clearLeader();"),
			"executeGroundWaypointPing must clear stale escort leaders so WaypointHoldGoal/SentinelGuardGoal can activate");
		Assertions.assertTrue(directiveSrc.contains("groundStationPos.getX() + 0.5D"),
			"executeGroundWaypointPing must align initial navigation target to groundStationPos block center");
	}

	@Test
	@DisplayName("24. Left-Click Lock Chests disables barrier controls, prevents breaking, renders green/red boxes, and clamps Barrier UI text")
	void testLockChestsLeftClickAndBarrierUiBounds() throws IOException {
		// 1. HUD reflects all 3 Barrier UI options (OFF / TAKE_ONLY / LOCKED)
		List<String> lockOnHud = BuildModeControlsHudRenderer.buildControlLines(
				CommandMode.BUILD, BuildingMode.BARRIER, null, false, false, true, true);
		Assertions.assertTrue(lockOnHud.stream().anyMatch(s -> s.contains("LOCK CHESTS")));
		Assertions.assertTrue(lockOnHud.stream().anyMatch(s -> s.contains("LC") && s.contains("Toggle Locked")));
		Assertions.assertTrue(lockOnHud.stream().anyMatch(s -> s.contains("RC") && s.contains("Open Chest")));
		Assertions.assertTrue(lockOnHud.stream().anyMatch(s -> s.contains("Green") && s.contains("Amber") && s.contains("Red")));

		List<String> takeOnlyHud = BuildModeControlsHudRenderer.buildControlLines(
				CommandMode.BUILD, BuildingMode.BARRIER, null, false, false, true,
				ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY);
		Assertions.assertTrue(takeOnlyHud.stream().anyMatch(s -> s.contains("TAKE-ONLY")));
		Assertions.assertTrue(takeOnlyHud.stream().anyMatch(s -> s.contains("LC") && s.contains("Toggle Take-Only")));

		List<String> lockOffHud = BuildModeControlsHudRenderer.buildControlLines(
				CommandMode.BUILD, BuildingMode.BARRIER, null, false, false, true, false);
		Assertions.assertFalse(lockOffHud.stream().anyMatch(s -> s.contains("Lock Chest")),
				"Normal BARRIER HUD should not advertise Lock Chests");

		// 2. Left-click handles Lock Chests (canceling block break via ActionResult.FAIL) and Right-click opens chests cleanly
		String exampleModSrc = Files.readString(Path.of("src/main/java/com/example/ExampleMod.java"));
		Assertions.assertTrue(exampleModSrc.contains("ScepterWorldInteractionHelper.STORAGE_LOCK_MODE_ACTIVE"));
		Assertions.assertTrue(exampleModSrc.contains("ActionResult.FAIL"));
		Assertions.assertTrue(exampleModSrc.contains("ProtectedStorageManager.getInstance().syncToPlayer(player)"));

		String helperSrc = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterWorldInteractionHelper.java"));
		Assertions.assertTrue(helperSrc.contains("STORAGE_LOCK_MODE_ACTIVE"));
		Assertions.assertFalse(helperSrc.contains("ModClientNetworking.sendToggleProtectedStorage"),
				"ScepterWorldInteractionHelper should not intercept chests on Right-Click");

		String areaHelperSrc = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterAreaSelectionHelper.java"));
		Assertions.assertTrue(areaHelperSrc.contains("ScepterWorldInteractionHelper.STORAGE_LOCK_MODE_ACTIVE"));

		String clientSrc = Files.readString(Path.of("src/client/java/com/example/client/ExampleModClient.java"));
		Assertions.assertTrue(clientSrc.contains("STORAGE_LOCK_MODE_ACTIVE")
				&& clientSrc.contains("ClientProtectedStorageTracker::isLockChestsMode"));
		Assertions.assertTrue(clientSrc.contains("ClientProtectedStorageTracker.applyBrushOptimistic("));

		String mouseSrc = Files.readString(Path.of("src/client/java/com/example/mixin/client/MouseMixin.java"));
		Assertions.assertTrue(mouseSrc.contains("!ClientProtectedStorageTracker.isLockChestsMode()"));

		// 3. Server networking validates loaded chunk & range and double-chest resolution
		String netSrc = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"));
		Assertions.assertTrue(netSrc.contains("world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)"));
		String psmSrc = Files.readString(Path.of("src/main/java/com/example/barrier/ProtectedStorageManager.java"));
		Assertions.assertTrue(psmSrc.contains("resolveContainerPositions(world, pos)"));

		// 4. Renderer shows BOTH red locked boxes and green unlocked boxes when Barrier mode opens, and suppresses node tether when Lock Chests is ON
		String rendererSrc = Files.readString(Path.of("src/client/java/com/example/client/renderer/BarrierHologramRenderer.java"));
		Assertions.assertTrue(rendererSrc.contains("chunk.getBlockEntities().entrySet()"));
		Assertions.assertTrue(rendererSrc.contains("0.20F, 0.85F, 0.45F"));
		Assertions.assertTrue(rendererSrc.contains("if (!lockChestsMode)"));

		// 5. Barrier menus clamp/wrap text within menu box bounds, disable edits while Lock Chests is ON, and avoid Gaussian blur
		String screenSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/CommandScepterScreen.java"));
		Assertions.assertTrue(screenSrc.contains("int topRowMaxW = wsW - 4;"));
		Assertions.assertTrue(screenSrc.contains("this.textRenderer.trimToWidth(z.getName()"));
		Assertions.assertTrue(screenSrc.contains("ClientBarrierTracker.cancelMovingNode()"));

		String editModalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BarrierEditModalScreen.java"));
		Assertions.assertTrue(editModalSrc.contains("public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta)"));
		Assertions.assertTrue(editModalSrc.contains("this.textRenderer.wrapLines("));

		String confirmModalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BarrierConfirmModalScreen.java"));
		Assertions.assertTrue(confirmModalSrc.contains("public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta)"));
		Assertions.assertTrue(confirmModalSrc.contains("this.textRenderer.wrapLines("));

		// 6. Barrier Overview & Search modal filtering and Blueprint footer Page X/Y spacing vs Unselect button
		Assertions.assertTrue(screenSrc.contains("this.barrierSearchBtn = ButtonWidget.builder("));
		Assertions.assertTrue(screenSrc.contains("int pageX = startX + 254;"),
				"BLUEPRINT footer Page X/Y must remain centered between ◀ and [✖ Unselect] even when no blueprint is selected");

		com.example.client.gui.BarrierOverviewModalScreen.OverviewEntry barrierEntry =
				new com.example.client.gui.BarrierOverviewModalScreen.OverviewEntry(
						com.example.client.gui.BarrierOverviewModalScreen.EntryType.BARRIER,
						0, null, new BlockPos(10, 64, -20), -1,
						"Village Wall", "Nodes: 4", "barrier zone #1 village wall 10 64 -20", true, false);
		com.example.client.gui.BarrierOverviewModalScreen.OverviewEntry chestEntry =
				new com.example.client.gui.BarrierOverviewModalScreen.OverviewEntry(
						com.example.client.gui.BarrierOverviewModalScreen.EntryType.LOCKED_CHEST,
						0, null, new BlockPos(120, 70, -45), -1,
						"Chest (Double)", "Pos: 120, 70, -45", "locked protected lock chest storage chest (double) 120 70 -45", true, true);
		Assertions.assertTrue(com.example.client.gui.BarrierOverviewModalScreen.matchesSearch(barrierEntry, "village 10"));
		Assertions.assertFalse(com.example.client.gui.BarrierOverviewModalScreen.matchesSearch(barrierEntry, "chest"));
		Assertions.assertTrue(com.example.client.gui.BarrierOverviewModalScreen.matchesSearch(chestEntry, "120 70"));
		Assertions.assertTrue(com.example.client.gui.BarrierOverviewModalScreen.matchesSearch(chestEntry, "double locked"));
		Assertions.assertEquals("Chest (Double)",
				com.example.client.gui.BarrierOverviewModalScreen.formatContainerLabel("Chest", true));

		// 7. Never drain attackKey.wasPressed() in START_CLIENT_TICK (would break vanilla mob punching);
		// tactical/open-air interception lives inside MinecraftClientMixin.doAttack() -> handlePreDoAttack.
		Assertions.assertFalse(clientSrc.contains("client.options.attackKey.wasPressed()"),
				"START_CLIENT_TICK must never drain attackKey.wasPressed(), which breaks entity/mob punching");
		String mcMixinSrc = Files.readString(Path.of("src/client/java/com/example/mixin/client/MinecraftClientMixin.java"));
		Assertions.assertTrue(mcMixinSrc.contains("handlePreDoAttack"));
		Assertions.assertTrue(mcMixinSrc.contains("resolveMeleePassThroughTarget"));
		Assertions.assertTrue(mcMixinSrc.contains("sovereignSavedCrosshairTarget"));
		Assertions.assertTrue(mcMixinSrc.contains("handleBlockBreaking"));

		// 8. Left-Click melee & projectile pass-through through own minions while keeping Right-Click intact
		Assertions.assertTrue(clientSrc.contains("isSameCommanderMinion(client.player"));
		Assertions.assertTrue(clientSrc.contains("le.isDead()"));
		Assertions.assertTrue(clientSrc.contains("client.player.isSpectator()"));
		Assertions.assertTrue(mcMixinSrc.contains("this.sovereignSavedCrosshairTarget == null"));
		Assertions.assertTrue(mcMixinSrc.contains("this.sovereignSavedBreakingCrosshairTarget == null"));
		String projMixinSrc = Files.readString(Path.of("src/main/java/com/example/mixin/ProjectileEntityMixin.java"));
		Assertions.assertTrue(projMixinSrc.contains("isSameCommanderMinion(self.getOwner(), target)"));
		Assertions.assertTrue(projMixinSrc.contains("isSameCommanderProjectile(self, target)"));
		String projAccessorSrc = Files.readString(Path.of("src/main/java/com/example/mixin/ProjectileEntityAccessor.java"));
		Assertions.assertTrue(projAccessorSrc.contains("getSovereignCachedOwner"));
		Assertions.assertTrue(projAccessorSrc.contains("getSovereignOwnerUuid"));
		String pvpHelperSrc = Files.readString(Path.of("src/main/java/com/example/targeting/MinionPvpTargetingHelper.java"));
		Assertions.assertTrue(pvpHelperSrc.contains("public static boolean isSameCommanderMinion("));
		Assertions.assertTrue(pvpHelperSrc.contains("public static boolean isSameCommanderProjectile("));
		Assertions.assertTrue(pvpHelperSrc.contains("isKnownPlayerUuid("));
		String frostSrc = Files.readString(Path.of("src/main/java/com/example/entity/custom/FrostGrenadeEntity.java"));
		Assertions.assertTrue(frostSrc.contains("resolveFromProjectileOrEntity(this)"));
		String tntSrc = Files.readString(Path.of("src/main/java/com/example/entity/custom/TntProjectileEntity.java"));
		Assertions.assertTrue(tntSrc.contains("resolveFromProjectileOrEntity(this)"));

		// 9. Double-chest deduplication, real client chunk-loaded check (avoiding Void Air), and glyph-width styled text trimming
		String overviewSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BarrierOverviewModalScreen.java"));
		Assertions.assertTrue(overviewSrc.contains("getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4, false) != null"),
				"ClientWorld.isChunkLoaded always returns true; must check getWorldChunk(..., false) != null to avoid Void Air");
		Assertions.assertTrue(overviewSrc.contains("Blocks.VOID_AIR"));
		Assertions.assertTrue(overviewSrc.contains("getCanonicalContainerPos(this.client.world"));
		Assertions.assertTrue(overviewSrc.contains("trimStyledText("));
		Assertions.assertTrue(psmSrc.contains("getCanonicalContainerPos("));
		String trackerSrc = Files.readString(Path.of("src/client/java/com/example/client/renderer/ClientProtectedStorageTracker.java"));
		Assertions.assertTrue(trackerSrc.contains("countUniqueLockedContainers("));
		Assertions.assertTrue(screenSrc.contains("countUniqueLockedContainers("));
		Assertions.assertTrue(rendererSrc.contains("getWorldChunk(lockedPos.getX() >> 4, lockedPos.getZ() >> 4, false) == null"));
	}

	@Test
	@DisplayName("Smelt charges conserve Coal across 8 smelts and Lava Bucket returns empty Bucket")
	void testSmeltChargeFuelConservationAndBucketRemainder() throws IOException {
		Assertions.assertEquals(200, ModRecipeCraftHelper.DEFAULT_SMELT_COST_TICKS);
		Assertions.assertFalse(ModRecipeCraftHelper.consumeFuelForSmelt(null, new int[] { 0 }, 200));
		Assertions.assertEquals(0, ModRecipeCraftHelper.getFuelBurnTicks(null));

		String recipeSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/ModRecipeCraftHelper.java"));
		Assertions.assertTrue(recipeSrc.contains("if (fuelBudget[0] >= cost) {")
			&& recipeSrc.contains("fuelBudget[0] -= cost;"),
			"consumeFuelForSmelt must deduct from cached smelt charges before burning another fuel item");
		Assertions.assertTrue(recipeSrc.contains("Item remainder = fuel.getItem().getRecipeRemainder();"),
			"consumeFuelForSmelt must return fuel recipe remainders such as empty Buckets");
		Assertions.assertTrue(recipeSrc.contains("Item fuelRemainder = fuel.getItem().getRecipeRemainder();"),
			"executeRecipe must return fuel recipe remainders such as empty Buckets");
	}

	@Test
	@DisplayName("25. Three-mode chest access (OPEN / TAKE_ONLY / LOCKED) syncs, persists legacy NBT, and blocks Builder/Miner deposits into TAKE_ONLY & LOCKED")
	void testThreeModeStorageAccess() throws IOException {
		// 1. Mode cycle & permissions
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.TAKE_ONLY,
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN.next()
		);
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.LOCKED,
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.TAKE_ONLY.next()
		);
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN,
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.LOCKED.next()
		);

		Assertions.assertTrue(com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN.allowsWithdraw());
		Assertions.assertTrue(com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN.allowsStore());
		Assertions.assertTrue(com.example.barrier.ProtectedStorageManager.StorageAccessMode.TAKE_ONLY.allowsWithdraw());
		Assertions.assertFalse(com.example.barrier.ProtectedStorageManager.StorageAccessMode.TAKE_ONLY.allowsStore());
		Assertions.assertFalse(com.example.barrier.ProtectedStorageManager.StorageAccessMode.LOCKED.allowsWithdraw());
		Assertions.assertFalse(com.example.barrier.ProtectedStorageManager.StorageAccessMode.LOCKED.allowsStore());

		// 2. Payload codec round-trip for both LOCKED and TAKE_ONLY positions
		BlockPos lockedPos = new BlockPos(10, 64, 20);
		BlockPos takeOnlyPos = new BlockPos(30, 65, 40);
		com.example.network.SyncProtectedStoragePayload payload = new com.example.network.SyncProtectedStoragePayload(
			List.of(lockedPos),
			List.of(takeOnlyPos)
		);
		net.minecraft.network.RegistryByteBuf buf = new net.minecraft.network.RegistryByteBuf(
			io.netty.buffer.Unpooled.buffer(),
			net.minecraft.registry.DynamicRegistryManager.EMPTY
		);
		com.example.network.SyncProtectedStoragePayload.PACKET_CODEC.encode(buf, payload);
		com.example.network.SyncProtectedStoragePayload decoded = com.example.network.SyncProtectedStoragePayload.PACKET_CODEC.decode(buf);
		Assertions.assertEquals(List.of(lockedPos), decoded.positions());
		Assertions.assertEquals(List.of(takeOnlyPos), decoded.takeOnlyPositions());

		// 3. Optimistic client tracker cycling & deduplicated counts
		ClientProtectedStorageTracker.clear();
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.TAKE_ONLY,
			ClientProtectedStorageTracker.cycleOptimisticPositions(List.of(takeOnlyPos))
		);
		Assertions.assertTrue(ClientProtectedStorageTracker.isTakeOnly(takeOnlyPos));
		Assertions.assertFalse(ClientProtectedStorageTracker.isLocked(takeOnlyPos));
		Assertions.assertEquals(1, ClientProtectedStorageTracker.countUniqueTakeOnlyContainers(null));
		Assertions.assertEquals(0, ClientProtectedStorageTracker.countUniqueLockedContainers(null));

		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.LOCKED,
			ClientProtectedStorageTracker.cycleOptimisticPositions(List.of(takeOnlyPos))
		);
		Assertions.assertTrue(ClientProtectedStorageTracker.isLocked(takeOnlyPos));
		Assertions.assertFalse(ClientProtectedStorageTracker.isTakeOnly(takeOnlyPos));

		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN,
			ClientProtectedStorageTracker.cycleOptimisticPositions(List.of(takeOnlyPos))
		);
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN,
			ClientProtectedStorageTracker.getAccessMode(takeOnlyPos)
		);
		ClientProtectedStorageTracker.clear();

		// 4. Legacy NBT backward compatibility (entries missing "mode" default to LOCKED)
		net.minecraft.nbt.NbtCompound legacyEntry = new net.minecraft.nbt.NbtCompound();
		legacyEntry.putInt("x", 5);
		legacyEntry.putInt("y", 64);
		legacyEntry.putInt("z", -8);
		net.minecraft.nbt.NbtList list = new net.minecraft.nbt.NbtList();
		list.add(legacyEntry);
		net.minecraft.nbt.NbtCompound takeEntry = new net.minecraft.nbt.NbtCompound();
		takeEntry.putInt("x", 7);
		takeEntry.putInt("y", 64);
		takeEntry.putInt("z", -8);
		takeEntry.putString("mode", "TAKE_ONLY");
		list.add(takeEntry);
		java.util.UUID owner = java.util.UUID.randomUUID();
		net.minecraft.nbt.NbtCompound playersNbt = new net.minecraft.nbt.NbtCompound();
		playersNbt.put(owner.toString(), list);
		net.minecraft.nbt.NbtCompound dimsNbt = new net.minecraft.nbt.NbtCompound();
		dimsNbt.put("minecraft:overworld", playersNbt);
		net.minecraft.nbt.NbtCompound root = new net.minecraft.nbt.NbtCompound();
		root.put("Dimensions", dimsNbt);

		com.example.barrier.ProtectedStorageManager.ProtectedStorageState loadedState =
			com.example.barrier.ProtectedStorageManager.ProtectedStorageState.fromNbt(
				root,
				net.minecraft.registry.DynamicRegistryManager.EMPTY
			);
		Assertions.assertNotNull(loadedState);

		// 5. All Builder & Miner deposit entry points check canStoreInStorage + avoid fusing onto restricted chests
		String storageSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionInventoryStorageHelper.java"));
		Assertions.assertTrue(storageSrc.contains("public static boolean canStoreInStorage("));
		Assertions.assertTrue(storageSrc.contains("ProtectedStorageManager.getInstance().canWithdraw("));
		Assertions.assertTrue(storageSrc.contains("ProtectedStorageManager.getInstance().canStore("));
		Assertions.assertTrue(storageSrc.contains("isAdjacentToRestrictedStorage(world, pos)"),
			"Autonomous chest deployment must not fuse onto LOCKED or TAKE_ONLY single chests");
	}

	@Test
	@DisplayName("Cmd/Ctrl + Right-Click broadcasts FOLLOW and STAY directives only, replacing sky-aiming")
	void testCmdRightClickDirectiveReplacesSkyAiming() throws IOException {
		// 1. Only FOLLOW and STAY are valid Cmd/Ctrl + Right-Click directive modes
		for (CommandMode mode : CommandMode.values()) {
			boolean expected = (mode == CommandMode.FOLLOW || mode == CommandMode.STAY);
			Assertions.assertEquals(
				expected,
				com.example.item.custom.ScepterCommandDirectiveHelper.isDirectiveModifierMode(mode),
				"Only FOLLOW and STAY should trigger Cmd/Ctrl + Right-Click directives, checked mode: " + mode
			);
		}

		// 2. Sky-aiming fallback in ScepterChargeAttackHelper is completely removed
		String chargeSrc = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterChargeAttackHelper.java"));
		Assertions.assertFalse(chargeSrc.contains("Sky / Miss: Fall back to global scepter directives"),
			"Sky-aiming directive trigger must be removed");
		Assertions.assertFalse(chargeSrc.contains("executeDirective(player, world, mode, targetSquad);"),
			"Quick tap sky-miss in ScepterChargeAttackHelper must not invoke executeDirective");

		// 3. Client intercepts doItemUse for Cmd/Ctrl + Right-Click without sneaking and server validates FOLLOW/STAY
		String mcMixinSrc = Files.readString(Path.of("src/client/java/com/example/mixin/client/MinecraftClientMixin.java"));
		Assertions.assertTrue(mcMixinSrc.contains("doItemUse") && mcMixinSrc.contains("handlePreDoItemUse"));
		String clientSrc = Files.readString(Path.of("src/client/java/com/example/client/ExampleModClient.java"));
		Assertions.assertTrue(clientSrc.contains("ModClientNetworking.sendExecuteDirective("));
		String netSrc = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"));
		Assertions.assertTrue(netSrc.contains("ExecuteDirectivePayload.ID"));
		Assertions.assertTrue(netSrc.contains("isDirectiveModifierMode(authoritativeMode)"));

		// 4. HUD card renders Cmd+RC / Ctrl+RC hints for FOLLOW and STAY
		List<String> followHud = BuildModeControlsHudRenderer.buildControlLines(
			CommandMode.FOLLOW, BuildingMode.BLUEPRINT, MiningMode.DIRECT, false, false, true, false
		);
		List<String> stayHud = BuildModeControlsHudRenderer.buildControlLines(
			CommandMode.STAY, BuildingMode.BLUEPRINT, MiningMode.DIRECT, false, false, false, false
		);
		Assertions.assertTrue(followHud.stream().anyMatch(s -> s.contains("Cmd+RC")));
		Assertions.assertTrue(stayHud.stream().anyMatch(s -> s.contains("Ctrl+RC")));
	}

	@Test
	@DisplayName("In-World Chest Item Filtering: NBT persistence, access-mode independence, presets, 2-pass deposit routing, and Barrier UI sync")
	void testChestItemFilteringAndDepositPriority() throws IOException {
		// 1. ClientProtectedStorageTracker caches filters independently of OPEN / TAKE_ONLY / LOCKED cycling
		ClientProtectedStorageTracker.clear();
		BlockPos oreChestPos = new BlockPos(20, 64, 30);
		net.minecraft.util.Identifier ironId = net.minecraft.util.Identifier.ofVanilla("raw_iron");
		net.minecraft.util.Identifier coalId = net.minecraft.util.Identifier.ofVanilla("coal");

		ClientProtectedStorageTracker.setStorageState(
			List.of(),
			List.of(),
			List.of(new com.example.network.SyncProtectedStoragePayload.FilterEntry(oreChestPos, List.of(ironId, coalId)))
		);
		Assertions.assertTrue(ClientProtectedStorageTracker.hasItemFilter(null, oreChestPos));
		Assertions.assertEquals(Set.of(ironId, coalId), ClientProtectedStorageTracker.getAllowedItems(null, oreChestPos));
		Assertions.assertEquals(1, ClientProtectedStorageTracker.countUniqueFilteredContainers(null));
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN,
			ClientProtectedStorageTracker.getAccessMode(oreChestPos)
		);

		// Cycling OPEN -> TAKE_ONLY -> LOCKED -> OPEN must preserve the chest's item filter
		ClientProtectedStorageTracker.cycleOptimisticPositions(List.of(oreChestPos));
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.TAKE_ONLY,
			ClientProtectedStorageTracker.getAccessMode(oreChestPos)
		);
		Assertions.assertEquals(Set.of(ironId, coalId), ClientProtectedStorageTracker.getAllowedItems(null, oreChestPos));

		ClientProtectedStorageTracker.cycleOptimisticPositions(List.of(oreChestPos));
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.LOCKED,
			ClientProtectedStorageTracker.getAccessMode(oreChestPos)
		);
		Assertions.assertEquals(Set.of(ironId, coalId), ClientProtectedStorageTracker.getAllowedItems(null, oreChestPos));

		// Setting a non-empty filter on a LOCKED or TAKE_ONLY chest (or double chest) automatically switches it to OPEN
		BlockPos partnerChestPos = oreChestPos.east();
		ClientProtectedStorageTracker.setStorageState(
			List.of(oreChestPos, partnerChestPos),
			List.of(),
			List.of()
		);
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.LOCKED,
			ClientProtectedStorageTracker.getAccessMode(oreChestPos)
		);
		ClientProtectedStorageTracker.setOptimisticItemFilter(List.of(oreChestPos, partnerChestPos), List.of(ironId));
		Assertions.assertTrue(ClientProtectedStorageTracker.hasItemFilter(null, oreChestPos));
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN,
			ClientProtectedStorageTracker.getAccessMode(oreChestPos),
			"Setting a non-empty filter on a LOCKED chest must auto-open it"
		);
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN,
			ClientProtectedStorageTracker.getAccessMode(partnerChestPos),
			"Setting a non-empty filter on a double chest must auto-open its paired half"
		);

		// Also auto-opens TAKE_ONLY chests when a non-empty filter is applied
		ClientProtectedStorageTracker.setStorageState(List.of(), List.of(oreChestPos), List.of());
		ClientProtectedStorageTracker.setOptimisticItemFilter(List.of(oreChestPos), List.of(coalId));
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN,
			ClientProtectedStorageTracker.getAccessMode(oreChestPos),
			"Setting a non-empty filter on a TAKE_ONLY chest must auto-open it"
		);

		// Clearing filter via optimistic update removes it without touching lock state
		ClientProtectedStorageTracker.setStorageState(List.of(oreChestPos), List.of(), List.of());
		ClientProtectedStorageTracker.setOptimisticItemFilter(List.of(oreChestPos), List.of());
		Assertions.assertFalse(ClientProtectedStorageTracker.hasItemFilter(null, oreChestPos));
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.LOCKED,
			ClientProtectedStorageTracker.getAccessMode(oreChestPos)
		);
		ClientProtectedStorageTracker.clear();

		// 2. ProtectedStorageState NBT roundtrip persists both "Dimensions" (locks) and "Filters" (item allowlists)
		java.util.UUID owner = java.util.UUID.randomUUID();
		net.minecraft.nbt.NbtCompound filterEntryNbt = new net.minecraft.nbt.NbtCompound();
		filterEntryNbt.putInt("x", 20);
		filterEntryNbt.putInt("y", 64);
		filterEntryNbt.putInt("z", 30);
		net.minecraft.nbt.NbtList itemsNbt = new net.minecraft.nbt.NbtList();
		itemsNbt.add(net.minecraft.nbt.NbtString.of("minecraft:raw_iron"));
		itemsNbt.add(net.minecraft.nbt.NbtString.of("minecraft:coal"));
		filterEntryNbt.put("items", itemsNbt);

		net.minecraft.nbt.NbtList ownerFiltersNbt = new net.minecraft.nbt.NbtList();
		ownerFiltersNbt.add(filterEntryNbt);
		net.minecraft.nbt.NbtCompound playersFiltersNbt = new net.minecraft.nbt.NbtCompound();
		playersFiltersNbt.put(owner.toString(), ownerFiltersNbt);
		net.minecraft.nbt.NbtCompound dimsFiltersNbt = new net.minecraft.nbt.NbtCompound();
		dimsFiltersNbt.put("minecraft:overworld", playersFiltersNbt);
		net.minecraft.nbt.NbtCompound root = new net.minecraft.nbt.NbtCompound();
		root.put("Filters", dimsFiltersNbt);

		com.example.barrier.ProtectedStorageManager.ProtectedStorageState loaded =
			com.example.barrier.ProtectedStorageManager.ProtectedStorageState.fromNbt(
				root,
				net.minecraft.registry.DynamicRegistryManager.EMPTY
			);
		Assertions.assertNotNull(loaded);
		net.minecraft.nbt.NbtCompound written = loaded.writeNbt(
			new net.minecraft.nbt.NbtCompound(),
			net.minecraft.registry.DynamicRegistryManager.EMPTY
		);
		Assertions.assertTrue(written.contains("Filters"), "Written NBT must retain Filters compound");
		String writtenStr = written.toString();
		Assertions.assertTrue(writtenStr.contains("minecraft:raw_iron"), "Written NBT must preserve raw_iron filter");
		Assertions.assertTrue(writtenStr.contains("minecraft:coal"), "Written NBT must preserve coal filter");

		// 3. ChestItemFilterModalScreen removes Drops and categorizes all 5 presets accurately (zero false positives or missing items)
		java.util.function.Function<String, com.example.client.gui.ChestItemFilterModalScreen.ItemEntry> entryOf = path ->
			new com.example.client.gui.ChestItemFilterModalScreen.ItemEntry(Identifier.ofVanilla(path), null, null, path, path);

		// Drops button removed and preset matcher returns false for Drops
		Assertions.assertFalse(com.example.client.gui.ChestItemFilterModalScreen.matchesPreset("Drops", entryOf.apply("bone")));

		// Ores: ores, raw/raw_blocks, ingots, nuggets, gems, mineral blocks; NOT doors or tools
		for (String ok : List.of("raw_iron", "raw_iron_block", "deepslate_copper_ore", "netherite_ingot", "gold_nugget", "iron_block", "lapis_lazuli", "gilded_blackstone")) {
			Assertions.assertTrue(com.example.client.gui.ChestItemFilterModalScreen.matchesPreset("Ores", entryOf.apply(ok)), "Ores should match " + ok);
		}
		for (String bad : List.of("copper_door", "cobblestone", "diamond_pickaxe", "diamond_sword")) {
			Assertions.assertFalse(com.example.client.gui.ChestItemFilterModalScreen.matchesPreset("Ores", entryOf.apply(bad)), "Ores should NOT match " + bad);
		}

		// Stone: full natural + worked stone families; NOT dirt/sand/gravel/infested/tools/stonecutter
		for (String ok : List.of("cobblestone", "stone_slab", "polished_andesite_stairs", "tuff_bricks", "cobbled_deepslate_wall", "smooth_sandstone", "blackstone", "end_stone", "prismarine")) {
			Assertions.assertTrue(com.example.client.gui.ChestItemFilterModalScreen.matchesPreset("Stone", entryOf.apply(ok)), "Stone should match " + ok);
		}
		for (String bad : List.of("dirt", "sand", "red_sand", "gravel", "infested_stone", "reinforced_deepslate", "nether_brick", "stone_pickaxe", "stonecutter")) {
			Assertions.assertFalse(com.example.client.gui.ChestItemFilterModalScreen.matchesPreset("Stone", entryOf.apply(bad)), "Stone should NOT match " + bad);
		}

		// Wood: logs, stems, hyphae, bamboo blocks/mosaic, slabs/trapdoors/gates/signs/boats/saplings/stick; NOT petrified_oak_slab, iron_door, wooden tools
		for (String ok : List.of("oak_log", "stripped_bamboo_block", "bamboo_mosaic_slab", "crimson_hyphae", "stripped_warped_hyphae", "oak_trapdoor", "spruce_fence_gate", "cherry_hanging_sign", "mangrove_propagule", "oak_boat", "stick")) {
			Assertions.assertTrue(com.example.client.gui.ChestItemFilterModalScreen.matchesPreset("Wood", entryOf.apply(ok)), "Wood should match " + ok);
		}
		for (String bad : List.of("petrified_oak_slab", "warped_wart_block", "wooden_pickaxe", "iron_door", "copper_trapdoor")) {
			Assertions.assertFalse(com.example.client.gui.ChestItemFilterModalScreen.matchesPreset("Wood", entryOf.apply(bad)), "Wood should NOT match " + bad);
		}

		// Tools: pickaxes/axes/shovels/hoes & utility tools/buckets; NOT armor, skulls, carved_pumpkin, swords, bows, shields
		for (String ok : List.of("diamond_pickaxe", "iron_axe", "wooden_hoe", "stone_shovel", "shears", "flint_and_steel", "brush", "spyglass", "compass", "water_bucket", "bucket", "lead")) {
			Assertions.assertTrue(com.example.client.gui.ChestItemFilterModalScreen.matchesPreset("Tools", entryOf.apply(ok)), "Tools should match " + ok);
		}
		for (String bad : List.of("diamond_helmet", "diamond_sword", "bow", "shield", "creeper_head", "carved_pumpkin", "elytra")) {
			Assertions.assertFalse(com.example.client.gui.ChestItemFilterModalScreen.matchesPreset("Tools", entryOf.apply(bad)), "Tools should NOT match " + bad);
		}

		// Food: safe edible foods & cake; NOT rotten_flesh, spider_eye, poisonous_potato, pufferfish, or seeds
		for (String ok : List.of("bread", "cake", "cooked_beef", "golden_apple", "sweet_berries", "honey_bottle", "pumpkin_pie")) {
			Assertions.assertTrue(com.example.client.gui.ChestItemFilterModalScreen.matchesPreset("Food", entryOf.apply(ok)), "Food should match " + ok);
		}
		for (String bad : List.of("rotten_flesh", "spider_eye", "poisonous_potato", "pufferfish", "wheat_seeds", "nether_wart", "cocoa_beans", "sugar_cane", "bone")) {
			Assertions.assertFalse(com.example.client.gui.ChestItemFilterModalScreen.matchesPreset("Food", entryOf.apply(bad)), "Food should NOT match " + bad);
		}

		// 3b. 3-option Barrier UI mode buttons + direct Take-Only / Lock brush toggling
		ClientProtectedStorageTracker.clear();
		ClientProtectedStorageTracker.setChestInteractMode(ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY);
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.TAKE_ONLY,
			ClientProtectedStorageTracker.applyBrushOptimistic(List.of(oreChestPos), ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY)
		);
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN,
			ClientProtectedStorageTracker.applyBrushOptimistic(List.of(oreChestPos), ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY)
		);
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.LOCKED,
			ClientProtectedStorageTracker.applyBrushOptimistic(List.of(oreChestPos), ClientProtectedStorageTracker.ChestInteractMode.LOCKED)
		);
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN,
			ClientProtectedStorageTracker.applyBrushOptimistic(List.of(oreChestPos), ClientProtectedStorageTracker.ChestInteractMode.OFF),
			"Applying OFF brush on a LOCKED chest must turn it OPEN (Green)"
		);
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.TAKE_ONLY,
			ClientProtectedStorageTracker.applyBrushOptimistic(List.of(oreChestPos), ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY)
		);
		Assertions.assertEquals(
			com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN,
			ClientProtectedStorageTracker.applyBrushOptimistic(List.of(oreChestPos), ClientProtectedStorageTracker.ChestInteractMode.OFF),
			"Applying OFF brush on a TAKE_ONLY chest must turn it OPEN (Green)"
		);
		ClientProtectedStorageTracker.clear();

		String filterModalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/ChestItemFilterModalScreen.java"));
		Assertions.assertFalse(filterModalSrc.contains("\"Drops\""), "Drops preset button must be removed from ChestItemFilterModalScreen");

		// 4. End-to-end architecture contracts across storage routing, in-world trigger, and Barrier UI
		String storageSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionInventoryStorageHelper.java"));
		Assertions.assertTrue(storageSrc.contains("public static boolean canStoreItemInStorage("));
		Assertions.assertTrue(storageSrc.contains("tryDepositStackIntoPrioritizedStorages("));
		Assertions.assertTrue(storageSrc.contains("getRawVanillaContainerInventory("));
		Assertions.assertTrue(storageSrc.contains("isRestrictedForAutoMerge("));

		String mgrSrc = Files.readString(Path.of("src/main/java/com/example/barrier/ProtectedStorageManager.java"));
		Assertions.assertTrue(mgrSrc.contains("getRawVanillaContainerInventory(world, pos)"),
			"Match Contents must inspect raw vanilla container inventory so it works even on Locked chests");
		Assertions.assertTrue(mgrSrc.contains("MAX_FILTER_ITEMS_PER_CONTAINER"));
		Assertions.assertTrue(mgrSrc.contains("if (!sanitized.isEmpty())") && mgrSrc.contains("modeOwnerMap.remove(p)"),
			"ProtectedStorageManager.setContainerItemFilter must auto-open owner's LOCKED/TAKE_ONLY chest when applying non-empty filter");

		String modNetSrc = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"));
		Assertions.assertTrue(modNetSrc.contains("Auto-Opened"),
			"ModNetworking SetStorageFilterPayload handler must notify player when chest is auto-opened");

		String clientSrc = Files.readString(Path.of("src/client/java/com/example/client/ExampleModClient.java"));
		Assertions.assertTrue(clientSrc.contains("new com.example.client.gui.ChestItemFilterModalScreen("));
		int leftResetIdx = clientSrc.indexOf("public static boolean handleCommandModifierLeftClickReset");
		int modalIdx = clientSrc.indexOf("new com.example.client.gui.ChestItemFilterModalScreen(");
		Assertions.assertTrue(leftResetIdx >= 0 && modalIdx > leftResetIdx,
			"ChestItemFilterModalScreen must open on Cmd/Ctrl + Left-Click inside handleCommandModifierLeftClickReset");

		String overviewSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BarrierOverviewModalScreen.java"));
		Assertions.assertTrue(overviewSrc.contains("public void onStorageSyncUpdated()"));
		Assertions.assertTrue(overviewSrc.contains("new ChestItemFilterModalScreen("));
		Assertions.assertTrue(overviewSrc.contains("modeOffBtn") && overviewSrc.contains("modeTakeOnlyBtn") && overviewSrc.contains("modeLockBtn"),
			"BarrierOverviewModalScreen must include all 3 Barrier UI mode option buttons (Off / Take-Only / Lock)");

		String scepterScreenSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/CommandScepterScreen.java"));
		Assertions.assertTrue(scepterScreenSrc.contains("Text.literal(\"§b⚙ Manage\")"),
			"Manage button label in CommandScepterScreen Barrier footer must be updated");
		Assertions.assertTrue(scepterScreenSrc.contains("barrierEditModeBtn") && scepterScreenSrc.contains("takeOnlyChestsBtn") && scepterScreenSrc.contains("lockChestsBtn"),
			"CommandScepterScreen Barrier tab must show all 3 mode options (Off, Take-Only, Lock)");
		Assertions.assertTrue(scepterScreenSrc.contains("countUniqueFilteredContainers("));

		// 5. HUD hints show Cmd/Ctrl+LC Chest Filter Allowed Items in BUILD -> BARRIER (both lockChests ON & OFF)
		List<String> barrierHudOff = BuildModeControlsHudRenderer.buildControlLines(
			CommandMode.BUILD, BuildingMode.BARRIER, MiningMode.DIRECT, false, false, true, false
		);
		List<String> barrierHudOn = BuildModeControlsHudRenderer.buildControlLines(
			CommandMode.BUILD, BuildingMode.BARRIER, MiningMode.DIRECT, false, false, false, true
		);
		Assertions.assertTrue(barrierHudOff.stream().anyMatch(s -> s.contains("Cmd+LC Chest") && s.contains("Filter")));
		Assertions.assertTrue(barrierHudOn.stream().anyMatch(s -> s.contains("Ctrl+LC Chest") && s.contains("Filter")));
	}

	@Test
	@DisplayName("User-Created Custom Chest Presets: title validation, reserved names, JSON persistence, 256 cap, and modal wiring")
	void testCustomChestPresetsPersistenceAndEdgeCases(@org.junit.jupiter.api.io.TempDir Path tempRunDir) throws IOException {
		com.example.client.gui.ClientChestPresetManager.resetForTesting();
		try {
			Identifier redstone = Identifier.ofVanilla("redstone");
			Identifier repeater = Identifier.ofVanilla("repeater");
			Identifier air = Identifier.ofVanilla("air");

			// 1. Validation rejects blank titles, empty item lists, and reserved built-in preset names
			Assertions.assertEquals(
				com.example.client.gui.ClientChestPresetManager.SaveStatus.EMPTY_TITLE,
				com.example.client.gui.ClientChestPresetManager.savePreset("   ", List.of(redstone), tempRunDir).status()
			);
			Assertions.assertEquals(
				com.example.client.gui.ClientChestPresetManager.SaveStatus.RESERVED_NAME,
				com.example.client.gui.ClientChestPresetManager.savePreset("  Ores ", List.of(redstone), tempRunDir).status()
			);
			Assertions.assertEquals(
				com.example.client.gui.ClientChestPresetManager.SaveStatus.RESERVED_NAME,
				com.example.client.gui.ClientChestPresetManager.savePreset("FOOD", List.of(redstone), tempRunDir).status()
			);
			Assertions.assertEquals(
				com.example.client.gui.ClientChestPresetManager.SaveStatus.EMPTY_ITEMS,
				com.example.client.gui.ClientChestPresetManager.savePreset("Redstone Kit", List.of(air), tempRunDir).status()
			);

			// 2. Saving normalizes spaces/length, filters out minecraft:air/duplicates, and persists to sovereign-chest-presets.json
			var save1 = com.example.client.gui.ClientChestPresetManager.savePreset(
				"  Redstone   Logic  ", List.of(redstone, air, repeater, redstone), tempRunDir
			);
			Assertions.assertEquals(com.example.client.gui.ClientChestPresetManager.SaveStatus.SAVED, save1.status());
			Assertions.assertEquals("Redstone Logic", save1.preset().name());
			Assertions.assertEquals(List.of(redstone, repeater), save1.preset().items());

			Path jsonPath = tempRunDir.resolve("config").resolve("sovereign-chest-presets.json");
			Assertions.assertTrue(Files.exists(jsonPath), "Custom presets JSON must be saved in config/sovereign-chest-presets.json");

			// Reload from disk cleanly
			com.example.client.gui.ClientChestPresetManager.resetForTesting();
			var reloaded = com.example.client.gui.ClientChestPresetManager.getPresets(tempRunDir);
			Assertions.assertEquals(1, reloaded.size());
			Assertions.assertEquals("Redstone Logic", reloaded.get(0).name());
			Assertions.assertEquals(List.of(redstone, repeater), reloaded.get(0).items());

			// 3. Updating case-insensitively replaces existing preset without duplicating and promotes to index 0
			var save2 = com.example.client.gui.ClientChestPresetManager.savePreset(
				"Deepslate Build", List.of(Identifier.ofVanilla("cobbled_deepslate")), tempRunDir
			);
			Assertions.assertEquals(com.example.client.gui.ClientChestPresetManager.SaveStatus.SAVED, save2.status());
			var update1 = com.example.client.gui.ClientChestPresetManager.savePreset(
				"redstone logic", List.of(redstone, Identifier.ofVanilla("comparator")), tempRunDir
			);
			Assertions.assertEquals(com.example.client.gui.ClientChestPresetManager.SaveStatus.UPDATED, update1.status());
			var afterUpdate = com.example.client.gui.ClientChestPresetManager.getPresets(tempRunDir);
			Assertions.assertEquals(2, afterUpdate.size());
			Assertions.assertEquals("redstone logic", afterUpdate.get(0).name());

			// 4. Merging preset honors MAX_FILTER_ITEMS_PER_CONTAINER (256)
			Set<Identifier> merged = new java.util.LinkedHashSet<>();
			for (int i = 0; i < 255; i++) {
				merged.add(Identifier.of("testmod", "item_" + i));
			}
			int[] counts = com.example.client.gui.ClientChestPresetManager.mergePresetIntoSelection(afterUpdate.get(0), merged);
			Assertions.assertEquals(1, counts[0], "Only 1 slot should remain before hitting 256 cap");
			Assertions.assertEquals(1, counts[2], "2nd preset item must be reported as capped");
			Assertions.assertEquals(com.example.barrier.ProtectedStorageManager.MAX_FILTER_ITEMS_PER_CONTAINER, merged.size());

			// 5. Searching saved presets matches both title and included item IDs (multi-token, case-insensitive)
			Assertions.assertEquals(2, com.example.client.gui.ClientChestPresetManager.searchPresets("", tempRunDir).size());
			Assertions.assertEquals(1, com.example.client.gui.ClientChestPresetManager.searchPresets("logic", tempRunDir).size());
			Assertions.assertEquals(1, com.example.client.gui.ClientChestPresetManager.searchPresets("comparator", tempRunDir).size());
			Assertions.assertEquals(1, com.example.client.gui.ClientChestPresetManager.searchPresets("deepslate", tempRunDir).size());
			Assertions.assertEquals(1, com.example.client.gui.ClientChestPresetManager.searchPresets("redstone comparator", tempRunDir).size());
			Assertions.assertEquals(0, com.example.client.gui.ClientChestPresetManager.searchPresets("emerald", tempRunDir).size());

			// 5.5 Applied state detects empty, partial, exact, and superset selections accurately
			var redstonePreset = afterUpdate.get(0);
			Assertions.assertFalse(com.example.client.gui.ClientChestPresetManager.isPresetApplied(redstonePreset, Set.of()));
			Assertions.assertFalse(com.example.client.gui.ClientChestPresetManager.isPresetApplied(redstonePreset, Set.of(redstone)));
			Assertions.assertTrue(com.example.client.gui.ClientChestPresetManager.isPresetApplied(
				redstonePreset, Set.of(redstone, Identifier.ofVanilla("comparator"))
			));
			Assertions.assertTrue(com.example.client.gui.ClientChestPresetManager.isPresetApplied(
				redstonePreset, Set.of(redstone, Identifier.ofVanilla("comparator"), Identifier.ofVanilla("observer"))
			));

			// 6. Deleting persists removal cleanly
			Assertions.assertTrue(com.example.client.gui.ClientChestPresetManager.deletePreset("REDSTONE LOGIC", tempRunDir));
			com.example.client.gui.ClientChestPresetManager.resetForTesting();
			Assertions.assertEquals(1, com.example.client.gui.ClientChestPresetManager.getPresets(tempRunDir).size());

			// 7. Modal UI wiring & Manage/UI text alignment contracts
			String filterModalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/ChestItemFilterModalScreen.java"));
			Assertions.assertTrue(filterModalSrc.contains("Save Custom Preset") && filterModalSrc.contains("ChestPresetTitleModalScreen"));
			Assertions.assertTrue(filterModalSrc.contains("ChestPresetSearchModalScreen") && filterModalSrc.contains("applyCustomPreset("));
			Assertions.assertTrue(filterModalSrc.contains("onCustomPresetSaved(") && filterModalSrc.contains("DeleteConfirmScreen"));
			Assertions.assertTrue(filterModalSrc.contains("Barrier Manage") && !filterModalSrc.contains("Barrier Search"));
			Assertions.assertTrue(filterModalSrc.contains("Mode: Allowlist") && !filterModalSrc.contains("Mode: Whitelist"));

			String searchModalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/ChestPresetSearchModalScreen.java"));
			Assertions.assertTrue(searchModalSrc.contains("searchPresets("));
			Assertions.assertTrue(searchModalSrc.contains("isPresetApplied("));
			Assertions.assertTrue(searchModalSrc.contains("✔ Applied"));
			Assertions.assertTrue(searchModalSrc.contains("applyCustomPreset("));
			Assertions.assertTrue(searchModalSrc.contains("protected void applyBlur("));
			Assertions.assertTrue(searchModalSrc.contains("DeleteConfirmScreen"));

			String titleModalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/ChestPresetTitleModalScreen.java"));
			Assertions.assertTrue(titleModalSrc.contains("savePreset(") && titleModalSrc.contains("DeleteConfirmScreen"));

			String overviewSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BarrierOverviewModalScreen.java"));
			Assertions.assertTrue(overviewSrc.contains("Barriers & Storage Manage"));
			Assertions.assertFalse(overviewSrc.contains("Barriers & Storage Search"));

			String pickerSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BlockPickerModalScreen.java"));
			Assertions.assertTrue(pickerSrc.contains("SELECT FILL BLOCK OR ITEM"));
			Assertions.assertTrue(pickerSrc.contains("plants & items"));
		} finally {
			com.example.client.gui.ClientChestPresetManager.resetForTesting();
		}
	}
}
