package com.example.client.gui;

import com.example.blueprint.BlockOrientationHelper;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.renderer.v1.Renderer;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.material.BlendMode;
import net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial;
import net.fabricmc.fabric.api.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.renderer.v1.mesh.MeshBuilder;
import net.fabricmc.fabric.api.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadView;
import net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel;
import net.fabricmc.fabric.api.renderer.v1.model.SpriteFinder;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.block.AbstractBannerBlock;
import net.minecraft.block.AbstractChestBlock;
import net.minecraft.block.AbstractRailBlock;
import net.minecraft.block.AbstractSignBlock;
import net.minecraft.block.AbstractSkullBlock;
import net.minecraft.block.BambooBlock;
import net.minecraft.block.BedBlock;
import net.minecraft.block.BellBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CampfireBlock;
import net.minecraft.block.CarpetBlock;
import net.minecraft.block.ChainBlock;
import net.minecraft.block.ConduitBlock;
import net.minecraft.block.CoralParentBlock;
import net.minecraft.block.DecoratedPotBlock;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FenceBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.FluidBlock;
import net.minecraft.block.LadderBlock;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.MultifaceGrowthBlock;
import net.minecraft.block.PaneBlock;
import net.minecraft.block.PlantBlock;
import net.minecraft.block.PressurePlateBlock;
import net.minecraft.block.SeagrassBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.SignBlock;
import net.minecraft.block.SnowBlock;
import net.minecraft.block.StainedGlassBlock;
import net.minecraft.block.StainedGlassPaneBlock;
import net.minecraft.block.SugarCaneBlock;
import net.minecraft.block.TallPlantBlock;
import net.minecraft.block.TallSeagrassBlock;
import net.minecraft.block.TintedGlassBlock;
import net.minecraft.block.TorchBlock;
import net.minecraft.block.TranslucentBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.block.VineBlock;
import net.minecraft.block.WallBannerBlock;
import net.minecraft.block.WallBlock;
import net.minecraft.block.WallHangingSignBlock;
import net.minecraft.block.WallSignBlock;
import net.minecraft.block.WallSkullBlock;
import net.minecraft.block.WallTorchBlock;
import net.minecraft.block.WeightedPressurePlateBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.BlockHalf;
import net.minecraft.block.enums.SlabType;
import net.minecraft.block.enums.StairShape;
import net.minecraft.block.enums.WallShape;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormatElement;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockRenderView;
import net.minecraft.world.EmptyBlockView;
import net.minecraft.world.biome.ColorResolver;
import net.minecraft.world.chunk.light.LightingProvider;
import org.joml.Matrix4f;

/**
 * Shared zero-lag voxel geometry, neighbor culling, baked corner ambient occlusion (AO),
 * block-atlas texture UV resolution, and tapered seam-pad helpers for 3D preview widgets
 * ({@link Blueprint3DPreviewWidget} and {@link Area3DEditorWidget}).
 */
public final class VoxelPreviewRenderHelper {

	public static final int[][] NORMALS = {
		{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}
	};

	public static final Direction[] FACE_DIRS = {
		Direction.UP, Direction.DOWN, Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH
	};

	private static final float[] AO_CURVE = { 0.72F, 0.81F, 0.91F, 1.00F };

	private VoxelPreviewRenderHelper() {}

	@FunctionalInterface
	public interface OccluderLookup {
		boolean isOccluder(int x, int y, int z);
	}

	@FunctionalInterface
	public interface NeighborStateLookup {
		BlockState getStateAtOffset(int dx, int dy, int dz);
	}

	@FunctionalInterface
	public interface FaceColorFallback {
		int getColor(BlockState state, int faceIndex);
	}

	public record SubBox(float x0, float y0, float z0, float x1, float y1, float z1, int hiddenFaceMask) {}

	public record PreviewQuad(
		float x0, float y0, float z0,
		float x1, float y1, float z1,
		float x2, float y2, float z2,
		float x3, float y3, float z3,
		float u0, float v0, float u1, float v1,
		float u2, float v2, float u3, float v3,
		float nx, float ny, float nz,
		float cx, float cy, float cz,
		int tintArgb,
		boolean emissive,
		boolean doubleSided,
		boolean applyAo,
		byte cullFaceIndex
	) {}

	public enum PreviewShapeKind { CUBE, SLAB_BOTTOM, SLAB_TOP, STAIR }

	public enum NonFullFallbackKind {
		TORCH, WALL_TORCH, FENCE, CHEST, BED, WALL_SIGN, WALL_BANNER,
		STANDING_SIGN, STANDING_BANNER, HANGING_SIGN, WALL_SKULL, STANDING_SKULL,
		BELL, DECORATED_POT, CONDUIT, SHULKER_BOX, FLUID, CARPET, PRESSURE_PLATE
	}

	public record FaceVisual(float u0, float v0, float u1, float v1, int tintArgb, boolean emissive, boolean hasSprite) {}

	private static final int BAKED_POS_INT_OFFSET;
	private static final int BAKED_UV_INT_OFFSET;

	static {
		int posOff = 0;
		int uvOff = 4;
		try {
			if (VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL != null) {
				int p = VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL.getOffset(VertexFormatElement.POSITION);
				int u = VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL.getOffset(VertexFormatElement.UV_0);
				if (p >= 0) posOff = p / 4;
				if (u >= 0) uvOff = u / 4;
			}
		} catch (Throwable ignored) {}
		BAKED_POS_INT_OFFSET = posOff;
		BAKED_UV_INT_OFFSET = uvOff;
	}

	public static boolean isSlabBottom(BlockState state) {
		return state != null
			&& BlockOrientationHelper.isSlab(state)
			&& state.contains(Properties.SLAB_TYPE)
			&& state.get(Properties.SLAB_TYPE) == SlabType.BOTTOM;
	}

	public static boolean isSlabTop(BlockState state) {
		return state != null
			&& BlockOrientationHelper.isSlab(state)
			&& state.contains(Properties.SLAB_TYPE)
			&& state.get(Properties.SLAB_TYPE) == SlabType.TOP;
	}

	public static boolean isSlabDouble(BlockState state) {
		return state != null
			&& BlockOrientationHelper.isSlab(state)
			&& state.contains(Properties.SLAB_TYPE)
			&& state.get(Properties.SLAB_TYPE) == SlabType.DOUBLE;
	}

	public static boolean isTranslucentMaterial(BlockState state) {
		if (state == null) return false;
		try {
			Block b = state.getBlock();
			if (b instanceof LeavesBlock) {
				return false;
			}
			if (b instanceof TranslucentBlock
				|| b instanceof StainedGlassPaneBlock
				|| state.isOf(Blocks.WATER)
				|| state.isOf(Blocks.ICE)
				|| state.isOf(Blocks.FROSTED_ICE)) {
				return true;
			}
			if (b instanceof FluidBlock) {
				return state.getFluidState() == null || !state.getFluidState().isIn(FluidTags.LAVA);
			}
			if (MinecraftClient.getInstance() != null) {
				return RenderLayers.getBlockLayer(state) == RenderLayer.getTranslucent();
			}
			return false;
		} catch (Throwable ignored) {
			return false;
		}
	}

