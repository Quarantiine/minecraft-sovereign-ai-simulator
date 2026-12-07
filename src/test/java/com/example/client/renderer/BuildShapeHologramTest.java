package com.example.client.renderer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit and contract tests verifying shape-aware ghost block wireframes for BUILD -> AREA
 * and BUILD -> BLUEPRINT, full removal of the floating yellow orientation gizmo, and
 * modded block fallback to default 1x1x1 blue boxes.
 */
public class BuildShapeHologramTest {

	@Test
	@DisplayName("Straight stair L-shape geometry matches facing direction and top/bottom half orientation")
	void testStraightStairCoveringGeometry() {
		// 1. North Bottom stair: base [0..0.5], back step in North (z <= 0.5) [0.5..1.0]
		List<Box> northBottom = BlueprintHologramRenderer.buildStraightStairBoxes(Direction.NORTH, false);
		Assertions.assertEquals(2, northBottom.size(), "Straight stairs must produce 2 disjoint covering boxes");
		Assertions.assertEquals(0.0D, northBottom.get(0).minY, 1.0E-4D);
		Assertions.assertEquals(0.5D, northBottom.get(0).maxY, 1.0E-4D);
		Assertions.assertEquals(0.5D, northBottom.get(1).minY, 1.0E-4D);
		Assertions.assertEquals(1.0D, northBottom.get(1).maxY, 1.0E-4D);
		Assertions.assertEquals(0.0D, northBottom.get(1).minZ, 1.0E-4D);
		Assertions.assertEquals(0.5D, northBottom.get(1).maxZ, 1.0E-4D);

		// 2. South Bottom stair: back step in South (z >= 0.5)
		List<Box> southBottom = BlueprintHologramRenderer.buildStraightStairBoxes(Direction.SOUTH, false);
		Assertions.assertEquals(2, southBottom.size());
		Assertions.assertEquals(0.5D, southBottom.get(1).minZ, 1.0E-4D);
		Assertions.assertEquals(1.0D, southBottom.get(1).maxZ, 1.0E-4D);

		// 3. East Top stair: base [0.5..1.0], hanging step in East (x >= 0.5) [0.0..0.5]
		List<Box> eastTop = BlueprintHologramRenderer.buildStraightStairBoxes(Direction.EAST, true);
		Assertions.assertEquals(2, eastTop.size());
		Assertions.assertEquals(0.5D, eastTop.get(0).minY, 1.0E-4D);
		Assertions.assertEquals(1.0D, eastTop.get(0).maxY, 1.0E-4D);
		Assertions.assertEquals(0.0D, eastTop.get(1).minY, 1.0E-4D);
		Assertions.assertEquals(0.5D, eastTop.get(1).maxY, 1.0E-4D);
		Assertions.assertEquals(0.5D, eastTop.get(1).minX, 1.0E-4D);
		Assertions.assertEquals(1.0D, eastTop.get(1).maxX, 1.0E-4D);

		// 4. West Top stair: hanging step in West (x <= 0.5)
		List<Box> westTop = BlueprintHologramRenderer.buildStraightStairBoxes(Direction.WEST, true);
		Assertions.assertEquals(2, westTop.size());
		Assertions.assertEquals(0.0D, westTop.get(1).minX, 1.0E-4D);
		Assertions.assertEquals(0.5D, westTop.get(1).maxX, 1.0E-4D);
	}

