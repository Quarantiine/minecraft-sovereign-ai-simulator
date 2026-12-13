package com.example.client.gui;

import static org.junit.jupiter.api.Assertions.*;

import com.example.client.gui.VoxelPreviewRenderHelper.PreviewShapeKind;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.enums.BlockHalf;
import net.minecraft.block.enums.StairShape;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit and contract tests for {@link VoxelPreviewRenderHelper}, seamless slab/stair geometry,
 * slab neighbor culling, baked 4-corner AO, tapered seam padding, and 3D viewer idle-frame caches.
 */
public class VoxelPreviewRenderHelperTest {

	@BeforeAll
	static void ensureBootstrapFlagSet() {
		try {
			SharedConstants.createGameVersion();
			Bootstrap.initialize();
		} catch (Throwable ignored) {
		}
	}

	@Test
	@DisplayName("Bottom, top, and double/cube slabs use seamless [-0.5, +0.5] spans without gaps")
	void testSlabSubBoxesAndOpacity() {
		List<VoxelPreviewRenderHelper.SubBox> bottomBoxes = VoxelPreviewRenderHelper.resolveNonFullSubBoxes(
			PreviewShapeKind.SLAB_BOTTOM, Direction.NORTH, BlockHalf.BOTTOM, StairShape.STRAIGHT
		);
		assertEquals(1, bottomBoxes.size());
		VoxelPreviewRenderHelper.SubBox b = bottomBoxes.get(0);
		assertEquals(-0.5F, b.x0(), 1e-6F);
		assertEquals(-0.5F, b.y0(), 1e-6F);
		assertEquals(-0.5F, b.z0(), 1e-6F);
		assertEquals(0.5F, b.x1(), 1e-6F);
		assertEquals(0.0F, b.y1(), 1e-6F);
		assertEquals(0.5F, b.z1(), 1e-6F);

		List<VoxelPreviewRenderHelper.SubBox> topBoxes = VoxelPreviewRenderHelper.resolveNonFullSubBoxes(
			PreviewShapeKind.SLAB_TOP, Direction.NORTH, BlockHalf.TOP, StairShape.STRAIGHT
		);
		assertEquals(1, topBoxes.size());
		VoxelPreviewRenderHelper.SubBox t = topBoxes.get(0);
		assertEquals(0.0F, t.y0(), 1e-6F);
		assertEquals(0.5F, t.y1(), 1e-6F);
		assertEquals(-0.5F, t.x0(), 1e-6F);
		assertEquals(0.5F, t.x1(), 1e-6F);

		assertTrue(
			VoxelPreviewRenderHelper.resolveNonFullSubBoxes(
				PreviewShapeKind.CUBE, Direction.NORTH, BlockHalf.BOTTOM, StairShape.STRAIGHT
			).isEmpty(),
			"Full cube / double slab must return empty sub-boxes"
		);
		assertFalse(VoxelPreviewRenderHelper.isFullOpaqueBlock(null));
	}

	@Test
	@DisplayName("Stairs resolve straight, outer, and inner sub-boxes with hidden interior seam faces")
	void testStairSubBoxesAcrossShapesAndHalves() {
		List<VoxelPreviewRenderHelper.SubBox> straightBoxes = VoxelPreviewRenderHelper.resolveNonFullSubBoxes(
			PreviewShapeKind.STAIR, Direction.NORTH, BlockHalf.BOTTOM, StairShape.STRAIGHT
		);
		assertEquals(2, straightBoxes.size());
		assertEquals(-0.5F, straightBoxes.get(0).y0(), 1e-6F);
		assertEquals(0.0F, straightBoxes.get(0).y1(), 1e-6F);
		assertNotEquals(0, straightBoxes.get(1).hiddenFaceMask() & (1 << 1), "Bottom step must hide touching DOWN face");

		List<VoxelPreviewRenderHelper.SubBox> outerBoxes = VoxelPreviewRenderHelper.resolveNonFullSubBoxes(
			PreviewShapeKind.STAIR, Direction.EAST, BlockHalf.TOP, StairShape.OUTER_RIGHT
		);
		assertEquals(2, outerBoxes.size());
		assertEquals(0.0F, outerBoxes.get(0).y0(), 1e-6F);
		assertEquals(0.5F, outerBoxes.get(0).y1(), 1e-6F);
		assertNotEquals(0, outerBoxes.get(1).hiddenFaceMask() & (1 << 0), "Top step must hide touching UP face");

		List<VoxelPreviewRenderHelper.SubBox> innerBoxes = VoxelPreviewRenderHelper.resolveNonFullSubBoxes(
			PreviewShapeKind.STAIR, Direction.SOUTH, BlockHalf.BOTTOM, StairShape.INNER_LEFT
		);
		assertEquals(3, innerBoxes.size());
		assertNotEquals(0, innerBoxes.get(2).hiddenFaceMask(), "Inner stair corner quadrant must hide touching seam faces");
	}