	/**
	 * Returns true only when {@code state}'s outline shape fills a full 1x1x1 cube.
	 * Prevents non-full modded blocks that omit {@code .nonOpaque()} from collapsing into cubes
	 * or culling adjacent neighbors' faces.
	 */
	public static boolean isFullCubeOutline(BlockState state) {
		if (state == null) return false;
		try {
			VoxelShape shape = state.getOutlineShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN);
			return shape != null && !shape.isEmpty() && Block.isShapeFullCube(shape);
		} catch (Throwable ignored) {
			return false;
		}
	}

	public static boolean isFullOpaqueBlock(BlockState state) {
		if (state == null) return false;
		try {
			if (state.isAir() || isTranslucentMaterial(state)) return false;
			if (BlockOrientationHelper.isStairs(state)) return false;
			if (BlockOrientationHelper.isSlab(state)) {
				return isSlabDouble(state) && state.isOpaque();
			}
			if (!isFullCubeOutline(state)) {
				return false;
			}
			try {
				String id = Registries.BLOCK.getId(state.getBlock()).getPath().toLowerCase(Locale.ROOT);
				if (id.contains("glass") || id.contains("pane") || id.contains("door")
					|| id.contains("fence") || id.contains("wall") || id.contains("water")
					|| id.contains("leaves") || id.contains("torch") || id.contains("lantern")
					|| id.contains("flower") || id.contains("carpet") || id.contains("rail")
					|| id.contains("ladder") || id.contains("banner") || id.contains("sign")) {
					return false;
				}
			} catch (Throwable ignored) {}
			return state.isOpaque();
		} catch (Throwable ignored) {
			return false;
		}
	}

	public static boolean isEmissiveBlock(BlockState state) {
		if (state == null) return false;
		try {
			if (state.contains(Properties.LIT) && Boolean.TRUE.equals(state.get(Properties.LIT))) {
				return true;
			}
			String id = Registries.BLOCK.getId(state.getBlock()).getPath().toLowerCase(Locale.ROOT);
			return id.contains("lantern") || id.contains("torch") || id.contains("glowstone")
				|| id.contains("shroomlight") || id.contains("froglight") || id.contains("lava")
				|| id.contains("beacon") || id.contains("end_rod") || id.contains("sea_pickle")
				|| id.contains("magma");
		} catch (Throwable ignored) {
			return false;
		}
	}

	/**
	 * Determines whether a face on a half-slab should be culled against an adjacent block.
	 * Uses exact [-0.5, 0.5] contact semantics so adjacent matching slabs fuse seamlessly
	 * without hidden overlapping faces.
	 */
	public static boolean shouldCullSlabFace(
		int face,
		BlockState selfState,
		BlockState neighborState,
		boolean neighborOpaque
	) {
		return shouldCullSlabFace(
			face,
			isSlabBottom(selfState),
			isSlabTop(selfState),
			isSlabBottom(neighborState),
			isSlabTop(neighborState),
			neighborOpaque,
			neighborState == null || isTranslucentMaterial(neighborState)
		);
	}

	/**
	 * Pure shape-level slab face culling rule so headless tests can verify exact boundary semantics.
	 */
	public static boolean shouldCullSlabFace(
		int face,
		boolean selfBottom,
		boolean selfTop,
		boolean neighborBottom,
		boolean neighborTop,
		boolean neighborOpaque,
		boolean neighborTranslucent
	) {
		if (neighborTranslucent) {
			return false;
		}
		if (selfBottom) {
			if (face == 1) {
				return neighborOpaque || neighborTop;
			}
			if (face >= 2) {
				return neighborOpaque || neighborBottom;
			}
			return false;
		}
		if (selfTop) {
			if (face == 0) {
				return neighborOpaque || neighborBottom;
			}
			if (face >= 2) {
				return neighborOpaque || neighborTop;
			}
			return false;
		}
		return false;
	}

	/**
	 * Resolves exact sub-box geometry in [-0.5, +0.5] local space for slabs and stairs
	 * (including straight, inner, and outer stair corners), returning empty when the block
	 * should render as a standard full 1x1x1 cube.
	 */
	public static List<SubBox> resolveNonFullSubBoxes(BlockState state) {
		if (state == null) return List.of();
		if (isSlabBottom(state)) {
			return resolveNonFullSubBoxes(PreviewShapeKind.SLAB_BOTTOM, Direction.NORTH, BlockHalf.BOTTOM, StairShape.STRAIGHT);
		}
		if (isSlabTop(state)) {
			return resolveNonFullSubBoxes(PreviewShapeKind.SLAB_TOP, Direction.NORTH, BlockHalf.TOP, StairShape.STRAIGHT);
		}
		if (BlockOrientationHelper.isStairs(state) && state.contains(Properties.HORIZONTAL_FACING)) {
			Direction facing = state.get(Properties.HORIZONTAL_FACING);
			BlockHalf half = state.contains(Properties.BLOCK_HALF) ? state.get(Properties.BLOCK_HALF) : BlockHalf.BOTTOM;
			StairShape shape = state.contains(Properties.STAIR_SHAPE) ? state.get(Properties.STAIR_SHAPE) : StairShape.STRAIGHT;
			return resolveNonFullSubBoxes(PreviewShapeKind.STAIR, facing, half, shape);
		}
		return List.of();
	}

	/**
	 * Pure shape-descriptor overload resolving exact [-0.5, +0.5] sub-box geometry for slabs and stairs.
	 */
	public static List<SubBox> resolveNonFullSubBoxes(
		PreviewShapeKind kind,
		Direction facing,
		BlockHalf half,
		StairShape shape
	) {
		if (kind == null || kind == PreviewShapeKind.CUBE) {
			return List.of();
		}
		if (kind == PreviewShapeKind.SLAB_BOTTOM) {
			return List.of(new SubBox(-0.5F, -0.5F, -0.5F, 0.5F, 0.0F, 0.5F, 0));
		}
		if (kind == PreviewShapeKind.SLAB_TOP) {
			return List.of(new SubBox(-0.5F, 0.0F, -0.5F, 0.5F, 0.5F, 0.5F, 0));
		}
		Direction dir = facing != null ? facing : Direction.NORTH;
		boolean top = half == BlockHalf.TOP;
		StairShape stShape = shape != null ? shape : StairShape.STRAIGHT;

		List<SubBox> boxes = new ArrayList<>(3);
		if (top) {
			boxes.add(new SubBox(-0.5F, 0.0F, -0.5F, 0.5F, 0.5F, 0.5F, 0));
		} else {
			boxes.add(new SubBox(-0.5F, -0.5F, -0.5F, 0.5F, 0.0F, 0.5F, 0));
		}

		float sy0 = top ? -0.5F : 0.0F;
		float sy1 = top ? 0.0F : 0.5F;
		int touchingFaceBit = top ? (1 << 0) : (1 << 1); // UP=0 for top-half step touching base, DOWN=1 for bottom-half step touching base

		if (stShape == StairShape.STRAIGHT) {
			float[] xz = halfBoundsForDirection(dir);
			boxes.add(new SubBox(xz[0], sy0, xz[1], xz[2], sy1, xz[3], touchingFaceBit));
		} else if (stShape == StairShape.OUTER_LEFT || stShape == StairShape.OUTER_RIGHT) {
			Direction sideDir = (stShape == StairShape.OUTER_LEFT) ? dir.rotateYCounterclockwise() : dir.rotateYClockwise();
			float[] q = quadrantBounds(dir, sideDir);
			boxes.add(new SubBox(q[0], sy0, q[1], q[2], sy1, q[3], touchingFaceBit));
		} else {
			float[] xz = halfBoundsForDirection(dir);
			boxes.add(new SubBox(xz[0], sy0, xz[1], xz[2], sy1, xz[3], touchingFaceBit));
			Direction sideDir = (stShape == StairShape.INNER_LEFT) ? dir.rotateYCounterclockwise() : dir.rotateYClockwise();
			float[] q = quadrantBounds(dir.getOpposite(), sideDir);
			int hideAgainstMain = touchingFaceBit | (1 << faceIndexForDir(dir));
			boxes.add(new SubBox(q[0], sy0, q[1], q[2], sy1, q[3], hideAgainstMain));
		}
		return boxes;
	}

	private static float[] halfBoundsForDirection(Direction dir) {
		return switch (dir) {
			case NORTH -> new float[] { -0.5F, -0.5F, 0.5F, 0.0F };
			case SOUTH -> new float[] { -0.5F, 0.0F, 0.5F, 0.5F };
			case WEST -> new float[] { -0.5F, -0.5F, 0.0F, 0.5F };
			case EAST -> new float[] { 0.0F, -0.5F, 0.5F, 0.5F };
			default -> new float[] { -0.5F, -0.5F, 0.5F, 0.0F };
		};
	}

	private static float[] quadrantBounds(Direction d1, Direction d2) {
		float x0 = -0.5F, z0 = -0.5F, x1 = 0.5F, z1 = 0.5F;
		for (Direction d : new Direction[] { d1, d2 }) {
			switch (d) {
				case NORTH -> z1 = 0.0F;
				case SOUTH -> z0 = 0.0F;
				case WEST -> x1 = 0.0F;
				case EAST -> x0 = 0.0F;
				default -> {}
			}
		}
		return new float[] { x0, z0, x1, z1 };
	}

	private static int faceIndexForDir(Direction dir) {
		return switch (dir) {
			case UP -> 0;
			case DOWN -> 1;
			case EAST -> 2;
			case WEST -> 3;
			case SOUTH -> 4;
			case NORTH -> 5;
		};
	}

	/**
	 * Computes exact 3D quad corner coordinates for a face of a sub-box in [-0.5, 0.5] cell space.
	 */
	public static float[][] getSubBoxFaceCorners(int face, float x0, float y0, float z0, float x1, float y1, float z1) {
		return switch (face) {
			case 0 -> new float[][] { { x0, y1, z0 }, { x0, y1, z1 }, { x1, y1, z1 }, { x1, y1, z0 } }; // UP
			case 1 -> new float[][] { { x0, y0, z1 }, { x0, y0, z0 }, { x1, y0, z0 }, { x1, y0, z1 } }; // DOWN
			case 2 -> new float[][] { { x1, y0, z0 }, { x1, y1, z0 }, { x1, y1, z1 }, { x1, y0, z1 } }; // EAST
			case 3 -> new float[][] { { x0, y0, z1 }, { x0, y1, z1 }, { x0, y1, z0 }, { x0, y0, z0 } }; // WEST
			case 4 -> new float[][] { { x0, y0, z1 }, { x1, y0, z1 }, { x1, y1, z1 }, { x0, y1, z1 } }; // SOUTH
			default -> new float[][] { { x1, y0, z0 }, { x0, y0, z0 }, { x0, y1, z0 }, { x1, y1, z0 } }; // NORTH
		};
	}

	/**
	 * Computes smooth 4-corner voxel Ambient Occlusion (AO) multipliers for a face at grid coordinate {@code (x, y, z)}.
	 */
	public static float[] computeFaceCornerAo(int face, int x, int y, int z, OccluderLookup occluder) {
		if (occluder == null) {
			return new float[] { 1.0F, 1.0F, 1.0F, 1.0F };
		}
		int[] n = NORMALS[face];
		int bx = x + n[0];
		int by = y + n[1];
		int bz = z + n[2];

		float[] out = new float[4];
		switch (face) {
			case 0 -> { // UP: (-X,-Z), (-X,+Z), (+X,+Z), (+X,-Z)
				out[0] = cornerAo(occluder.isOccluder(bx - 1, by, bz), occluder.isOccluder(bx, by, bz - 1), occluder.isOccluder(bx - 1, by, bz - 1));
				out[1] = cornerAo(occluder.isOccluder(bx - 1, by, bz), occluder.isOccluder(bx, by, bz + 1), occluder.isOccluder(bx - 1, by, bz + 1));
				out[2] = cornerAo(occluder.isOccluder(bx + 1, by, bz), occluder.isOccluder(bx, by, bz + 1), occluder.isOccluder(bx + 1, by, bz + 1));
				out[3] = cornerAo(occluder.isOccluder(bx + 1, by, bz), occluder.isOccluder(bx, by, bz - 1), occluder.isOccluder(bx + 1, by, bz - 1));
			}
			case 1 -> { // DOWN: (-X,+Z), (-X,-Z), (+X,-Z), (+X,+Z)
				out[0] = cornerAo(occluder.isOccluder(bx - 1, by, bz), occluder.isOccluder(bx, by, bz + 1), occluder.isOccluder(bx - 1, by, bz + 1));
				out[1] = cornerAo(occluder.isOccluder(bx - 1, by, bz), occluder.isOccluder(bx, by, bz - 1), occluder.isOccluder(bx - 1, by, bz - 1));
				out[2] = cornerAo(occluder.isOccluder(bx + 1, by, bz), occluder.isOccluder(bx, by, bz - 1), occluder.isOccluder(bx + 1, by, bz - 1));
				out[3] = cornerAo(occluder.isOccluder(bx + 1, by, bz), occluder.isOccluder(bx, by, bz + 1), occluder.isOccluder(bx + 1, by, bz + 1));
			}
			case 2 -> { // EAST (+X): (y0,z0), (y1,z0), (y1,z1), (y0,z1)
				out[0] = cornerAo(occluder.isOccluder(bx, by - 1, bz), occluder.isOccluder(bx, by, bz - 1), occluder.isOccluder(bx, by - 1, bz - 1));
				out[1] = cornerAo(occluder.isOccluder(bx, by + 1, bz), occluder.isOccluder(bx, by, bz - 1), occluder.isOccluder(bx, by + 1, bz - 1));
				out[2] = cornerAo(occluder.isOccluder(bx, by + 1, bz), occluder.isOccluder(bx, by, bz + 1), occluder.isOccluder(bx, by + 1, bz + 1));
				out[3] = cornerAo(occluder.isOccluder(bx, by - 1, bz), occluder.isOccluder(bx, by, bz + 1), occluder.isOccluder(bx, by - 1, bz + 1));
			}
			case 3 -> { // WEST (-X): (y0,z1), (y1,z1), (y1,z0), (y0,z0)
				out[0] = cornerAo(occluder.isOccluder(bx, by - 1, bz), occluder.isOccluder(bx, by, bz + 1), occluder.isOccluder(bx, by - 1, bz + 1));
				out[1] = cornerAo(occluder.isOccluder(bx, by + 1, bz), occluder.isOccluder(bx, by, bz + 1), occluder.isOccluder(bx, by + 1, bz + 1));
				out[2] = cornerAo(occluder.isOccluder(bx, by + 1, bz), occluder.isOccluder(bx, by, bz - 1), occluder.isOccluder(bx, by + 1, bz - 1));
				out[3] = cornerAo(occluder.isOccluder(bx, by - 1, bz), occluder.isOccluder(bx, by, bz - 1), occluder.isOccluder(bx, by - 1, bz - 1));
			}
			case 4 -> { // SOUTH (+Z): (x0,y0), (x1,y0), (x1,y1), (x0,y1)
				out[0] = cornerAo(occluder.isOccluder(bx - 1, by, bz), occluder.isOccluder(bx, by - 1, bz), occluder.isOccluder(bx - 1, by - 1, bz));
				out[1] = cornerAo(occluder.isOccluder(bx + 1, by, bz), occluder.isOccluder(bx, by - 1, bz), occluder.isOccluder(bx + 1, by - 1, bz));
				out[2] = cornerAo(occluder.isOccluder(bx + 1, by, bz), occluder.isOccluder(bx, by + 1, bz), occluder.isOccluder(bx + 1, by + 1, bz));
				out[3] = cornerAo(occluder.isOccluder(bx - 1, by, bz), occluder.isOccluder(bx, by + 1, bz), occluder.isOccluder(bx - 1, by + 1, bz));
			}
			default -> { // NORTH (-Z): (x1,y0), (x0,y0), (x0,y1), (x1,y1)
				out[0] = cornerAo(occluder.isOccluder(bx + 1, by, bz), occluder.isOccluder(bx, by - 1, bz), occluder.isOccluder(bx + 1, by - 1, bz));
				out[1] = cornerAo(occluder.isOccluder(bx - 1, by, bz), occluder.isOccluder(bx, by - 1, bz), occluder.isOccluder(bx - 1, by - 1, bz));
				out[2] = cornerAo(occluder.isOccluder(bx - 1, by, bz), occluder.isOccluder(bx, by + 1, bz), occluder.isOccluder(bx - 1, by + 1, bz));
				out[3] = cornerAo(occluder.isOccluder(bx + 1, by, bz), occluder.isOccluder(bx, by + 1, bz), occluder.isOccluder(bx + 1, by + 1, bz));
			}
		}
		return out;
	}

	private static float cornerAo(boolean side1, boolean side2, boolean corner) {
		if (side1 && side2) {
			return AO_CURVE[0];
		}
		int level = 3 - ((side1 ? 1 : 0) + (side2 ? 1 : 0) + (corner ? 1 : 0));
		return AO_CURVE[Math.max(0, Math.min(3, level))];
	}

	/**
	 * Applies tiny tapered screen-space outward seam padding (~0.32 px, tapering to 0 at grazing angles)
	 * to eliminate hairline sub-pixel cracks between adjacent slabs, stairs, and cubes.
	 */
	public static void applyTaperedSeamPad(float[] projQuadX, float[] projQuadY, int baseVertex, double normalDepth) {
		float pad = (float) (0.32D * Math.min(1.0D, Math.abs(normalDepth) * 4.0D));
		if (pad <= 0.01F) {
			return;
		}
		float cx = (projQuadX[baseVertex] + projQuadX[baseVertex + 1] + projQuadX[baseVertex + 2] + projQuadX[baseVertex + 3]) * 0.25F;
		float cy = (projQuadY[baseVertex] + projQuadY[baseVertex + 1] + projQuadY[baseVertex + 2] + projQuadY[baseVertex + 3]) * 0.25F;
		for (int i = 0; i < 4; i++) {
			float rx = projQuadX[baseVertex + i] - cx;
			float ry = projQuadY[baseVertex + i] - cy;
			float len = MathHelper.sqrt(rx * rx + ry * ry);
			if (len > 0.25F) {
				projQuadX[baseVertex + i] += (rx / len) * pad;
				projQuadY[baseVertex + i] += (ry / len) * pad;
			}
		}
	}

	/**
	 * Returns true for non-full-cube blocks (torches, fences, walls, panes, bars, doors, trapdoors,
	 * lanterns, foliage, buttons, levers, chests, beds, signs, etc.) that should extract authentic
	 * baked-model or fallback sub-box 3D geometry instead of falling back to a 1x1x1 cube.
	 */
	public static boolean usesBakedNonFullMesh(BlockState state) {
		if (state == null || state.isAir()) return false;
		if (isSlabBottom(state) || isSlabTop(state) || BlockOrientationHelper.isStairs(state)) {
			return false;
		}
		if (isFullOpaqueBlock(state)) {
			return false;
		}
		try {
			Block b = state.getBlock();
			if (b instanceof LeavesBlock || b instanceof TintedGlassBlock || b instanceof StainedGlassBlock) {
				return false;
			}
			try {
				if (state.isOf(Blocks.GLASS) || state.isOf(Blocks.ICE) || state.isOf(Blocks.FROSTED_ICE)
					|| state.isOf(Blocks.SLIME_BLOCK) || state.isOf(Blocks.HONEY_BLOCK)) {
					return false;
				}
			} catch (LinkageError ignored) {}
			if (b instanceof TorchBlock || b instanceof WallTorchBlock || b instanceof FenceBlock
				|| b instanceof FenceGateBlock || b instanceof WallBlock || b instanceof PaneBlock
				|| b instanceof DoorBlock || b instanceof TrapdoorBlock || b instanceof LanternBlock
				|| b instanceof CarpetBlock || b instanceof PressurePlateBlock || b instanceof WeightedPressurePlateBlock
				|| b instanceof SnowBlock || b instanceof FluidBlock
				|| b instanceof AbstractChestBlock<?> || b instanceof BedBlock || b instanceof AbstractSignBlock
				|| b instanceof AbstractBannerBlock || b instanceof AbstractSkullBlock || b instanceof BellBlock
				|| b instanceof ShulkerBoxBlock || b instanceof ConduitBlock || b instanceof DecoratedPotBlock) {
				return true;
			}
			return !isFullCubeOutline(state);
		} catch (Throwable ignored) {}
		return false;
	}

	/**
	 * Infers visual horizontal connections on fences, walls, and panes/bars when the supplied state
	 * has no active connections (e.g. painted in 3D Area Editor from default block states) while leaving
	 * already-connected blueprint states untouched.
	 */
	public static BlockState resolveConnectedPreviewState(BlockState state, NeighborStateLookup lookup, boolean forceInfer) {
		if (state == null || lookup == null) return state;
		try {
			Block b = state.getBlock();
			if (b instanceof FenceBlock) {
				boolean hasExplicit = Boolean.TRUE.equals(state.get(Properties.NORTH))
					|| Boolean.TRUE.equals(state.get(Properties.SOUTH))
					|| Boolean.TRUE.equals(state.get(Properties.EAST))
					|| Boolean.TRUE.equals(state.get(Properties.WEST));
				if (hasExplicit && !forceInfer) return state;
				BlockState out = state;
				out = out.with(Properties.NORTH, canFenceConnectTo(b, lookup.getStateAtOffset(0, 0, -1), Direction.NORTH));
				out = out.with(Properties.SOUTH, canFenceConnectTo(b, lookup.getStateAtOffset(0, 0, 1), Direction.SOUTH));
				out = out.with(Properties.EAST, canFenceConnectTo(b, lookup.getStateAtOffset(1, 0, 0), Direction.EAST));
				out = out.with(Properties.WEST, canFenceConnectTo(b, lookup.getStateAtOffset(-1, 0, 0), Direction.WEST));
				return out;
			}
			if (b instanceof PaneBlock) {
				boolean hasExplicit = Boolean.TRUE.equals(state.get(Properties.NORTH))
					|| Boolean.TRUE.equals(state.get(Properties.SOUTH))
					|| Boolean.TRUE.equals(state.get(Properties.EAST))
					|| Boolean.TRUE.equals(state.get(Properties.WEST));
				if (hasExplicit && !forceInfer) return state;
				BlockState out = state;
				out = out.with(Properties.NORTH, canPaneConnectTo(lookup.getStateAtOffset(0, 0, -1)));
				out = out.with(Properties.SOUTH, canPaneConnectTo(lookup.getStateAtOffset(0, 0, 1)));
				out = out.with(Properties.EAST, canPaneConnectTo(lookup.getStateAtOffset(1, 0, 0)));
				out = out.with(Properties.WEST, canPaneConnectTo(lookup.getStateAtOffset(-1, 0, 0)));
				return out;
			}
			if (b instanceof WallBlock) {
				boolean hasExplicit = state.get(Properties.NORTH_WALL_SHAPE) != WallShape.NONE
					|| state.get(Properties.SOUTH_WALL_SHAPE) != WallShape.NONE
					|| state.get(Properties.EAST_WALL_SHAPE) != WallShape.NONE
					|| state.get(Properties.WEST_WALL_SHAPE) != WallShape.NONE;
				if (hasExplicit && !forceInfer) return state;
				boolean n = canWallConnectTo(lookup.getStateAtOffset(0, 0, -1));
				boolean s = canWallConnectTo(lookup.getStateAtOffset(0, 0, 1));
				boolean e = canWallConnectTo(lookup.getStateAtOffset(1, 0, 0));
				boolean w = canWallConnectTo(lookup.getStateAtOffset(-1, 0, 0));
				BlockState above = lookup.getStateAtOffset(0, 1, 0);
				boolean tallAll = above != null && !above.isAir() && above.getBlock() instanceof WallBlock;
				WallShape defShape = tallAll ? WallShape.TALL : WallShape.LOW;
				boolean up = !(n && s && !e && !w) && !(e && w && !n && !s) || (above != null && !above.isAir());
				return state
					.with(Properties.NORTH_WALL_SHAPE, n ? defShape : WallShape.NONE)
					.with(Properties.SOUTH_WALL_SHAPE, s ? defShape : WallShape.NONE)
					.with(Properties.EAST_WALL_SHAPE, e ? defShape : WallShape.NONE)
					.with(Properties.WEST_WALL_SHAPE, w ? defShape : WallShape.NONE)
					.with(Properties.UP, up);
			}
		} catch (Throwable ignored) {}
		return state;
	}

	private static boolean canFenceConnectTo(Block selfFence, BlockState neighbor, Direction towardsNeighbor) {
		if (neighbor == null || neighbor.isAir()) return false;
		Block nb = neighbor.getBlock();
		if (nb instanceof FenceBlock) {
			return (selfFence == Blocks.NETHER_BRICK_FENCE) == (nb == Blocks.NETHER_BRICK_FENCE);
		}
		if (nb instanceof FenceGateBlock && neighbor.contains(Properties.HORIZONTAL_FACING)) {
			Direction gateFacing = neighbor.get(Properties.HORIZONTAL_FACING);
			return gateFacing.getAxis() != towardsNeighbor.getAxis();
		}
		return isFullOpaqueBlock(neighbor);
	}

	private static boolean canPaneConnectTo(BlockState neighbor) {
		if (neighbor == null || neighbor.isAir()) return false;
		Block nb = neighbor.getBlock();
		return nb instanceof PaneBlock || nb instanceof WallBlock || isFullOpaqueBlock(neighbor);
	}

	private static boolean canWallConnectTo(BlockState neighbor) {
		if (neighbor == null || neighbor.isAir()) return false;
		Block nb = neighbor.getBlock();
		return nb instanceof WallBlock || nb instanceof FenceGateBlock || isFullOpaqueBlock(neighbor);
	}

	/**
	 * Extracts exact 3D quads and block-atlas UVs for non-full blocks (torches, wall torches,
	 * fences, walls, panes, doors, trapdoors, lanterns, cross foliage, etc.) from Minecraft's
	 * {@link BakedModel}, falling back cleanly to scaled {@link SubBox} primitives for built-in
	 * {@code BlockEntityRenderer} blocks (chests, beds, signs, banners, skulls, bells) and
	 * headless JUnit tests.
	 */
	public static List<PreviewQuad> extractNonFullPreviewQuads(
		BlockState state,
		BlockPos worldPos,
		boolean useNeutralBiome,
		int x, int y, int z,
		OccluderLookup occluder,
		float[] whiteUv,
		FaceColorFallback fallbackColorFn
	) {
		if (state == null || state.isAir()) return List.of();
		boolean emissive = isEmissiveBlock(state);
		boolean translucent = isTranslucentMaterial(state);
		int alpha = state.isOf(Blocks.WATER) ? 0xB8 : (translucent ? 0xCC : 0xFF);
		boolean thinDoubleSidedBlock = isThinOrCrossCutoutBlock(state);
		List<PreviewQuad> out = new ArrayList<>(12);

		try {
			MinecraftClient client = MinecraftClient.getInstance();
			if (client != null && client.getBlockRenderManager() != null) {
				BakedModel model = client.getBlockRenderManager().getModel(state);
				if (model != null && !model.isBuiltin()) {
					for (int f = 0; f < 6; f++) {
						int[] norm = NORMALS[f];
						boolean neighborOccludes = occluder != null && occluder.isOccluder(x + norm[0], y + norm[1], z + norm[2]);
						if (neighborOccludes && f != 0) {
							continue;
						}
						byte cullFace = (neighborOccludes && f == 0) ? (byte) 0 : (byte) -1;
						List<BakedQuad> quads = model.getQuads(state, FACE_DIRS[f], Random.create(42L));
						if (quads != null) {
							for (BakedQuad q : quads) {
								appendUnpackedBakedQuad(out, q, state, client, worldPos, useNeutralBiome, alpha, emissive, thinDoubleSidedBlock, cullFace);
							}
						}
					}
					List<BakedQuad> unculled = model.getQuads(state, null, Random.create(42L));
					if (unculled != null) {
						for (BakedQuad q : unculled) {
							appendUnpackedBakedQuad(out, q, state, client, worldPos, useNeutralBiome, alpha, emissive, thinDoubleSidedBlock, (byte) -1);
						}
					}
					// Support Fabric Rendering API models (e.g. CTM/Continuity/Create/custom FabricBakedModel blocks)
					// whose getQuads(...) is empty and emit geometry via emitBlockQuads(...).
					if (out.isEmpty() && model instanceof FabricBakedModel fbm && !fbm.isVanillaAdapter()) {
						appendFabricModelQuads(out, model, fbm, state, client, worldPos, useNeutralBiome, alpha, emissive, thinDoubleSidedBlock, x, y, z, occluder);
					}
					if (!out.isEmpty()) {
						return out;
					}
				}
			}
		} catch (Throwable ignored) {}

		// Built-in BlockEntity models (chests, beds, signs, banners, skulls, bells, fluids) and headless tests
		return buildFallbackSubBoxQuads(state, worldPos, useNeutralBiome, emissive, alpha, thinDoubleSidedBlock, whiteUv, fallbackColorFn);
	}

	private static boolean isThinOrCrossCutoutBlock(BlockState state) {
		if (state == null) return false;
		try {
			Block b = state.getBlock();
			if (b instanceof PaneBlock
				|| b instanceof DoorBlock
				|| b instanceof TrapdoorBlock
				|| b instanceof TorchBlock
				|| b instanceof WallTorchBlock
				|| b instanceof PlantBlock
				|| b instanceof TallPlantBlock
				|| b instanceof VineBlock
				|| b instanceof MultifaceGrowthBlock
				|| b instanceof LadderBlock
				|| b instanceof AbstractRailBlock
				|| b instanceof SugarCaneBlock
				|| b instanceof BambooBlock
				|| b instanceof LanternBlock
				|| b instanceof CampfireBlock
				|| b instanceof ChainBlock
				|| b instanceof SeagrassBlock
				|| b instanceof TallSeagrassBlock
				|| b instanceof CoralParentBlock) {
				return true;
			}
			String id = Registries.BLOCK.getId(b).getPath().toLowerCase(Locale.ROOT);
			return id.contains("flower") || id.contains("tulip") || id.contains("orchid") || id.contains("daisy")
				|| id.contains("poppy") || id.contains("dandelion") || id.contains("grass") || id.contains("fern")
				|| id.contains("sapling") || id.contains("vine") || id.contains("lichen") || id.contains("ladder")
				|| id.contains("rail") || id.contains("cobweb") || id.contains("bamboo") || id.contains("sugar_cane")
				|| id.contains("bush") || id.contains("sprout") || id.contains("roots") || id.contains("fungus")
				|| id.contains("mushroom") || id.contains("wheat") || id.contains("carrot") || id.contains("potato")
				|| id.contains("beetroot") || id.contains("lantern") || id.contains("chain") || id.contains("campfire");
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static boolean isValidBlockAtlasSprite(Sprite sprite) {
		return sprite != null
			&& SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE.equals(sprite.getAtlasId())
			&& sprite.getContents() != null
			&& !sprite.getContents().getId().getPath().contains("missing");
	}

	private static int resolveQuadTintArgb(
		BlockState state,
		MinecraftClient client,
		BlockPos worldPos,
		boolean useNeutralBiome,
		int baseRgb,
		int colorIndex,
		int alpha
	) {
		int tintRgb = baseRgb & 0xFFFFFF;
		if (colorIndex >= 0 && client != null && client.getBlockColors() != null) {
			try {
				int c = client.getBlockColors().getColor(
					state,
					useNeutralBiome ? null : client.world,
					useNeutralBiome ? null : worldPos,
					colorIndex
				);
				if (c != -1) {
					tintRgb = multiplyRgb(tintRgb, c & 0xFFFFFF);
				}
			} catch (Throwable ignored) {}
		} else if (state.getFluidState() != null && state.getFluidState().isIn(FluidTags.WATER)) {
			try {
				int waterTint = (!useNeutralBiome && client != null && client.world != null)
					? BiomeColors.getWaterColor(client.world, worldPos)
					: 0x3F76E4;
				tintRgb = multiplyRgb(tintRgb, waterTint & 0xFFFFFF);
			} catch (Throwable ignored) {
				tintRgb = multiplyRgb(tintRgb, 0x3F76E4);
			}
		}
		return ((alpha & 0xFF) << 24) | tintRgb;
	}

	private static int multiplyRgb(int a, int b) {
		if ((a & 0xFFFFFF) == 0xFFFFFF) return b & 0xFFFFFF;
		if ((b & 0xFFFFFF) == 0xFFFFFF) return a & 0xFFFFFF;
		int r = (((a >> 16) & 0xFF) * ((b >> 16) & 0xFF)) / 255;
		int g = (((a >> 8) & 0xFF) * ((b >> 8) & 0xFF)) / 255;
		int bl = ((a & 0xFF) * (b & 0xFF)) / 255;
		return (r << 16) | (g << 8) | bl;
	}

	private static void appendUnpackedBakedQuad(
		List<PreviewQuad> out,
		BakedQuad q,
		BlockState state,
		MinecraftClient client,
		BlockPos worldPos,
		boolean useNeutralBiome,
		int alpha,
		boolean emissive,
		boolean doubleSidedHint,
		byte cullFaceIndex
	) {
		if (q == null || !isValidBlockAtlasSprite(q.getSprite())) return;
		int[] vd = q.getVertexData();
		if (vd == null || vd.length < 24) return;
		int stride = vd.length / 4;
		if (stride < BAKED_UV_INT_OFFSET + 2) return;

		int pOff = BAKED_POS_INT_OFFSET;
		int uOff = BAKED_UV_INT_OFFSET;

		float x0 = Float.intBitsToFloat(vd[pOff]) - 0.5F;
		float y0 = Float.intBitsToFloat(vd[pOff + 1]) - 0.5F;
		float z0 = Float.intBitsToFloat(vd[pOff + 2]) - 0.5F;
		float u0 = Float.intBitsToFloat(vd[uOff]);
		float v0 = Float.intBitsToFloat(vd[uOff + 1]);

		float x1 = Float.intBitsToFloat(vd[stride + pOff]) - 0.5F;
		float y1 = Float.intBitsToFloat(vd[stride + pOff + 1]) - 0.5F;
		float z1 = Float.intBitsToFloat(vd[stride + pOff + 2]) - 0.5F;
		float u1 = Float.intBitsToFloat(vd[stride + uOff]);
		float v1 = Float.intBitsToFloat(vd[stride + uOff + 1]);

		float x2 = Float.intBitsToFloat(vd[stride * 2 + pOff]) - 0.5F;
		float y2 = Float.intBitsToFloat(vd[stride * 2 + pOff + 1]) - 0.5F;
		float z2 = Float.intBitsToFloat(vd[stride * 2 + pOff + 2]) - 0.5F;
		float u2 = Float.intBitsToFloat(vd[stride * 2 + uOff]);
		float v2 = Float.intBitsToFloat(vd[stride * 2 + uOff + 1]);

		float x3 = Float.intBitsToFloat(vd[stride * 3 + pOff]) - 0.5F;
		float y3 = Float.intBitsToFloat(vd[stride * 3 + pOff + 1]) - 0.5F;
		float z3 = Float.intBitsToFloat(vd[stride * 3 + pOff + 2]) - 0.5F;
		float u3 = Float.intBitsToFloat(vd[stride * 3 + uOff]);
		float v3 = Float.intBitsToFloat(vd[stride * 3 + uOff + 1]);

		int argb = resolveQuadTintArgb(
			state, client, worldPos, useNeutralBiome, 0xFFFFFF,
			q.hasColor() ? q.getColorIndex() : -1, alpha
		);
		boolean doubleSided = doubleSidedHint || !q.hasShade();
		boolean applyAo = !emissive && q.hasShade() && !doubleSidedHint;
		appendQuadGeometry(
			out, x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
			u0, v0, u1, v1, u2, v2, u3, v3, argb, emissive, doubleSided, applyAo, cullFaceIndex
		);
	}

	private static void appendQuadGeometry(
		List<PreviewQuad> out,
		float x0, float y0, float z0,
		float x1, float y1, float z1,
		float x2, float y2, float z2,
		float x3, float y3, float z3,
		float u0, float v0, float u1, float v1,
		float u2, float v2, float u3, float v3,
		int argb, boolean emissive, boolean doubleSided, boolean applyAo, byte cullFaceIndex
	) {
		float ax = x1 - x0, ay = y1 - y0, az = z1 - z0;
		float bx = x2 - x0, by = y2 - y0, bz = z2 - z0;
		float nx = ay * bz - az * by;
		float ny = az * bx - ax * bz;
		float nz = ax * by - ay * bx;
		float lenSq = nx * nx + ny * ny + nz * nz;
		if (lenSq < 1.0E-8F) {
			return;
		}
		float invLen = 1.0F / MathHelper.sqrt(lenSq);
		nx *= invLen;
		ny *= invLen;
		nz *= invLen;

		// Split center-intersecting diagonal cross quads (flowers, tall grass, saplings, etc.) cleanly so
		// Painter's depth sorting renders both wings interleaving without half-clipping flicker.
		boolean isDiagonalCross = Math.abs(nx) > 0.25F && Math.abs(nz) > 0.25F && Math.abs(ny) < 0.25F;
		if (isDiagonalCross) {
			float minX = Math.min(Math.min(x0, x1), Math.min(x2, x3));
			float maxX = Math.max(Math.max(x0, x1), Math.max(x2, x3));
			float minZ = Math.min(Math.min(z0, z1), Math.min(z2, z3));
			float maxZ = Math.max(Math.max(z0, z1), Math.max(z2, z3));
			if (minX < -0.05F && maxX > 0.05F && minZ < -0.05F && maxZ > 0.05F) {
				boolean splitAlong03 = (Math.abs(x3 - x0) + Math.abs(z3 - z0)) > (Math.abs(x1 - x0) + Math.abs(z1 - z0));
				if (splitAlong03) {
					float mxTop = (x0 + x3) * 0.5F, myTop = (y0 + y3) * 0.5F, mzTop = (z0 + z3) * 0.5F;
					float muTop = (u0 + u3) * 0.5F, mvTop = (v0 + v3) * 0.5F;
					float mxBot = (x1 + x2) * 0.5F, myBot = (y1 + y2) * 0.5F, mzBot = (z1 + z2) * 0.5F;
					float muBot = (u1 + u2) * 0.5F, mvBot = (v1 + v2) * 0.5F;
					out.add(buildPreviewQuad(x0, y0, z0, x1, y1, z1, mxBot, myBot, mzBot, mxTop, myTop, mzTop,
						u0, v0, u1, v1, muBot, mvBot, muTop, mvTop, nx, ny, nz, argb, emissive, true, false, cullFaceIndex));
					out.add(buildPreviewQuad(mxTop, myTop, mzTop, mxBot, myBot, mzBot, x2, y2, z2, x3, y3, z3,
						muTop, mvTop, muBot, mvBot, u2, v2, u3, v3, nx, ny, nz, argb, emissive, true, false, cullFaceIndex));
					return;
				} else {
					float mxA = (x0 + x1) * 0.5F, myA = (y0 + y1) * 0.5F, mzA = (z0 + z1) * 0.5F;
					float muA = (u0 + u1) * 0.5F, mvA = (v0 + v1) * 0.5F;
					float mxB = (x3 + x2) * 0.5F, myB = (y3 + y2) * 0.5F, mzB = (z3 + z2) * 0.5F;
					float muB = (u3 + u2) * 0.5F, mvB = (v3 + v2) * 0.5F;
					out.add(buildPreviewQuad(x0, y0, z0, mxA, myA, mzA, mxB, myB, mzB, x3, y3, z3,
						u0, v0, muA, mvA, muB, mvB, u3, v3, nx, ny, nz, argb, emissive, true, false, cullFaceIndex));
					out.add(buildPreviewQuad(mxA, myA, mzA, x1, y1, z1, x2, y2, z2, mxB, myB, mzB,
						muA, mvA, u1, v1, u2, v2, muB, mvB, nx, ny, nz, argb, emissive, true, false, cullFaceIndex));
					return;
				}
			}
		}

		out.add(buildPreviewQuad(x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
			u0, v0, u1, v1, u2, v2, u3, v3, nx, ny, nz, argb, emissive, doubleSided, applyAo, cullFaceIndex));
	}

	private static byte faceIndexForDirection(Direction dir) {
		if (dir == null) return (byte) -1;
		for (int i = 0; i < FACE_DIRS.length; i++) {
			if (FACE_DIRS[i] == dir) return (byte) i;
		}
		return (byte) -1;
	}

	@SuppressWarnings("removal")
	private static Mesh buildFabricModelMesh(BakedModel model, BlockState state, BlockPos worldPos, MinecraftClient client) {
		if (!(model instanceof FabricBakedModel fbm) || fbm.isVanillaAdapter() || client == null) {
			return null;
		}
		if (RendererAccess.INSTANCE == null || !RendererAccess.INSTANCE.hasRenderer()) {
			return null;
		}
		Renderer renderer = RendererAccess.INSTANCE.getRenderer();
		if (renderer == null) {
			return null;
		}
		MeshBuilder builder = renderer.meshBuilder();
		QuadEmitter rawEmitter = builder.getEmitter();
		Deque<RenderContext.QuadTransform> transforms = new ArrayDeque<>();
		QuadEmitter proxyEmitter = (QuadEmitter) java.lang.reflect.Proxy.newProxyInstance(
			QuadEmitter.class.getClassLoader(),
			new Class<?>[] { QuadEmitter.class },
			(proxy, method, args) -> {
				if ("emit".equals(method.getName()) && (args == null || args.length == 0)) {
					boolean accept = true;
					for (RenderContext.QuadTransform qt : transforms) {
						if (!qt.transform(rawEmitter)) {
							accept = false;
							break;
						}
					}
					if (accept) {
						rawEmitter.emit();
					}
					return proxy;
				}
				Object res = method.invoke(rawEmitter, args);
				return res == rawEmitter ? proxy : res;
			}
		);

		BlockPos queryPos = worldPos != null ? worldPos : BlockPos.ORIGIN;
		BlockRenderView view = new SingleBlockRenderView(queryPos, state);
		Supplier<Random> rngSupplier = () -> Random.create(42L);
		List<BakedModel> fallbackModels = new ArrayList<>();

		RenderContext ctx = new RenderContext() {
			@Override
			public QuadEmitter getEmitter() {
				return transforms.isEmpty() ? rawEmitter : proxyEmitter;
			}

			@Override
			public boolean hasTransform() {
				return !transforms.isEmpty();
			}

			@Override
			public void pushTransform(QuadTransform transform) {
				if (transform != null) {
					transforms.push(transform);
				}
			}

			@Override
			public void popTransform() {
				if (!transforms.isEmpty()) {
					transforms.pop();
				}
			}

			@Override
			public BakedModelConsumer bakedModelConsumer() {
				return new BakedModelConsumer() {
					@Override
					public void accept(BakedModel nested) {
						accept(nested, state);
					}

					@Override
					public void accept(BakedModel nested, BlockState nestedState) {
						if (nested instanceof FabricBakedModel nestedFbm && !nestedFbm.isVanillaAdapter()) {
							nestedFbm.emitBlockQuads(view, nestedState != null ? nestedState : state, queryPos, rngSupplier, thisContext());
						} else if (nested != null) {
							emitVanillaModelToEmitter(nested, nestedState != null ? nestedState : state, rngSupplier.get(), getEmitter());
						}
					}
				};
			}

			@Override
			public Consumer<BakedModel> fallbackConsumer() {
				return fallbackModels::add;
			}

			private RenderContext thisContext() {
				return this;
			}
		};

		fbm.emitBlockQuads(view, state, queryPos, rngSupplier, ctx);
		for (BakedModel fb : fallbackModels) {
			if (fb != null) {
				emitVanillaModelToEmitter(fb, state, rngSupplier.get(), ctx.getEmitter());
			}
		}
		return builder.build();
	}

	private static void emitVanillaModelToEmitter(BakedModel model, BlockState state, Random rng, QuadEmitter emitter) {
		for (Direction d : FACE_DIRS) {
			List<BakedQuad> qs = model.getQuads(state, d, rng);
			if (qs != null) {
				for (BakedQuad q : qs) {
					if (q != null) {
						emitter.fromVanilla(q, null, d);
						emitter.emit();
					}
				}
			}
		}
		List<BakedQuad> unculled = model.getQuads(state, null, rng);
		if (unculled != null) {
			for (BakedQuad q : unculled) {
				if (q != null) {
					emitter.fromVanilla(q, null, null);
					emitter.emit();
				}
			}
		}
	}

	private static void appendFabricModelQuads(
		List<PreviewQuad> out,
		BakedModel model,
		FabricBakedModel fbm,
		BlockState state,
		MinecraftClient client,
		BlockPos worldPos,
		boolean useNeutralBiome,
		int alpha,
		boolean emissive,
		boolean doubleSidedHint,
		int x, int y, int z,
		OccluderLookup occluder
	) {
		try {
			Mesh mesh = buildFabricModelMesh(model, state, worldPos, client);
			if (mesh == null) {
				return;
			}
			SpriteAtlasTexture atlas = client.getBakedModelManager() != null
				? client.getBakedModelManager().getAtlas(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE)
				: null;
			SpriteFinder finder = atlas != null ? SpriteFinder.get(atlas) : null;

			mesh.forEach(qv -> {
				Sprite sp = finder != null ? finder.find(qv) : null;
				if (!isValidBlockAtlasSprite(sp)) {
					return;
				}
				Direction cullDir = qv.cullFace();
				byte fIdx = faceIndexForDirection(cullDir);
				byte previewCullIdx = -1;
				if (fIdx >= 0 && occluder != null) {
					int[] norm = NORMALS[fIdx];
					boolean neighborOccludes = occluder.isOccluder(x + norm[0], y + norm[1], z + norm[2]);
					if (neighborOccludes && fIdx != 0) {
						return;
					}
					if (neighborOccludes && fIdx == 0) {
						previewCullIdx = 0;
					}
				}
				RenderMaterial mat = qv.material();
				boolean qEmissive = emissive || (mat != null && mat.emissive());
				int qAlpha = (mat != null && mat.blendMode() == BlendMode.TRANSLUCENT) ? Math.min(alpha, 0xCC) : alpha;
				boolean disableColorIdx = mat != null && mat.disableColorIndex();
				boolean disableDiffuse = mat != null && mat.disableDiffuse();
				int rawVtxColor = qv.color(0);
				int vtxRgb = rawVtxColor != 0 ? (rawVtxColor & 0xFFFFFF) : 0xFFFFFF;
				int colorIdx = (!disableColorIdx && qv.colorIndex() >= 0) ? qv.colorIndex() : -1;
				int argb = resolveQuadTintArgb(state, client, worldPos, useNeutralBiome, vtxRgb, colorIdx, qAlpha);

				appendQuadGeometry(
					out,
					qv.x(0) - 0.5F, qv.y(0) - 0.5F, qv.z(0) - 0.5F,
					qv.x(1) - 0.5F, qv.y(1) - 0.5F, qv.z(1) - 0.5F,
					qv.x(2) - 0.5F, qv.y(2) - 0.5F, qv.z(2) - 0.5F,
					qv.x(3) - 0.5F, qv.y(3) - 0.5F, qv.z(3) - 0.5F,
					qv.u(0), qv.v(0), qv.u(1), qv.v(1), qv.u(2), qv.v(2), qv.u(3), qv.v(3),
					argb, qEmissive, doubleSidedHint || disableDiffuse, !qEmissive && !disableDiffuse && !doubleSidedHint, previewCullIdx
				);
			});
		} catch (Throwable ignored) {}
	}

	private record SingleBlockRenderView(BlockPos targetPos, BlockState targetState) implements BlockRenderView {
		@Override
		public float getBrightness(Direction direction, boolean shaded) {
			return 1.0F;
		}

		@Override
		public LightingProvider getLightingProvider() {
			return null;
		}

		@Override
		public int getColor(BlockPos pos, ColorResolver colorResolver) {
			return -1;
		}

		@Override
		public BlockEntity getBlockEntity(BlockPos pos) {
			return null;
		}

		@Override
		public BlockState getBlockState(BlockPos pos) {
			return this.targetPos.equals(pos) ? this.targetState : Blocks.AIR.getDefaultState();
		}

		@Override
		public FluidState getFluidState(BlockPos pos) {
			return this.targetPos.equals(pos) ? this.targetState.getFluidState() : Fluids.EMPTY.getDefaultState();
		}

		@Override
		public int getHeight() {
			return 384;
		}

		@Override
		public int getBottomY() {
			return -64;
		}
	}

	private static PreviewQuad buildPreviewQuad(
		float x0, float y0, float z0,
		float x1, float y1, float z1,
		float x2, float y2, float z2,
		float x3, float y3, float z3,
		float u0, float v0, float u1, float v1,
		float u2, float v2, float u3, float v3,
		float nx, float ny, float nz,
		int argb, boolean emissive, boolean doubleSided, boolean applyAo, byte cullFaceIndex
	) {
		float cx = (x0 + x1 + x2 + x3) * 0.25F + nx * 0.008F;
		float cy = (y0 + y1 + y2 + y3) * 0.25F + ny * 0.008F;
		float cz = (z0 + z1 + z2 + z3) * 0.25F + nz * 0.008F;
		return new PreviewQuad(
			x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
			u0, v0, u1, v1, u2, v2, u3, v3,
			nx, ny, nz, cx, cy, cz, argb, emissive, doubleSided, applyAo, cullFaceIndex
		);
	}

	/**
	 * Resolves scaled sub-box silhouettes for built-in {@code BlockEntityRenderer} blocks
	 * (chests, beds, signs, banners, skulls, bells, pots, conduits), fluids, and headless fallback tests
	 * when {@link BakedModel#getQuads} is empty.
	 */
	public static List<SubBox> resolveBuiltinOrFallbackSubBoxes(BlockState state) {
		if (state == null || state.isAir()) return List.of();
		Block b = state.getBlock();
		Direction facing = state.contains(Properties.HORIZONTAL_FACING) ? state.get(Properties.HORIZONTAL_FACING) : Direction.NORTH;
		if (b instanceof AbstractChestBlock<?>) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.CHEST, facing, false, false, false, false);
		}
		if (b instanceof BedBlock) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.BED, facing, false, false, false, false);
		}
		if (b instanceof WallBannerBlock) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.WALL_BANNER, facing, false, false, false, false);
		}
		if (b instanceof WallSignBlock) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.WALL_SIGN, facing, false, false, false, false);
		}
		if (b instanceof WallHangingSignBlock || b instanceof net.minecraft.block.HangingSignBlock) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.HANGING_SIGN, facing, false, false, false, false);
		}
		if (b instanceof AbstractBannerBlock) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.STANDING_BANNER, facing, false, false, false, false);
		}
		if (b instanceof SignBlock) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.STANDING_SIGN, facing, false, false, false, false);
		}
		if (b instanceof WallSkullBlock) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.WALL_SKULL, facing, false, false, false, false);
		}
		if (b instanceof AbstractSkullBlock) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.STANDING_SKULL, facing, false, false, false, false);
		}
		if (b instanceof BellBlock) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.BELL, facing, false, false, false, false);
		}
		if (b instanceof DecoratedPotBlock) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.DECORATED_POT, facing, false, false, false, false);
		}
		if (b instanceof ConduitBlock) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.CONDUIT, facing, false, false, false, false);
		}
		if (b instanceof ShulkerBoxBlock) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.SHULKER_BOX, facing, false, false, false, false);
		}
		if (b instanceof FluidBlock) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.FLUID, facing, false, false, false, false);
		}
		if (b instanceof WallTorchBlock) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.WALL_TORCH, facing, false, false, false, false);
		}
		if (b instanceof TorchBlock) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.TORCH, facing, false, false, false, false);
		}
		if (b instanceof FenceBlock) {
			boolean n = state.contains(Properties.NORTH) && Boolean.TRUE.equals(state.get(Properties.NORTH));
			boolean s = state.contains(Properties.SOUTH) && Boolean.TRUE.equals(state.get(Properties.SOUTH));
			boolean e = state.contains(Properties.EAST) && Boolean.TRUE.equals(state.get(Properties.EAST));
			boolean w = state.contains(Properties.WEST) && Boolean.TRUE.equals(state.get(Properties.WEST));
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.FENCE, facing, n, s, e, w);
		}
		if (b instanceof CarpetBlock) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.CARPET, facing, false, false, false, false);
		}
		if (b instanceof PressurePlateBlock || b instanceof WeightedPressurePlateBlock) {
			return resolveBuiltinFallbackBoxes(NonFullFallbackKind.PRESSURE_PLATE, facing, false, false, false, false);
		}
		if (b instanceof SnowBlock && state.contains(Properties.LAYERS)) {
			float h = Math.max(1, state.get(Properties.LAYERS)) * 0.125F;
			return List.of(new SubBox(-0.5F, -0.5F, -0.5F, 0.5F, -0.5F + h, 0.5F, 0));
		}
		try {
			VoxelShape shape = state.getOutlineShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN);
			if (shape != null && !shape.isEmpty() && !Block.isShapeFullCube(shape)) {
				List<net.minecraft.util.math.Box> boxes = shape.getBoundingBoxes();
				if (boxes != null && !boxes.isEmpty()) {
					List<SubBox> out = new ArrayList<>(Math.min(8, boxes.size()));
					int limit = Math.min(8, boxes.size());
					for (int i = 0; i < limit; i++) {
						net.minecraft.util.math.Box box = boxes.get(i);
						out.add(new SubBox(
							(float) box.minX - 0.5F, (float) box.minY - 0.5F, (float) box.minZ - 0.5F,
							(float) box.maxX - 0.5F, (float) box.maxY - 0.5F, (float) box.maxZ - 0.5F,
							0
						));
					}
					return out;
				}
			}
		} catch (Throwable ignored) {}
		return List.of(new SubBox(-0.5F, -0.5F, -0.5F, 0.5F, 0.5F, 0.5F, 0));
	}

	/**
	 * Pure descriptor overload resolving scaled fallback sub-box silhouettes so headless JUnit tests
	 * can verify geometry without initializing Minecraft's global block registry.
	 */
	public static List<SubBox> resolveBuiltinFallbackBoxes(
		NonFullFallbackKind kind,
		Direction facing,
		boolean north,
		boolean south,
		boolean east,
		boolean west
	) {
		if (kind == null) return List.of();
		Direction dir = facing != null ? facing : Direction.NORTH;
		return switch (kind) {
			case CHEST -> List.of(new SubBox(-0.4375F, -0.5F, -0.4375F, 0.4375F, 0.375F, 0.4375F, 0));
			case BED -> List.of(
				new SubBox(-0.5F, -0.3125F, -0.5F, 0.5F, 0.0625F, 0.5F, 0),
				new SubBox(-0.5F, -0.5F, -0.5F, -0.3125F, -0.3125F, -0.3125F, 1 << 0),
				new SubBox(0.3125F, -0.5F, -0.5F, 0.5F, -0.3125F, -0.3125F, 1 << 0),
				new SubBox(-0.5F, -0.5F, 0.3125F, -0.3125F, -0.3125F, 0.5F, 1 << 0),
				new SubBox(0.3125F, -0.5F, 0.3125F, 0.5F, -0.3125F, 0.5F, 1 << 0)
			);
			case WALL_SIGN, WALL_BANNER -> {
				float y0 = (kind == NonFullFallbackKind.WALL_BANNER) ? -0.45F : -0.22F;
				float y1 = (kind == NonFullFallbackKind.WALL_BANNER) ? 0.45F : 0.28F;
				float x0 = -0.4375F, x1 = 0.4375F, z0 = -0.4375F, z1 = 0.4375F;
				switch (dir) {
					case SOUTH -> { z0 = -0.5F; z1 = -0.375F; }
					case NORTH -> { z0 = 0.375F; z1 = 0.5F; }
					case EAST -> { x0 = -0.5F; x1 = -0.375F; }
					case WEST -> { x0 = 0.375F; x1 = 0.5F; }
					default -> {}
				}
				yield List.of(new SubBox(x0, y0, z0, x1, y1, z1, 0));
			}
			case HANGING_SIGN -> List.of(
				new SubBox(-0.375F, -0.375F, -0.0625F, 0.375F, 0.1875F, 0.0625F, 0),
				new SubBox(-0.4375F, 0.375F, -0.0625F, 0.4375F, 0.5F, 0.0625F, 0)
			);
			case STANDING_SIGN, STANDING_BANNER -> {
				float boardY0 = (kind == NonFullFallbackKind.STANDING_BANNER) ? -0.15F : 0.0625F;
				yield List.of(
					new SubBox(-0.0625F, -0.5F, -0.0625F, 0.0625F, boardY0, 0.0625F, 0),
					new SubBox(-0.4375F, boardY0, -0.0625F, 0.4375F, 0.5F, 0.0625F, 0)
				);
			}
			case WALL_SKULL -> {
				float x0 = -0.25F, x1 = 0.25F, z0 = -0.25F, z1 = 0.25F;
				switch (dir) {
					case SOUTH -> { z0 = -0.5F; z1 = 0.0F; }
					case NORTH -> { z0 = 0.0F; z1 = 0.5F; }
					case EAST -> { x0 = -0.5F; x1 = 0.0F; }
					case WEST -> { x0 = 0.0F; x1 = 0.5F; }
					default -> {}
				}
				yield List.of(new SubBox(x0, -0.25F, z0, x1, 0.25F, z1, 0));
			}
			case STANDING_SKULL -> List.of(new SubBox(-0.25F, -0.5F, -0.25F, 0.25F, 0.0F, 0.25F, 0));
			case BELL -> List.of(
				new SubBox(-0.25F, -0.25F, -0.25F, 0.25F, 0.3125F, 0.25F, 0),
				new SubBox(-0.375F, 0.3125F, -0.09375F, 0.375F, 0.4375F, 0.09375F, 0)
			);
			case DECORATED_POT -> List.of(
				new SubBox(-0.4375F, -0.5F, -0.4375F, 0.4375F, 0.375F, 0.4375F, 0),
				new SubBox(-0.25F, 0.375F, -0.25F, 0.25F, 0.5F, 0.25F, 0)
			);
			case CONDUIT -> List.of(new SubBox(-0.1875F, -0.1875F, -0.1875F, 0.1875F, 0.1875F, 0.1875F, 0));
			case SHULKER_BOX -> List.of(new SubBox(-0.49F, -0.5F, -0.49F, 0.49F, 0.49F, 0.49F, 0));
			case FLUID -> List.of(new SubBox(-0.5F, -0.5F, -0.5F, 0.5F, 0.375F, 0.5F, 0));
			case TORCH -> List.of(new SubBox(-0.0625F, -0.5F, -0.0625F, 0.0625F, 0.125F, 0.0625F, 0));
			case WALL_TORCH -> {
				float x0 = -0.0625F, x1 = 0.0625F, z0 = -0.0625F, z1 = 0.0625F;
				switch (dir) {
					case EAST -> { x0 = -0.4375F; x1 = -0.1875F; }
					case WEST -> { x0 = 0.1875F; x1 = 0.4375F; }
					case SOUTH -> { z0 = -0.4375F; z1 = -0.1875F; }
					case NORTH -> { z0 = 0.1875F; z1 = 0.4375F; }
					default -> {}
				}
				yield List.of(new SubBox(x0, -0.3125F, z0, x1, 0.3125F, z1, 0));
			}
			case FENCE -> {
				List<SubBox> fence = new ArrayList<>(9);
				fence.add(new SubBox(-0.125F, -0.5F, -0.125F, 0.125F, 0.5F, 0.125F, 0));
				if (north) {
					fence.add(new SubBox(-0.0625F, -0.125F, -0.5F, 0.0625F, 0.0625F, -0.125F, 0));
					fence.add(new SubBox(-0.0625F, 0.25F, -0.5F, 0.0625F, 0.4375F, -0.125F, 0));
				}
				if (south) {
					fence.add(new SubBox(-0.0625F, -0.125F, 0.125F, 0.0625F, 0.0625F, 0.5F, 0));
					fence.add(new SubBox(-0.0625F, 0.25F, 0.125F, 0.0625F, 0.4375F, 0.5F, 0));
				}
				if (west) {
					fence.add(new SubBox(-0.5F, -0.125F, -0.0625F, -0.125F, 0.0625F, 0.0625F, 0));
					fence.add(new SubBox(-0.5F, 0.25F, -0.0625F, -0.125F, 0.4375F, 0.0625F, 0));
				}
				if (east) {
					fence.add(new SubBox(0.125F, -0.125F, -0.0625F, 0.5F, 0.0625F, 0.0625F, 0));
					fence.add(new SubBox(0.125F, 0.25F, -0.0625F, 0.5F, 0.4375F, 0.0625F, 0));
				}
				yield fence;
			}
			case CARPET -> List.of(new SubBox(-0.5F, -0.5F, -0.5F, 0.5F, -0.4375F, 0.5F, 0));
			case PRESSURE_PLATE -> List.of(new SubBox(-0.4375F, -0.5F, -0.4375F, 0.4375F, -0.4375F, 0.4375F, 0));
		};
	}

	private static List<PreviewQuad> buildFallbackSubBoxQuads(
		BlockState state,
		BlockPos worldPos,
		boolean useNeutralBiome,
		boolean emissive,
		int alpha,
		boolean doubleSided,
		float[] whiteUv,
		FaceColorFallback fallbackColorFn
	) {
		List<SubBox> boxes = resolveBuiltinOrFallbackSubBoxes(state);
		if (boxes.isEmpty()) return List.of();
		List<PreviewQuad> out = new ArrayList<>(boxes.size() * 6);
		FaceVisual[] visuals = new FaceVisual[6];
		for (int f = 0; f < 6; f++) {
			int fbCol = fallbackColorFn != null ? fallbackColorFn.getColor(state, f) : resolveBuiltinFallbackColor(state, f);
			visuals[f] = resolveFaceVisual(state, f, worldPos, useNeutralBiome, fbCol);
		}
		boolean isChest = state.getBlock() instanceof AbstractChestBlock<?>;
		boolean isEnderChest = state.isOf(Blocks.ENDER_CHEST);
		boolean isBed = state.getBlock() instanceof BedBlock;
		boolean isHeadBed = isBed && state.contains(Properties.BED_PART) && state.get(Properties.BED_PART) == BedPart.HEAD;

		for (int boxIdx = 0; boxIdx < boxes.size(); boxIdx++) {
			SubBox box = boxes.get(boxIdx);
			for (int f = 0; f < 6; f++) {
				if ((box.hiddenFaceMask() & (1 << f)) != 0) continue;
				FaceVisual fv = visuals[f];
				float[] uvs;
				int tint;
				if (isChest) {
					tint = isEnderChest ? (f == 0 ? 0xFF1F4B4D : 0xFF173438) : (f == 0 ? 0xFFC59148 : 0xFFB07E3A);
					uvs = whiteUv != null
						? new float[] { whiteUv[0], whiteUv[1], whiteUv[0], whiteUv[1], whiteUv[0], whiteUv[1], whiteUv[0], whiteUv[1] }
						: new float[] { 0, 0, 0, 0, 0, 0, 0, 0 };
				} else if (isBed && boxIdx == 0 && f == 0 && isHeadBed) {
					// Crisp white pillow accent on head top of beds
					tint = 0xFFF2F2F2;
					uvs = whiteUv != null
						? new float[] { whiteUv[0], whiteUv[1], whiteUv[0], whiteUv[1], whiteUv[0], whiteUv[1], whiteUv[0], whiteUv[1] }
						: new float[] { 0, 0, 0, 0, 0, 0, 0, 0 };
				} else {
					if (fv.hasSprite()) {
						uvs = mapSubBoxUvs(f, fv.u0(), fv.v0(), fv.u1(), fv.v1(), box.x0(), box.y0(), box.z0(), box.x1(), box.y1(), box.z1());
						tint = (alpha << 24) | (fv.tintArgb() & 0xFFFFFF);
					} else {
						uvs = whiteUv != null
							? new float[] { whiteUv[0], whiteUv[1], whiteUv[0], whiteUv[1], whiteUv[0], whiteUv[1], whiteUv[0], whiteUv[1] }
							: new float[] { 0, 0, 0, 0, 0, 0, 0, 0 };
						tint = fv.tintArgb();
					}
				}
				float[][] c = getSubBoxFaceCorners(f, box.x0(), box.y0(), box.z0(), box.x1(), box.y1(), box.z1());
				int[] norm = NORMALS[f];
				out.add(buildPreviewQuad(
					c[0][0], c[0][1], c[0][2],
					c[1][0], c[1][1], c[1][2],
					c[2][0], c[2][1], c[2][2],
					c[3][0], c[3][1], c[3][2],
					uvs[0], uvs[1], uvs[2], uvs[3], uvs[4], uvs[5], uvs[6], uvs[7],
					norm[0], norm[1], norm[2],
					tint, emissive, doubleSided, !emissive, (byte) -1
				));
			}
		}
		return out;
	}

	private static int resolveBuiltinFallbackColor(BlockState state, int face) {
		Block b = state.getBlock();
		if (b instanceof BedBlock bed) {
			return 0xFF000000 | (bed.getColor().getMapColor().color & 0xFFFFFF);
		}
		if (b instanceof AbstractBannerBlock banner) {
			return 0xFF000000 | (banner.getColor().getMapColor().color & 0xFFFFFF);
		}
		if (b instanceof BellBlock) {
			return face == 0 ? 0xFF9C7B32 : 0xFFE8B931;
		}
		if (b instanceof DecoratedPotBlock) {
			return 0xFF9C533B;
		}
		if (b instanceof ConduitBlock) {
			return 0xFF56C2C4;
		}
		try {
			int rgb = b.getDefaultMapColor().color & 0xFFFFFF;
			if (rgb != 0) return 0xFF000000 | rgb;
		} catch (Throwable ignored) {}
		return 0xFF9E9E9E;
	}

	/**
	 * Resolves the Minecraft block-atlas sprite UVs and biome/translucent tint for a block face,
	 * safely falling back in headless test environments.
	 */
	public static FaceVisual resolveFaceVisual(BlockState state, int face, BlockPos worldPos, int fallbackColor) {
		return resolveFaceVisual(state, face, worldPos, false, fallbackColor);
	}

	/**
	 * Resolves the Minecraft block-atlas sprite UVs and biome/translucent tint for a block face,
	 * including Fabric Rendering API ({@link FabricBakedModel}) face quads and particle-sprite fallbacks,
	 * optionally using neutral temperate Overworld biome colors ({@code useNeutralBiome = true}) for
	 * blueprint previews regardless of the player's current dimension.
	 */
	public static FaceVisual resolveFaceVisual(BlockState state, int face, BlockPos worldPos, boolean useNeutralBiome, int fallbackColor) {
		boolean emissive = isEmissiveBlock(state);
		if (state == null) {
			return new FaceVisual(0, 0, 0, 0, fallbackColor, emissive, false);
		}
		try {
			MinecraftClient client = MinecraftClient.getInstance();
			if (client != null && client.getBlockRenderManager() != null) {
				BlockRenderManager brm = client.getBlockRenderManager();
				BakedModel model = brm.getModel(state);
				if (model != null) {
					Direction dir = FACE_DIRS[MathHelper.clamp(face, 0, FACE_DIRS.length - 1)];
					SampledModelFace sampled = sampleModelFace(model, state, dir, worldPos, client);
					if (sampled != null && isValidBlockAtlasSprite(sampled.sprite())) {
						int tintArgb = resolveQuadTintArgb(
							state, client, worldPos, useNeutralBiome, sampled.vertexRgb(), sampled.colorIndex(),
							resolveFaceAlpha(state, sampled.translucentBlend())
						);
						Sprite sp = sampled.sprite();
						return new FaceVisual(
							sp.getMinU(),
							sp.getMinV(),
							sp.getMaxU(),
							sp.getMaxV(),
							tintArgb,
							emissive || sampled.emissive(),
							true
						);
					}
				}
			}
		} catch (Throwable ignored) {}
		return new FaceVisual(0, 0, 0, 0, fallbackColor, emissive, false);
	}

	private static int resolveFaceAlpha(BlockState state, boolean materialTranslucent) {
		if (state.isOf(Blocks.WATER)) {
			return 0xB8;
		}
		if (materialTranslucent || isTranslucentMaterial(state)) {
			return 0xCC;
		}
		return 0xFF;
	}

	public record SampledModelFace(Sprite sprite, int vertexRgb, int colorIndex, boolean emissive, boolean translucentBlend) {}

	/**
	 * Samples a face sprite and tint metadata from vanilla {@link BakedModel#getQuads}, Fabric Rendering API
	 * {@link FabricBakedModel#emitBlockQuads}, or {@link BakedModel#getParticleSprite()}.
	 */
	public static SampledModelFace sampleModelFace(
		BakedModel model,
		BlockState state,
		Direction dir,
		BlockPos worldPos,
		MinecraftClient client
	) {
		if (model == null || state == null) {
			return null;
		}
		Random rnd = Random.create(42L);
		List<BakedQuad> quads = model.getQuads(state, dir, rnd);
		if (quads.isEmpty()) {
			quads = model.getQuads(state, null, rnd);
		}
		if (!quads.isEmpty()) {
			BakedQuad quad = quads.get(0);
			Sprite sprite = quad != null ? quad.getSprite() : model.getParticleSprite();
			int cIdx = (quad != null && quad.hasColor()) ? quad.getColorIndex() : -1;
			return new SampledModelFace(sprite, 0xFFFFFF, cIdx, false, false);
		}
		if (model instanceof FabricBakedModel fbm && !fbm.isVanillaAdapter() && client != null) {
			Mesh mesh = buildFabricModelMesh(model, state, worldPos, client);
			if (mesh != null) {
				SpriteAtlasTexture atlas = client.getBakedModelManager() != null
					? client.getBakedModelManager().getAtlas(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE)
					: null;
				SpriteFinder finder = atlas != null ? SpriteFinder.get(atlas) : null;
				final SampledModelFace[] match = new SampledModelFace[2];
				mesh.forEach(qv -> {
					if (match[0] != null) return;
					Sprite sp = finder != null ? finder.find(qv) : null;
					if (!isValidBlockAtlasSprite(sp)) return;
					RenderMaterial mat = qv.material();
					boolean qEmissive = mat != null && mat.emissive();
					boolean qTrans = mat != null && mat.blendMode() == BlendMode.TRANSLUCENT;
					int cIdx = (mat != null && mat.disableColorIndex()) ? -1 : qv.colorIndex();
					int vRgb = qv.color(0) != 0 ? (qv.color(0) & 0xFFFFFF) : 0xFFFFFF;
					SampledModelFace candidate = new SampledModelFace(sp, vRgb, cIdx, qEmissive, qTrans);
					if (dir != null && (qv.cullFace() == dir || qv.lightFace() == dir)) {
						match[0] = candidate;
					} else if (match[1] == null) {
						match[1] = candidate;
					}
				});
				if (match[0] != null) return match[0];
				if (match[1] != null) return match[1];
			}
		}
		Sprite particle = model.getParticleSprite();
		if (particle != null) {
			return new SampledModelFace(particle, 0xFFFFFF, -1, false, false);
		}
		return null;
	}

	/**
	 * Resolves a neutral white texel UV on {@code BLOCK_ATLAS_TEXTURE} so any untextured fallback
	 * face can still render inside the exact same single depth-sorted textured draw call.
	 */
	public static float[] resolveFallbackWhiteUv() {
		try {
			MinecraftClient client = MinecraftClient.getInstance();
			if (client != null && client.getBlockRenderManager() != null) {
				BakedModel whiteModel = client.getBlockRenderManager().getModel(Blocks.WHITE_CONCRETE.getDefaultState());
				if (whiteModel != null && whiteModel.getParticleSprite() != null) {
					Sprite s = whiteModel.getParticleSprite();
					return new float[] { (s.getMinU() + s.getMaxU()) * 0.5F, (s.getMinV() + s.getMaxV()) * 0.5F };
				}
			}
		} catch (Throwable ignored) {}
		return null;
	}

	/**
	 * Maps a sub-box face's 4 corners into exact sprite UV coordinates `(u0,v0..u3,v3)`.
	 */
	public static float[] mapSubBoxUvs(
		int face,
		float u0, float v0, float u1, float v1,
		float x0, float y0, float z0,
		float x1, float y1, float z1
	) {
		float su0 = u0, sv0 = v0, su1 = u1, sv1 = v1;
		switch (face) {
			case 0 -> { // UP: X, Z
				su0 = lerp(u0, u1, x0 + 0.5F);
				su1 = lerp(u0, u1, x1 + 0.5F);
				sv0 = lerp(v0, v1, z0 + 0.5F);
				sv1 = lerp(v0, v1, z1 + 0.5F);
				return new float[] { su0, sv0, su0, sv1, su1, sv1, su1, sv0 };
			}
			case 1 -> { // DOWN: X, Z
				su0 = lerp(u0, u1, x0 + 0.5F);
				su1 = lerp(u0, u1, x1 + 0.5F);
				sv0 = lerp(v0, v1, 0.5F - z1);
				sv1 = lerp(v0, v1, 0.5F - z0);
				return new float[] { su0, sv0, su0, sv1, su1, sv1, su1, sv0 };
			}
			case 2 -> { // EAST (+X): (y0,z0), (y1,z0), (y1,z1), (y0,z1)
				float uMin = lerp(u0, u1, 0.5F - z1);
				float uMax = lerp(u0, u1, 0.5F - z0);
				float vTop = lerp(v0, v1, 0.5F - y1);
				float vBot = lerp(v0, v1, 0.5F - y0);
				return new float[] { uMax, vBot, uMax, vTop, uMin, vTop, uMin, vBot };
			}
			case 3 -> { // WEST (-X): (y0,z1), (y1,z1), (y1,z0), (y0,z0)
				float uMin = lerp(u0, u1, z0 + 0.5F);
				float uMax = lerp(u0, u1, z1 + 0.5F);
				float vTop = lerp(v0, v1, 0.5F - y1);
				float vBot = lerp(v0, v1, 0.5F - y0);
				return new float[] { uMax, vBot, uMax, vTop, uMin, vTop, uMin, vBot };
			}
			case 4 -> { // SOUTH (+Z): (x0,y0), (x1,y0), (x1,y1), (x0,y1)
				float uMin = lerp(u0, u1, x0 + 0.5F);
				float uMax = lerp(u0, u1, x1 + 0.5F);
				float vTop = lerp(v0, v1, 0.5F - y1);
				float vBot = lerp(v0, v1, 0.5F - y0);
				return new float[] { uMin, vBot, uMax, vBot, uMax, vTop, uMin, vTop };
			}
			default -> { // NORTH (-Z): (x1,y0), (x0,y0), (x0,y1), (x1,y1)
				float uMin = lerp(u0, u1, 0.5F - x1);
				float uMax = lerp(u0, u1, 0.5F - x0);
				float vTop = lerp(v0, v1, 0.5F - y1);
				float vBot = lerp(v0, v1, 0.5F - y0);
				return new float[] { uMin, vBot, uMax, vBot, uMax, vTop, uMin, vTop };
			}
		}
	}

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}

	public static int shadeColor(int argb, float factor) {
		int a = (argb >> 24) & 0xFF;
		if (a == 0) a = 0xFF;
		int r = MathHelper.clamp((int) (((argb >> 16) & 0xFF) * factor), 0, 255);
		int g = MathHelper.clamp((int) (((argb >> 8) & 0xFF) * factor), 0, 255);
		int b = MathHelper.clamp((int) ((argb & 0xFF) * factor), 0, 255);
		return (a << 24) | (r << 16) | (g << 8) | b;
	}

	/**
	 * Draws a sorted quad batch using Minecraft's {@code BLOCK_ATLAS_TEXTURE} in one single draw call.
	 */
	public static void drawTexturedBlockQuadBatch(
		Matrix4f matrix,
		int survivorCount,
		long[] sortBuffer,
		float[] projQuadX,
		float[] projQuadY,
		float[] projU,
		float[] projV,
		int[] projColorV0,
		int[] projColorV1,
		int[] projColorV2,
		int[] projColorV3
	) {
		if (survivorCount <= 0) return;
		RenderSystem.setShaderTexture(0, SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
		RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableCull();

		BufferBuilder buffer = Tessellator.getInstance().begin(
			VertexFormat.DrawMode.QUADS,
			VertexFormats.POSITION_TEXTURE_COLOR
		);
		for (int i = 0; i < survivorCount; i++) {
			int sIdx = (int) (sortBuffer[i] & 0xFFFFFFFFL);
			int bv = sIdx * 4;
			buffer.vertex(matrix, projQuadX[bv], projQuadY[bv], 0.0F)
				.texture(projU[bv], projV[bv])
				.color(projColorV0[sIdx]);
			buffer.vertex(matrix, projQuadX[bv + 1], projQuadY[bv + 1], 0.0F)
				.texture(projU[bv + 1], projV[bv + 1])
				.color(projColorV1[sIdx]);
			buffer.vertex(matrix, projQuadX[bv + 2], projQuadY[bv + 2], 0.0F)
				.texture(projU[bv + 2], projV[bv + 2])
				.color(projColorV2[sIdx]);
			buffer.vertex(matrix, projQuadX[bv + 3], projQuadY[bv + 3], 0.0F)
				.texture(projU[bv + 3], projV[bv + 3])
				.color(projColorV3[sIdx]);
		}
		BufferRenderer.drawWithGlobalProgram(buffer.end());
	}
}
