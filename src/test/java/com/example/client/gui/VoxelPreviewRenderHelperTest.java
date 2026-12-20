package com.example.client.gui;

import static org.junit.jupiter.api.Assertions.*;

import com.example.client.gui.VoxelPreviewRenderHelper.NonFullFallbackKind;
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
			assertTrue(src.contains("VoxelPreviewRenderHelper.usesBakedNonFullMesh"), "Must route non-full blocks to baked quad extraction");
			assertTrue(src.contains("VoxelPreviewRenderHelper.extractNonFullPreviewQuads"), "Must extract baked/fallback quads for non-full blocks");
			assertTrue(src.contains("VoxelPreviewRenderHelper.resolveConnectedPreviewState"), "Must infer default fence/wall/pane connections cleanly");
		}
		assertTrue(blueprintViewer.contains("cachedProjMesh"), "Blueprint3DPreviewWidget must cache idle-frame projections");
		assertTrue(blueprintViewer.contains("resolveFaceVisual(st, f, BlockPos.ORIGIN, true"), "Marketplace 3D preview must use neutral biome tinting");
		assertTrue(areaEditor.contains("cachedProjMeshVersion"), "Area3DEditorWidget must cache idle-frame projections");

		String explorer = Files.readString(
			Path.of("src/client/java/com/example/client/gui/BlueprintExplorerScreen.java"),
			StandardCharsets.UTF_8
		);
		assertTrue(explorer.contains("VoxelPreviewRenderHelper.resolveNonFullSubBoxes"), "BlueprintExplorerScreen must support seamless slab/stair geometry");
		assertTrue(explorer.contains("VoxelPreviewRenderHelper.usesBakedNonFullMesh"), "BlueprintExplorerScreen must extract baked non-full geometry");
		assertTrue(explorer.contains("VoxelPreviewRenderHelper.drawTexturedBlockQuadBatch"), "BlueprintExplorerScreen must support textured atlas quad batching");
	}

	@Test
	@DisplayName("Fallback silhouettes for torches, wall torches, connected fences, chests, beds, signs, and carpets")
	void testNonFullFallbackSilhouettesAndContracts() throws IOException {
		List<VoxelPreviewRenderHelper.SubBox> torchBoxes = VoxelPreviewRenderHelper.resolveBuiltinFallbackBoxes(
			NonFullFallbackKind.TORCH, Direction.NORTH, false, false, false, false
		);
		assertEquals(1, torchBoxes.size());
		assertEquals(-0.0625F, torchBoxes.get(0).x0(), 1e-5F);
		assertEquals(0.125F, torchBoxes.get(0).y1(), 1e-5F);

		List<VoxelPreviewRenderHelper.SubBox> wallTorchBoxes = VoxelPreviewRenderHelper.resolveBuiltinFallbackBoxes(
			NonFullFallbackKind.WALL_TORCH, Direction.EAST, false, false, false, false
		);
		assertEquals(1, wallTorchBoxes.size());
		assertTrue(wallTorchBoxes.get(0).x1() <= -0.18F, "East-facing wall torch must attach against west wall");

		assertEquals(1, VoxelPreviewRenderHelper.resolveBuiltinFallbackBoxes(
			NonFullFallbackKind.FENCE, Direction.NORTH, false, false, false, false
		).size());
		assertEquals(5, VoxelPreviewRenderHelper.resolveBuiltinFallbackBoxes(
			NonFullFallbackKind.FENCE, Direction.NORTH, true, false, true, false
		).size());
		assertEquals(9, VoxelPreviewRenderHelper.resolveBuiltinFallbackBoxes(
			NonFullFallbackKind.FENCE, Direction.NORTH, true, true, true, true
		).size());

		List<VoxelPreviewRenderHelper.SubBox> chestBoxes = VoxelPreviewRenderHelper.resolveBuiltinFallbackBoxes(
			NonFullFallbackKind.CHEST, Direction.NORTH, false, false, false, false
		);
		assertEquals(1, chestBoxes.size());
		assertEquals(-0.4375F, chestBoxes.get(0).x0(), 1e-5F);

		List<VoxelPreviewRenderHelper.SubBox> bedBoxes = VoxelPreviewRenderHelper.resolveBuiltinFallbackBoxes(
			NonFullFallbackKind.BED, Direction.NORTH, false, false, false, false
		);
		assertEquals(5, bedBoxes.size());

		List<VoxelPreviewRenderHelper.SubBox> signBoxes = VoxelPreviewRenderHelper.resolveBuiltinFallbackBoxes(
			NonFullFallbackKind.WALL_SIGN, Direction.SOUTH, false, false, false, false
		);
		assertEquals(1, signBoxes.size());
		assertTrue(signBoxes.get(0).z1() <= -0.37F);

		List<VoxelPreviewRenderHelper.SubBox> carpetBoxes = VoxelPreviewRenderHelper.resolveBuiltinFallbackBoxes(
			NonFullFallbackKind.CARPET, Direction.NORTH, false, false, false, false
		);
		assertEquals(1, carpetBoxes.size());
		assertEquals(-0.4375F, carpetBoxes.get(0).y1(), 1e-5F);

		String helperSrc = Files.readString(
			Path.of("src/client/java/com/example/client/gui/VoxelPreviewRenderHelper.java"),
			StandardCharsets.UTF_8
		);
		assertTrue(helperSrc.contains("BAKED_POS_INT_OFFSET") && helperSrc.contains("BAKED_UV_INT_OFFSET"));
		assertTrue(helperSrc.contains("isDiagonalCross"));
		assertTrue(helperSrc.contains("RenderSystem.disableCull()"));
		assertTrue(helperSrc.contains("resolveConnectedPreviewState"));
		assertTrue(helperSrc.contains("isFullCubeOutline"));
		assertTrue(helperSrc.contains("FabricBakedModel"));
		assertTrue(helperSrc.contains("sampleModelFace"));
		assertTrue(helperSrc.contains("RenderLayers.getBlockLayer"));
		assertTrue(helperSrc.contains("FluidTags.WATER"));

		String explorerSrc = Files.readString(
			Path.of("src/client/java/com/example/client/gui/BlueprintExplorerScreen.java"),
			StandardCharsets.UTF_8
		);
		assertTrue(explorerSrc.contains("VoxelPreviewRenderHelper.isFullOpaqueBlock"));

		String areaSrc = Files.readString(
			Path.of("src/client/java/com/example/client/gui/Area3DEditorWidget.java"),
			StandardCharsets.UTF_8
		);
		assertTrue(areaSrc.contains("VoxelPreviewRenderHelper.sampleModelFace"));
		assertTrue(areaSrc.contains("VoxelPreviewRenderHelper.isFullOpaqueBlock"));
	}

	@Test
	@DisplayName("Non-full VoxelShape blocks remain non-opaque and extract baked meshes even when opaque flag is true")
	void testModdedShapeAwareOpacityAndBakedMeshRouting() throws Exception {
		java.lang.reflect.Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
		unsafeField.setAccessible(true);
		sun.misc.Unsafe u = (sun.misc.Unsafe) unsafeField.get(null);

		Class<?> stateCls = Class.forName("net.minecraft.state.State");
		java.lang.reflect.Field ownerField = stateCls.getDeclaredField("owner");
		ownerField.setAccessible(true);
		java.lang.reflect.Field propField = stateCls.getDeclaredField("propertyMap");
		propField.setAccessible(true);

		net.minecraft.block.Block dummyBlock = (net.minecraft.block.Block) u.allocateInstance(net.minecraft.block.Block.class);
		net.minecraft.util.shape.VoxelShape pillarShape = net.minecraft.util.shape.VoxelShapes.cuboid(0.25D, 0.0D, 0.25D, 0.75D, 1.0D, 0.75D);

		class TestShapeState extends net.minecraft.block.BlockState {
			private static final java.util.Map<Integer, net.minecraft.util.shape.VoxelShape> SHAPES = new java.util.concurrent.ConcurrentHashMap<>();

			TestShapeState() {
				super(null, new it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap<>(), null);
			}

			@Override
			public boolean isAir() {
				return false;
			}

			@Override
			public boolean isLiquid() {
				return false;
			}

			@Override
			public boolean isOpaque() {
				return true;
			}

			@Override
			public net.minecraft.util.shape.VoxelShape getOutlineShape(net.minecraft.world.BlockView world, net.minecraft.util.math.BlockPos pos) {
				return SHAPES.get(System.identityHashCode(this));
			}
		}

		TestShapeState opaquePartialShapeState = (TestShapeState) u.allocateInstance(TestShapeState.class);
		ownerField.set(opaquePartialShapeState, dummyBlock);
		propField.set(opaquePartialShapeState, new it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap<>());
		TestShapeState.SHAPES.put(System.identityHashCode(opaquePartialShapeState), pillarShape);

		assertFalse(VoxelPreviewRenderHelper.isFullCubeOutline(opaquePartialShapeState),
			"Partial VoxelShape must not be treated as a full cube outline");
		assertFalse(VoxelPreviewRenderHelper.isFullOpaqueBlock(opaquePartialShapeState),
			"Modded partial-shape block omitting .nonOpaque() must not cull neighbor faces as a full cube");
		assertTrue(VoxelPreviewRenderHelper.usesBakedNonFullMesh(opaquePartialShapeState),
			"Modded partial-shape block omitting .nonOpaque() must extract baked/fallback non-full 3D geometry");

		TestShapeState fullOpaqueShapeState = (TestShapeState) u.allocateInstance(TestShapeState.class);
		ownerField.set(fullOpaqueShapeState, dummyBlock);
		propField.set(fullOpaqueShapeState, new it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap<>());
		TestShapeState.SHAPES.put(System.identityHashCode(fullOpaqueShapeState), net.minecraft.util.shape.VoxelShapes.fullCube());

		assertTrue(VoxelPreviewRenderHelper.isFullCubeOutline(fullOpaqueShapeState),
			"Full 1x1x1 VoxelShape must report full cube outline");
		assertTrue(VoxelPreviewRenderHelper.isFullOpaqueBlock(fullOpaqueShapeState),
			"Full 1x1x1 opaque block must report full opaque");
		assertFalse(VoxelPreviewRenderHelper.usesBakedNonFullMesh(fullOpaqueShapeState),
			"Full 1x1x1 opaque block must use standard culled cube path");
	}

	@Test
	@DisplayName("3D viewports rotate on plain Left-Click drag and pan on Cmd/Ctrl + Left-Click drag cleanly")
	void testCmdOrCtrlLeftDragPansAndPlainLeftDragRotates3DViewports() throws IOException {
		Blueprint3DPreviewWidget preview = new Blueprint3DPreviewWidget();
		float initialYaw = preview.getYaw();
		float initialPitch = preview.getPitch();

		// Plain Left-Click drag -> Rotate only
		assertTrue(preview.mouseClicked(40, 40, org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_1, 0, 0, 200, 150, false));
		assertTrue(preview.isDragging());
		assertFalse(preview.isPanning());
		assertTrue(preview.mouseDragged(25.0, -10.0));
		assertNotEquals(initialYaw, preview.getYaw(), 1e-5F);
		assertNotEquals(initialPitch, preview.getPitch(), 1e-5F);
		assertEquals(0.0F, preview.getPanX(), 1e-5F);
		assertEquals(0.0F, preview.getPanY(), 1e-5F);
		assertTrue(preview.mouseReleased(org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_1));
		assertFalse(preview.isDragging());
		assertFalse(preview.mouseDragged(10.0, 10.0));

		// Cmd/Ctrl + Left-Click drag -> Pan only, and releasing BUTTON_1 stops panning even if modifier was released
		float rotatedYaw = preview.getYaw();
		float rotatedPitch = preview.getPitch();
		assertTrue(preview.mouseClicked(40, 40, org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_1, 0, 0, 200, 150, true));
		assertTrue(preview.isPanning());
		assertFalse(preview.isDragging());
		assertTrue(preview.mouseDragged(18.0, -14.0));
		assertEquals(18.0F, preview.getPanX(), 1e-5F);
		assertEquals(-14.0F, preview.getPanY(), 1e-5F);
		assertEquals(rotatedYaw, preview.getYaw(), 1e-5F);
		assertEquals(rotatedPitch, preview.getPitch(), 1e-5F);
		assertTrue(preview.mouseReleased(org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_1));
		assertFalse(preview.isPanning());
		assertFalse(preview.mouseDragged(9.0, 9.0));

		// Area3DEditorWidget: Cmd/Ctrl + Left-Click drag pans cleanly without starting selection/orbiting
		Area3DEditorWidget editor = new Area3DEditorWidget(
			net.minecraft.util.math.BlockPos.ORIGIN,
			new net.minecraft.util.math.BlockPos(1, 1, 1),
			null,
			null
		);
		assertTrue(editor.mouseClicked(40, 40, org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_1, 0, 0, 200, 150, false, true, null));
		assertTrue(editor.isPanning());
		assertFalse(editor.isOrbiting());
		assertTrue(editor.mouseDragged(40, 40, org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_1, 12.0, -8.0));
		assertEquals(12.0F, editor.getPanX(), 1e-5F);
		assertEquals(-8.0F, editor.getPanY(), 1e-5F);
		assertEquals(0, editor.getSelectedCount());
		assertTrue(editor.mouseReleased(org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_1));
		assertFalse(editor.isPanning());
		assertFalse(editor.mouseDragged(40, 40, org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_1, 5.0, 5.0));

		// BlueprintExplorerScreen: Cmd/Ctrl + Left-Click pan & release contract
		String explorerSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BlueprintExplorerScreen.java"), StandardCharsets.UTF_8);
		assertTrue(explorerSrc.contains("isCommandOrControlModifierDown(this.client)"), "BlueprintExplorerScreen must check Cmd/Ctrl modifier on Left-Click");
		assertTrue(explorerSrc.contains("button == GLFW.GLFW_MOUSE_BUTTON_1 && (this.dragging || this.panning)"), "BlueprintExplorerScreen must clear panning on Left-Click release");
		assertTrue(explorerSrc.contains("+L-Drag: Move"), "BlueprintExplorerScreen HUD guide must reflect Cmd/Ctrl + L-Drag move control");
	}

	@Test
	@DisplayName("BlueprintExplorerScreen getBlockBounds honors SlabType state properties so double slabs render as full cubes")
	void testExplorerDoubleAndTopSlabBoundsContract() throws IOException {
		String explorerSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BlueprintExplorerScreen.java"), StandardCharsets.UTF_8);
		assertFalse(explorerSrc.contains("id.contains(\"slab\") && !id.contains(\"double\")"),
			"BlueprintExplorerScreen must not judge double slabs by block ID substring (oak_slab[type=double] lacks 'double' in its ID)");
		assertTrue(explorerSrc.contains("VoxelPreviewRenderHelper.isSlabDouble(state)"),
			"BlueprintExplorerScreen must return full 1x1x1 cube bounds for SlabType.DOUBLE");
		assertTrue(explorerSrc.contains("VoxelPreviewRenderHelper.isSlabTop(state)"),
			"BlueprintExplorerScreen must return upper-half bounds for SlabType.TOP");
		assertTrue(explorerSrc.contains("VoxelPreviewRenderHelper.isSlabBottom(state)"),
			"BlueprintExplorerScreen must return lower-half bounds for SlabType.BOTTOM");
		assertTrue(explorerSrc.contains("Wheel: Zoom"),
			"BlueprintExplorerScreen compact viewport guide must keep Zoom legible in split-pane width");
	}
}