	@Test
	@DisplayName("shouldCullSlabFace hides matching flush slab edges and keeps mismatched edges visible")
	void testShouldCullSlabFace() {
		// Adjacent matching bottom slab on EAST (face 2): cull
		assertTrue(VoxelPreviewRenderHelper.shouldCullSlabFace(2, true, false, true, false, false, false));
		// Adjacent top slab on EAST (face 2): do NOT cull
		assertFalse(VoxelPreviewRenderHelper.shouldCullSlabFace(2, true, false, false, true, false, false));
		// Bottom slab resting on top slab below (face 1 DOWN): flush at y = -0.5, cull
		assertTrue(VoxelPreviewRenderHelper.shouldCullSlabFace(1, true, false, false, true, false, false));
		// Top slab directly below bottom slab above (face 0 UP): flush at y = +0.5, cull
		assertTrue(VoxelPreviewRenderHelper.shouldCullSlabFace(0, false, true, true, false, false, false));
		// Full opaque neighbor culls side and bottom faces of bottom slab, but NOT UP (face 0)
		assertTrue(VoxelPreviewRenderHelper.shouldCullSlabFace(3, true, false, false, false, true, false));
		assertFalse(VoxelPreviewRenderHelper.shouldCullSlabFace(0, true, false, false, false, true, false));
		// Translucent glass neighbor must never cull solid slab faces
		assertFalse(VoxelPreviewRenderHelper.shouldCullSlabFace(2, true, false, true, false, false, true));
	}

	@Test
	@DisplayName("computeFaceCornerAo darkens inside corners monotonically as occluders surround a vertex")
	void testComputeFaceCornerAo() {
		float[] openAo = VoxelPreviewRenderHelper.computeFaceCornerAo(0, 0, 0, 0, (x, y, z) -> false);
		assertArrayEquals(new float[] { 1.0F, 1.0F, 1.0F, 1.0F }, openAo, 1e-5F);

		// Place an occluder at (-1, 1, 0) adjacent to UP (face=0) of (0,0,0), affecting (-X,-Z) [0] and (-X,+Z) [1]
		float[] edgeAo = VoxelPreviewRenderHelper.computeFaceCornerAo(0, 0, 0, 0, (x, y, z) -> x == -1 && y == 1 && z == 0);
		assertTrue(edgeAo[0] < 1.0F && edgeAo[1] < 1.0F);
		assertEquals(1.0F, edgeAo[2], 1e-5F);
		assertEquals(1.0F, edgeAo[3], 1e-5F);

		// Two flanking sides (-1,1,0) and (0,1,-1) fully pinch corner 0 to darkest level (0.72F)
		float[] pinchAo = VoxelPreviewRenderHelper.computeFaceCornerAo(
			0, 0, 0, 0,
			(x, y, z) -> y == 1 && ((x == -1 && z == 0) || (x == 0 && z == -1))
		);
		assertEquals(0.72F, pinchAo[0], 1e-5F);
	}

	@Test
	@DisplayName("applyTaperedSeamPad expands facing quads slightly and leaves grazing quads untouched")
	void testApplyTaperedSeamPadAndMapSubBoxUvs() {
		float[] qx = new float[] { 10F, 10F, 30F, 30F };
		float[] qy = new float[] { 10F, 30F, 30F, 10F };
		VoxelPreviewRenderHelper.applyTaperedSeamPad(qx, qy, 0, 1.0D);
		assertTrue(qx[0] < 10F && qx[2] > 30F);
		assertTrue(qy[0] < 10F && qy[1] > 30F);

		float[] gx = new float[] { 10F, 10F, 30F, 30F };
		float[] gy = new float[] { 10F, 30F, 30F, 10F };
		VoxelPreviewRenderHelper.applyTaperedSeamPad(gx, gy, 0, 0.0D);
		assertArrayEquals(new float[] { 10F, 10F, 30F, 30F }, gx, 1e-6F);

		float[] halfUvs = VoxelPreviewRenderHelper.mapSubBoxUvs(4, 0.0F, 0.0F, 1.0F, 1.0F, -0.5F, -0.5F, -0.5F, 0.5F, 0.0F, 0.5F);
		assertEquals(8, halfUvs.length);
		// Bottom half (y0=-0.5..y1=0.0): vBot=1.0, vTop=0.5
		assertEquals(0.0F, halfUvs[0], 1e-6F);
		assertEquals(1.0F, halfUvs[1], 1e-6F);
		assertEquals(0.5F, halfUvs[5], 1e-6F);
	}

	@Test
	@DisplayName("Blueprint3DPreviewWidget and Area3DEditorWidget use seamless helper geometry, atlas textures, AO, and idle caching")
	void testViewerSourceContracts() throws IOException {
		String blueprintViewer = Files.readString(
			Path.of("src/client/java/com/example/client/gui/Blueprint3DPreviewWidget.java"),
			StandardCharsets.UTF_8
		);
		String areaEditor = Files.readString(
			Path.of("src/client/java/com/example/client/gui/Area3DEditorWidget.java"),
			StandardCharsets.UTF_8
		);

		for (String src : List.of(blueprintViewer, areaEditor)) {
			assertFalse(src.contains("-0.48F"), "Legacy -0.48F gap inset must not remain in 3D viewers");
			assertTrue(src.contains("VoxelPreviewRenderHelper.resolveNonFullSubBoxes"), "Must use seamless slab/stair sub-box geometry");
			assertTrue(src.contains("VoxelPreviewRenderHelper.shouldCullSlabFace"), "Must cull flush neighbor slab faces");
			assertTrue(src.contains("VoxelPreviewRenderHelper.computeFaceCornerAo"), "Must compute baked 4-corner AO");
			assertTrue(src.contains("VoxelPreviewRenderHelper.applyTaperedSeamPad"), "Must apply tapered screen-space seam pad");
			assertTrue(src.contains("VoxelPreviewRenderHelper.drawTexturedBlockQuadBatch"), "Must draw cached textured quad batch");
		}
		assertTrue(blueprintViewer.contains("cachedProjMesh"), "Blueprint3DPreviewWidget must cache idle-frame projections");
		assertTrue(areaEditor.contains("cachedProjMeshVersion"), "Area3DEditorWidget must cache idle-frame projections");
	}
}
