package com.example.client.gui;

import com.example.blueprint.BlockOrientationHelper;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FluidBlock;
import net.minecraft.block.StainedGlassPaneBlock;
import net.minecraft.block.TranslucentBlock;
import net.minecraft.block.enums.BlockHalf;
import net.minecraft.block.enums.SlabType;
import net.minecraft.block.enums.StairShape;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;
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

	public record SubBox(float x0, float y0, float z0, float x1, float y1, float z1, int hiddenFaceMask) {}

	public enum PreviewShapeKind { CUBE, SLAB_BOTTOM, SLAB_TOP, STAIR }

	public record FaceVisual(float u0, float v0, float u1, float v1, int tintArgb, boolean emissive, boolean hasSprite) {}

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
			return b instanceof TranslucentBlock
				|| b instanceof StainedGlassPaneBlock
				|| (b instanceof FluidBlock && !state.isOf(Blocks.LAVA))
				|| state.isOf(Blocks.WATER)
				|| state.isOf(Blocks.ICE)
				|| state.isOf(Blocks.FROSTED_ICE);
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
			String id = Registries.BLOCK.getId(state.getBlock()).getPath().toLowerCase(Locale.ROOT);
			if (id.contains("glass") || id.contains("pane") || id.contains("door")
				|| id.contains("fence") || id.contains("wall") || id.contains("water")
				|| id.contains("leaves") || id.contains("torch") || id.contains("lantern")
				|| id.contains("flower") || id.contains("carpet") || id.contains("rail")
				|| id.contains("ladder") || id.contains("banner") || id.contains("sign")) {
				return false;
			}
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
	 * Resolves the Minecraft block-atlas sprite UVs and biome/translucent tint for a block face,
	 * safely falling back in headless test environments.
	 */
	public static FaceVisual resolveFaceVisual(BlockState state, int face, BlockPos worldPos, int fallbackColor) {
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
					Random rnd = Random.create(42L);
					List<BakedQuad> quads = model.getQuads(state, dir, rnd);
					if (quads.isEmpty()) {
						quads = model.getQuads(state, null, rnd);
					}
					BakedQuad quad = !quads.isEmpty() ? quads.get(0) : null;
					Sprite sprite = quad != null ? quad.getSprite() : model.getParticleSprite();
					if (sprite != null
						&& SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE.equals(sprite.getAtlasId())
						&& sprite.getContents() != null
						&& !sprite.getContents().getId().getPath().contains("missing")) {

						int tintRgb = 0xFFFFFF;
						if (quad != null && quad.hasColor() && client.getBlockColors() != null) {
							try {
								int c = client.getBlockColors().getColor(state, client.world, worldPos, quad.getColorIndex());
								if (c != -1) tintRgb = c & 0xFFFFFF;
							} catch (Throwable ignored) {}
						} else if (state.isOf(Blocks.WATER) || (state.getBlock() instanceof FluidBlock && !state.isOf(Blocks.LAVA))) {
							try {
								if (client.world != null) {
									tintRgb = BiomeColors.getWaterColor(client.world, worldPos) & 0xFFFFFF;
								} else {
									tintRgb = 0x3F76E4;
								}
							} catch (Throwable ignored) {
								tintRgb = 0x3F76E4;
							}
						}

						int alpha = 0xFF;
						if (state.isOf(Blocks.WATER)) {
							alpha = 0xB8;
						} else if (isTranslucentMaterial(state)) {
							alpha = 0xCC;
						}

						return new FaceVisual(
							sprite.getMinU(),
							sprite.getMinV(),
							sprite.getMaxU(),
							sprite.getMaxV(),
							(alpha << 24) | tintRgb,
							emissive,
							true
						);
					}
				}
			}
		} catch (Throwable ignored) {}
		return new FaceVisual(0, 0, 0, 0, fallbackColor, emissive, false);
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
