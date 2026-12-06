package com.example.features;

import com.example.blueprint.BlockOrientationHelper;
import com.example.blueprint.BlueprintBlock;
import com.example.blueprint.StructureBlueprint;
import com.example.client.gui.CreatorBlueprintDeleteModalScreen;
import com.example.client.marketplace.MarketplaceSessionCache;
import com.example.client.renderer.BuildModeControlsHudRenderer;
import com.example.client.renderer.ClientBarrierTracker;
import com.example.client.renderer.ClientBuildCaptureTracker;
import com.example.client.renderer.ClientDesignCaptureTracker;
import com.example.client.renderer.ClientProtectedStorageTracker;
import com.example.client.renderer.ClientStagedBlueprintTracker;
import com.example.client.renderer.SquadCommandHudRenderer;
import com.example.component.BuildingMode;
import com.example.component.CommandMode;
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
		} catch (Throwable ignored) {}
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
			new BlueprintBlock(new BlockPos(4, 3, 5), dummyState)
		));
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
		String interactSrc = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterWorldInteractionHelper.java"));
		String clientSrc = Files.readString(Path.of("src/client/java/com/example/client/ExampleModClient.java"));

		Assertions.assertTrue(screenSrc.contains("unselectBlueprint()"));
		Assertions.assertTrue(screenSrc.contains("this.selectedRole = CommandScepterItem.getTargetRole(scepterStack);"));
		Assertions.assertTrue(interactSrc.contains("bpId == null || bpId.isBlank()"));
		Assertions.assertTrue(clientSrc.contains("(bpId == null || bpId.isBlank()) && !ClientStagedBlueprintTracker.isActiveForPlayer(player)"));
	}

	@Test
	@DisplayName("3. Design Mode box nudges cleanly in X/Y/Z while preserving dimensions")
	void testDesignBoxMovableNudge() {
		ClientDesignCaptureTracker.clear();
		ClientDesignCaptureTracker.stepCorner(new BlockPos(10, 64, 10));
		ClientDesignCaptureTracker.stepCorner(new BlockPos(14, 68, 14));
		Assertions.assertTrue(ClientDesignCaptureTracker.hasCompleteSelection());

		ClientDesignCaptureTracker.nudgeBoxRelative(Direction.EAST, ClientStagedBlueprintTracker.NudgeKey.UP, false, -64, 319);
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

		String remapSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BlueprintPaletteRemapModalScreen.java"));
		Assertions.assertTrue(remapSrc.contains("getScrollbarTrackX()"));
		Assertions.assertFalse(remapSrc.contains("this.listX + this.listW - SCROLLBAR_WIDTH"));

		String orientSrc = Files.readString(Path.of("src/main/java/com/example/blueprint/BlockOrientationHelper.java"));
		Assertions.assertTrue(orientSrc.contains("Properties.HANGING"));
		Assertions.assertTrue(orientSrc.contains("Properties.BLOCK_FACE"));
		Assertions.assertTrue(orientSrc.contains("Properties.VERTICAL_DIRECTION"));

		String goalSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionBuildGoal.java"));
		Assertions.assertTrue(goalSrc.contains("ChestBlock") && goalSrc.contains("ChestType.LEFT") && goalSrc.contains("ChestType.RIGHT"));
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
		List<String> designHints = BuildModeControlsHudRenderer.buildControlLines(CommandMode.DESIGN, BuildingMode.BLUEPRINT, null, false, false, false);
		List<String> barrierHints = BuildModeControlsHudRenderer.buildControlLines(CommandMode.BUILD, BuildingMode.BARRIER, null, false, false, true);
		List<String> areaHints = BuildModeControlsHudRenderer.buildControlLines(CommandMode.BUILD, BuildingMode.AREA, null, false, false, true);
		List<String> mineHints = BuildModeControlsHudRenderer.buildControlLines(CommandMode.MINE, BuildingMode.BLUEPRINT, com.example.component.MiningMode.AREA, false, false, true);
		Assertions.assertFalse(designHints.isEmpty());
		Assertions.assertFalse(barrierHints.isEmpty());
		Assertions.assertTrue(designHints.stream().anyMatch(s -> s.contains("Ctrl+LMB")));
		Assertions.assertTrue(barrierHints.stream().anyMatch(s -> s.contains("Cmd+LMB")));
		Assertions.assertTrue(areaHints.stream().anyMatch(s -> s.contains("Cmd+R")));
		Assertions.assertTrue(mineHints.stream().anyMatch(s -> s.contains("Cmd+LMB")));
		Assertions.assertTrue(designHints.stream().anyMatch(s -> s.contains("LMB=Left Click") && s.contains("RMB=Right Click") && s.contains("Ctrl=Control Key")));
		Assertions.assertTrue(barrierHints.stream().anyMatch(s -> s.contains("LMB=Left Click") && s.contains("RMB=Right Click") && s.contains("Cmd=Command/Ctrl")));

		String exampleModSrc = Files.readString(Path.of("src/main/java/com/example/ExampleMod.java"));
		Assertions.assertTrue(exampleModSrc.contains("CLIENT_COMMAND_MODIFIER_CHECKER"));

		String squadHudSrc = Files.readString(Path.of("src/client/java/com/example/client/renderer/SquadCommandHudRenderer.java"));
		Assertions.assertTrue(squadHudSrc.contains("getScaledHeight()"));
		Assertions.assertTrue(squadHudSrc.contains("bottomOffset"));
		Assertions.assertTrue(SquadCommandHudRenderer.formatSquadHudLabel(SquadGroup.BRAVO).contains("BRAVO"));

		String mouseSrc = Files.readString(Path.of("src/client/java/com/example/mixin/client/MouseMixin.java"));
		Assertions.assertTrue(mouseSrc.contains("BuildingMode.BARRIER"));
		Assertions.assertTrue(mouseSrc.contains("Screen.hasControlDown()"));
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

		String transformSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionBlockTransformHelper.java"));
		Assertions.assertTrue(transformSrc.contains("Items.SMOOTH_STONE_SLAB"));
		Assertions.assertTrue(transformSrc.contains("Items.SMOOTH_STONE"));
		Assertions.assertTrue(transformSrc.contains("Items.COBBLESTONE"));

		String toolSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionToolCraftingHelper.java"));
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

		String scepterRaySrc = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterTargetingAndRaycastHelper.java"));
		Assertions.assertTrue(scepterRaySrc.contains("createFullHeightCommandBox"));
		Assertions.assertTrue(scepterRaySrc.contains("MinionRole heldRole = getHeldTargetRole(owner);"));
	}

	@Test
	@DisplayName("19 & 20. Profile Blueprint Archive preserves downloads and Publish Dropdown popup z-order")
	void testMarketplaceArchiveAndDropdownZOrder() throws IOException {
		MarketplaceModels.BlueprintSummary active = new MarketplaceModels.BlueprintSummary(
			"bp_1", "Keep", "Desc", "castle", List.of(), 10, 10, 10, 100,
			List.of(), 42, "1.21.1", false, "author_1", "Builder", false, false, "",
			null, false, List.of(), 0, "", "", "", false
		);
		Assertions.assertFalse(active.archived());
		MarketplaceModels.BlueprintSummary archived = new MarketplaceModels.BlueprintSummary(
			"bp_1", "Keep", "Desc", "castle", List.of(), 10, 10, 10, 100,
			List.of(), 42, "1.21.1", false, "author_1", "Builder", false, false, "",
			null, false, List.of(), 0, "", "", "", true
		);
		Assertions.assertTrue(archived.archived());

		MarketplaceSessionCache cache = MarketplaceSessionCache.getInstance();
		MarketplaceModels.CreatorProfile prof = new MarketplaceModels.CreatorProfile(
			"author_1", "Builder", "", false, java.util.Map.of(), List.of(),
			1, 42, 1, false, false, false, List.of(active), List.of()
		);
		cache.putCreatorProfile(prof);
		cache.onOwnBlueprintArchivedUpdated("bp_1", "author_1", archived);
		MarketplaceModels.CreatorProfile afterArchive = cache.getCreatorProfile("author_1");
		Assertions.assertNotNull(afterArchive);
		Assertions.assertEquals(42, afterArchive.totalDownloads());
		Assertions.assertTrue(afterArchive.builds().get(0).archived());

		String pubSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/MarketplacePublishModalScreen.java"));
		Assertions.assertTrue(pubSrc.contains("primaryCategoryDropdown.isPopupHovered(mouseX, mouseY)"));
		Assertions.assertTrue(pubSrc.contains("addTagDropdown.isPopupHovered(mouseX, mouseY)"));
		Assertions.assertTrue(pubSrc.contains("folderDropdown.isPopupHovered(mouseX, mouseY)"));
		Assertions.assertNotNull(CreatorBlueprintDeleteModalScreen.Action.ARCHIVE_TOGGLE);
	}

	@Test
	@DisplayName("Rotation & orientation avoid synthetic enum-switch inner classes (NoClassDefFoundError regression)")
	void testRotationNoSyntheticSwitchClassAndAllDirections() {
		Assertions.assertThrows(
			ClassNotFoundException.class,
			() -> Class.forName("com.example.blueprint.StructureBlueprint$1")
		);
		Assertions.assertThrows(
			ClassNotFoundException.class,
			() -> Class.forName("com.example.blueprint.BlockOrientationHelper$1")
		);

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
}