	@Test
	@DisplayName("contractSafe translates unit box to world block coords and slightly insets to prevent Z-fighting with outer blue cell")
	void testContractSafeInsetsInsideOuterBlueBox() {
		Box unitBottomSlab = new Box(0.0D, 0.0D, 0.0D, 1.0D, 0.5D, 1.0D);
		Box worldBox = BlueprintHologramRenderer.contractSafe(unitBottomSlab, 10, 64, -5);
		Assertions.assertTrue(worldBox.minX > 10.0D && worldBox.maxX < 11.0D);
		Assertions.assertTrue(worldBox.minY > 64.0D && worldBox.maxY < 64.5D);
		Assertions.assertTrue(worldBox.minZ > -5.0D && worldBox.maxZ < -4.0D);

		// Very thin block (e.g. carpet 1/16 = 0.0625) scales inset safely without flipping bounds
		Box unitCarpet = new Box(0.0D, 0.0D, 0.0D, 1.0D, 0.0625D, 1.0D);
		Box carpetWorld = BlueprintHologramRenderer.contractSafe(unitCarpet, 0, 0, 0);
		Assertions.assertTrue(carpetWorld.maxY > carpetWorld.minY);
		Assertions.assertTrue(carpetWorld.minY > 0.0D && carpetWorld.maxY < 0.0625D);
	}

	@Test
	@DisplayName("Null safety guards and unit-cell bounds clamping on isVanillaBlock, clampToUnitCell, and resolveCoveringBoxes")
	void testNullSafetyAndClampGuards() {
		Assertions.assertFalse(BlueprintHologramRenderer.isVanillaBlock(null));
		Assertions.assertTrue(BlueprintHologramRenderer.resolveCoveringBoxes(null).isEmpty());
		Assertions.assertTrue(BlueprintHologramRenderer.resolveCoveringBoxes(null, true).isEmpty());
		Assertions.assertNull(BlueprintHologramRenderer.clampToUnitCell(null));

		Box clamped = BlueprintHologramRenderer.clampToUnitCell(new Box(-0.2D, 0.0D, 0.25D, 1.2D, 1.5D, 0.75D));
		Assertions.assertNotNull(clamped);
		Assertions.assertEquals(0.0D, clamped.minX, 1.0E-6D);
		Assertions.assertEquals(1.0D, clamped.maxX, 1.0E-6D);
		Assertions.assertEquals(1.0D, clamped.maxY, 1.0E-6D);

		// Degenerate zero-thickness slab/plane must be rejected cleanly
		Assertions.assertNull(BlueprintHologramRenderer.clampToUnitCell(new Box(0.0D, 0.5D, 0.0D, 1.0D, 0.5D, 1.0D)));
	}

	@Test
	@DisplayName("Source Contract: floating yellow gizmo removed and shape covering scoped strictly to BUILD mode and vanilla blocks")
	void testRendererSourceContracts() throws Exception {
		Path rendererPath = Path.of("src/client/java/com/example/client/renderer/BlueprintHologramRenderer.java");
		String content = Files.readString(rendererPath);

		// 1. Floating yellow orientation gizmo completely removed
		Assertions.assertFalse(
			content.contains("renderBuildAreaOrientationGizmo"),
			"Floating yellow BUILD AREA orientation gizmo must be completely removed"
		);

		// 2. Modded block exclusion enforced in both resolveBuildAreaPreviewState and renderStructureHologram
		Assertions.assertTrue(
			content.contains("\"minecraft\".equals(id.getNamespace())")
				&& content.contains("if (!isVanillaBlock(blk))"),
			"Modded blocks must bypass shape covering and render as default 1x1x1 blue boxes only"
		);

		// 3. Outer blue box + yellow inner shape covering applied to both BUILD -> AREA and BUILD -> BLUEPRINT
		Assertions.assertTrue(
			content.contains("resolveBuildAreaPreviewState()")
				&& content.contains("resolveCoveringBoxes(previewState, true)")
				&& content.contains("resolveCoveringBoxes(block.state(), false)")
				&& content.contains("0.0F, 0.72F, 1.0F")
				&& content.contains("1.0F, 0.86F, 0.12F"),
			"Both BUILD -> AREA and BUILD -> BLUEPRINT must render yellow shape-aware coverings inside the outer blue cell box"
		);

		// 4. MINE (isDismantle) and DESIGN remain excluded from BUILD shape changes
		Assertions.assertTrue(
			content.contains("if (isDismantle) {\n\t\t\t\t\t// Dismantle outline"),
			"Dismantle / MINE mode must continue using uniform orange dismantle boxes before vanilla shape branches"
		);
	}
}
