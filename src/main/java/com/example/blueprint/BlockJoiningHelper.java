package com.example.blueprint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.block.AbstractBannerBlock;
import net.minecraft.block.AbstractFireBlock;
import net.minecraft.block.AbstractPlantStemBlock;
import net.minecraft.block.AbstractPressurePlateBlock;
import net.minecraft.block.AbstractRailBlock;
import net.minecraft.block.AbstractRedstoneGateBlock;
import net.minecraft.block.AbstractSignBlock;
import net.minecraft.block.AbstractSkullBlock;
import net.minecraft.block.AbstractTorchBlock;
import net.minecraft.block.AmethystClusterBlock;
import net.minecraft.block.AttachedStemBlock;
import net.minecraft.block.BambooBlock;
import net.minecraft.block.BambooShootBlock;
import net.minecraft.block.BedBlock;
import net.minecraft.block.BellBlock;
import net.minecraft.block.BigDripleafBlock;
import net.minecraft.block.BigDripleafStemBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ButtonBlock;
import net.minecraft.block.CactusBlock;
import net.minecraft.block.CakeBlock;
import net.minecraft.block.CampfireBlock;
import net.minecraft.block.CandleBlock;
import net.minecraft.block.CandleCakeBlock;
import net.minecraft.block.CarpetBlock;
import net.minecraft.block.CaveVines;
import net.minecraft.block.CaveVinesHeadBlock;
import net.minecraft.block.ChorusFlowerBlock;
import net.minecraft.block.ChorusPlantBlock;
import net.minecraft.block.CocoaBlock;
import net.minecraft.block.CoralParentBlock;
import net.minecraft.block.CoralWallFanBlock;
import net.minecraft.block.CropBlock;
import net.minecraft.block.DeadCoralWallFanBlock;
import net.minecraft.block.DirtPathBlock;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FallingBlock;
import net.minecraft.block.FarmlandBlock;
import net.minecraft.block.FlowerPotBlock;
import net.minecraft.block.FlowerbedBlock;
import net.minecraft.block.FrogspawnBlock;
import net.minecraft.block.GrindstoneBlock;
import net.minecraft.block.HangingRootsBlock;
import net.minecraft.block.HangingSignBlock;
import net.minecraft.block.KelpBlock;
import net.minecraft.block.LadderBlock;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.LeverBlock;
import net.minecraft.block.LilyPadBlock;
import net.minecraft.block.MultifaceGrowthBlock;
import net.minecraft.block.NyliumBlock;
import net.minecraft.block.PlantBlock;
import net.minecraft.block.PointedDripstoneBlock;
import net.minecraft.block.PropaguleBlock;
import net.minecraft.block.RailPlacementHelper;
import net.minecraft.block.RedstoneWireBlock;
import net.minecraft.block.ScaffoldingBlock;
import net.minecraft.block.SeaPickleBlock;
import net.minecraft.block.SeagrassBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.SnowBlock;
import net.minecraft.block.SnowyBlock;
import net.minecraft.block.SporeBlossomBlock;
import net.minecraft.block.StemBlock;
import net.minecraft.block.SugarCaneBlock;
import net.minecraft.block.TallPlantBlock;
import net.minecraft.block.TallSeagrassBlock;
import net.minecraft.block.TripwireBlock;
import net.minecraft.block.TripwireHookBlock;
import net.minecraft.block.TurtleEggBlock;
import net.minecraft.block.TwistingVinesBlock;
import net.minecraft.block.VineBlock;
import net.minecraft.block.WallBannerBlock;
import net.minecraft.block.WallHangingSignBlock;
import net.minecraft.block.WallMountedBlock;
import net.minecraft.block.WallRedstoneTorchBlock;
import net.minecraft.block.WallSignBlock;
import net.minecraft.block.WallSkullBlock;
import net.minecraft.block.WallTorchBlock;
import net.minecraft.block.WeepingVinesBlock;
import net.minecraft.block.enums.Attachment;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.BlockFace;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.block.enums.SlabType;
import net.minecraft.fluid.Fluids;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

/**
 * Shared rules for stacking, merging, attaching, striding, underfilling, and connecting blocks across
 * Area Mode selection, Blueprint sizing/material counting, Holograms, and {@code MinionBuildGoal} placement.
 */
public final class BlockJoiningHelper {

	private BlockJoiningHelper() {
	}

	/**
	 * Pure math helper for additive capped stacking (slabs, snow layers, candles, pickles, eggs, petals).
	 */
	public static int computeStackedCount(int existingCount, int addCount, int maxCount) {
		int safeMax = Math.max(1, maxCount);
		int safeExisting = Math.max(0, existingCount);
		int safeAdd = Math.max(1, addCount);
		return Math.min(safeMax, safeExisting + safeAdd);
	}

	/**
	 * Pure math helper computing how many additional items are needed to reach {@code targetCount}.
	 */
	public static int computeAdditionalCount(int existingCount, int targetCount) {
		return Math.max(0, targetCount - Math.max(0, existingCount));
	}

	/**
	 * Pure decision helper for multi-layer Area Fill slab merging.
	 * Returns {@code SlabType.DOUBLE} on interior layers when stacking vertical slabs so no air gap remains.
	 */
	public static SlabType computeAreaLayerSlabType(boolean isBottomBase, boolean isTopBase, boolean isBottomLayer, boolean isTopLayer, int sizeY) {
		if (sizeY >= 2) {
			if (isBottomBase && !isTopLayer) {
				return SlabType.DOUBLE;
			}
			if (isTopBase && !isBottomLayer) {
				return SlabType.DOUBLE;
			}
		}
		return isTopBase ? SlabType.TOP : SlabType.BOTTOM;
	}

	/**
	 * Pure decision helper for multi-layer Area Fill snow stacking.
	 */
	public static int computeAreaLayerSnowLayers(int baseLayers, boolean isTopLayer, int sizeY) {
		if (sizeY >= 2 && !isTopLayer) {
			return 8;
		}
		return Math.max(1, Math.min(8, baseLayers));
	}

	/**
	 * Pure click-snapping decision helper for half-slabs clicked on their open inner face.
	 */
	public static boolean shouldSnapSlabClick(SlabType existingType, Direction clickedFace) {
		if (existingType == null || clickedFace == null) {
			return false;
		}
		return (existingType == SlabType.BOTTOM && clickedFace == Direction.UP)
			|| (existingType == SlabType.TOP && clickedFace == Direction.DOWN);
	}

	/**
	 * Pure half-slot merge rule:
	 * - Same half (`BOTTOM` onto `BOTTOM` or `TOP` onto `TOP`) returns {@code false} so it replaces in-place.
	 * - Opposite halves (`BOTTOM` + `TOP` / `TOP` + `BOTTOM`) or upgrading to {@code DOUBLE} returns {@code true}.
	 */
	public static boolean canMergeHalfSlabs(SlabType existingType, SlabType targetType) {
		if (existingType == null || targetType == null || existingType == SlabType.DOUBLE) {
			return false;
		}
		if (targetType == SlabType.DOUBLE) {
			return true;
		}
		return existingType != targetType;
	}

	/**
	 * Pure striding helper for 2-block-long horizontal beds so adjacent area cells do not overlap head/foot halves.
	 */
	public static boolean shouldIncludeStridedBedCell(int relX, int relZ, Direction facing) {
		if (facing == Direction.EAST || facing == Direction.WEST) {
			return (relX & 1) == 0;
		}
		return (relZ & 1) == 0;
	}

	/**
	 * Pure horizontal checkerboard helper for {@link CactusBlock} so adjacent cacti never break each other.
	 */
	public static boolean shouldIncludeCactusCell(int relX, int relZ, int sizeX, int sizeZ) {
		if (sizeX > 1 || sizeZ > 1) {
			return ((relX + relZ) & 1) == 0;
		}
		return true;
	}

	/**
	 * Pure fallback layer rule for non-stackable surface attachments when world context is absent.
	 */
	public static boolean shouldIncludeSurfaceOnlyLayer(boolean isBottomLayer, boolean isTopLayer, boolean isCeilingOnly) {
		return isCeilingOnly ? isTopLayer : isBottomLayer;
	}

	/**
	 * Returns true if {@code state} is a single (non-double) {@link SlabBlock}.
	 */
	public static boolean isHalfSlab(BlockState state) {
		return state != null
			&& state.getBlock() instanceof SlabBlock
			&& state.contains(SlabBlock.TYPE)
			&& state.get(SlabBlock.TYPE) != SlabType.DOUBLE;
	}

	/**
	 * Returns true if two states represent same-block slabs where {@code existingWorldState} should merge
	 * with {@code targetState} into {@link SlabType#DOUBLE} rather than replacing the same half.
	 */
	public static boolean canMergeHalfSlabs(BlockState existingWorldState, BlockState targetState) {
		if (!isHalfSlab(existingWorldState)
			|| targetState == null
			|| existingWorldState.getBlock() != targetState.getBlock()
			|| !targetState.contains(SlabBlock.TYPE)) {
			return false;
		}
		return canMergeHalfSlabs(existingWorldState.get(SlabBlock.TYPE), targetState.get(SlabBlock.TYPE));
	}

	/**
	 * Returns the integer count property for same-cell stackable blocks, or {@code null} if not stackable.
	 */
	public static IntProperty getStackCountProperty(Block block) {
		if (block instanceof SnowBlock) {
			return SnowBlock.LAYERS;
		}
		if (block instanceof CandleBlock) {
			return CandleBlock.CANDLES;
		}
		if (block instanceof SeaPickleBlock) {
			return SeaPickleBlock.PICKLES;
		}
		if (block instanceof TurtleEggBlock) {
			return TurtleEggBlock.EGGS;
		}
		if (block instanceof FlowerbedBlock) {
			return FlowerbedBlock.FLOWER_AMOUNT;
		}
		return null;
	}

	/**
	 * Returns the maximum stack count per block cell for {@code block}.
	 */
	public static int getMaxStackCount(Block block) {
		if (block instanceof SlabBlock) {
			return 2;
		}
		if (block instanceof SnowBlock) {
			return SnowBlock.MAX_LAYERS;
		}
		if (block instanceof SeaPickleBlock) {
			return SeaPickleBlock.MAX_PICKLES;
		}
		if (block instanceof CandleBlock || block instanceof TurtleEggBlock || block instanceof FlowerbedBlock) {
			return 4;
		}
		return 1;
	}

	/**
	 * Returns the number of active faces set on a {@link VineBlock} state.
	 */
	public static int countVineFaces(BlockState state) {
		if (state == null || !(state.getBlock() instanceof VineBlock)) {
			return 0;
		}
		int count = 0;
		for (Direction dir : Direction.values()) {
			if (dir == Direction.DOWN) continue;
			BooleanProperty prop = VineBlock.getFacingProperty(dir);
			if (prop != null && state.contains(prop) && state.get(prop)) {
				count++;
			}
		}
		return count;
	}

	/**
	 * Returns the number of base items represented by {@code state} inside a single block cell.
	 */
	public static int getStackCount(BlockState state) {
		if (state == null || state.isAir()) {
			return 0;
		}
		Block block = state.getBlock();
		if (block instanceof SlabBlock && state.contains(SlabBlock.TYPE)) {
			return state.get(SlabBlock.TYPE) == SlabType.DOUBLE ? 2 : 1;
		}
		IntProperty countProp = getStackCountProperty(block);
		if (countProp != null && state.contains(countProp)) {
			return state.get(countProp);
		}
		if (block instanceof MultifaceGrowthBlock) {
			int faces = MultifaceGrowthBlock.collectDirections(state).size();
			return Math.max(1, faces);
		}
		if (block instanceof VineBlock) {
			return Math.max(1, countVineFaces(state));
		}
		return 1;
	}

	/**
	 * Returns {@code state} updated to hold {@code count} stacked items (clamped to the block's maximum).
	 */
	public static BlockState withStackCount(BlockState state, int count) {
		if (state == null) {
			return null;
		}
		Block block = state.getBlock();
		int max = getMaxStackCount(block);
		int clamped = Math.max(1, Math.min(max, count));
		if (block instanceof SlabBlock && state.contains(SlabBlock.TYPE)) {
			if (clamped >= 2) {
				return state.with(SlabBlock.TYPE, SlabType.DOUBLE);
			}
			return state.get(SlabBlock.TYPE) == SlabType.DOUBLE ? state.with(SlabBlock.TYPE, SlabType.BOTTOM) : state;
		}
		IntProperty countProp = getStackCountProperty(block);
		if (countProp != null && state.contains(countProp)) {
			return state.with(countProp, clamped);
		}
		return state;
	}

	/**
	 * Returns how many items are required to construct {@code state} from air (for Blueprint BOM calculation).
	 */
	public static int getRequiredItemCountForState(BlockState state) {
		return getStackCount(state);
	}

	/**
	 * Returns how many additional items a minion must consume beyond {@code existingWorldState}
	 * to reach {@code targetState}.
	 */
	public static int getAdditionalItemCount(BlockState existingWorldState, BlockState targetState) {
		if (targetState == null || targetState.isAir()) {
			return 0;
		}
		if (existingWorldState != null && !existingWorldState.isAir() && existingWorldState.getBlock() == targetState.getBlock()) {
			Block block = targetState.getBlock();
			if (block instanceof SlabBlock || getStackCountProperty(block) != null) {
				return computeAdditionalCount(getStackCount(existingWorldState), getStackCount(targetState));
			}
			if (block instanceof MultifaceGrowthBlock) {
				int added = 0;
				for (Direction dir : MultifaceGrowthBlock.collectDirections(targetState)) {
					if (!MultifaceGrowthBlock.hasDirection(existingWorldState, dir)) {
						added++;
					}
				}
				return added;
			}
			if (block instanceof VineBlock) {
				int added = 0;
				for (Direction dir : Direction.values()) {
					if (dir == Direction.DOWN) continue;
					BooleanProperty prop = VineBlock.getFacingProperty(dir);
					if (prop != null && targetState.contains(prop) && targetState.get(prop)
						&& (!existingWorldState.contains(prop) || !existingWorldState.get(prop))) {
						added++;
					}
				}
				return added;
			}
		}
		return getStackCount(targetState);
	}

	/**
	 * Returns true for surface/topsoil blocks that decay or turn back to dirt/netherrack when buried under another block.
	 */
	public static boolean isTopsoilUnderfillBlock(Block block) {
		return block instanceof SnowyBlock
			|| block instanceof FarmlandBlock
			|| block instanceof DirtPathBlock
			|| block instanceof NyliumBlock;
	}

	/**
	 * Resolves buried lower layers of topsoil Area Fills (`sizeY >= 2 && !isTopLayer`) to Dirt or Netherrack
	 * while preserving the chosen surface block on the top exposed layer.
	 */
	public static BlockState resolveTerrainUnderfillState(BlockState baseFillState, boolean isTopLayer, int sizeY) {
		if (baseFillState == null || sizeY < 2 || isTopLayer) {
			return baseFillState;
		}
		Block block = baseFillState.getBlock();
		if (block == null) {
			return baseFillState;
		}
		if (block instanceof NyliumBlock) {
			return Blocks.NETHERRACK.getDefaultState();
		}
		if (block instanceof SnowyBlock || block instanceof FarmlandBlock || block instanceof DirtPathBlock) {
			return Blocks.DIRT.getDefaultState();
		}
		return baseFillState;
	}

	/**
	 * Returns true for blocks that cannot stack vertically on top of themselves across Y layers.
	 */
	public static boolean isNonVerticallyStackableBlock(Block block) {
		if (block == null) {
			return false;
		}
		if (block instanceof TallPlantBlock || block instanceof DoorBlock || block instanceof BedBlock) {
			return true;
		}
		return block instanceof CarpetBlock
			|| block instanceof AbstractRailBlock
			|| block instanceof RedstoneWireBlock
			|| block instanceof AbstractPressurePlateBlock
			|| block instanceof AbstractRedstoneGateBlock
			|| block instanceof TripwireBlock
			|| block instanceof TripwireHookBlock
			|| block instanceof LeverBlock
			|| block instanceof ButtonBlock
			|| block instanceof AbstractTorchBlock
			|| block instanceof LanternBlock
			|| block instanceof BellBlock
			|| block instanceof AbstractBannerBlock
			|| block instanceof AbstractSignBlock
			|| block instanceof AbstractSkullBlock
			|| block instanceof FlowerPotBlock
			|| block instanceof AmethystClusterBlock
			|| block instanceof CakeBlock
			|| block instanceof CandleCakeBlock
			|| block instanceof AbstractFireBlock
			|| block instanceof CocoaBlock
			|| block instanceof CoralParentBlock
			|| block instanceof FrogspawnBlock
			|| block instanceof SporeBlossomBlock
			|| block instanceof HangingRootsBlock
			|| block instanceof SeagrassBlock
			|| block instanceof CandleBlock
			|| block instanceof SeaPickleBlock
			|| block instanceof TurtleEggBlock
			|| block instanceof PlantBlock;
	}

	/**
	 * Returns true if {@code state} requires a ceiling directly above it.
	 */
	public static boolean isCeilingOnlyBlock(BlockState state) {
		if (state == null) {
			return false;
		}
		Block block = state.getBlock();
		if (block instanceof SporeBlossomBlock || block instanceof HangingRootsBlock || block instanceof HangingSignBlock) {
			return true;
		}
		if (block instanceof PropaguleBlock && state.contains(PropaguleBlock.HANGING) && state.get(PropaguleBlock.HANGING)) {
			return true;
		}
		if (block instanceof LanternBlock && state.contains(LanternBlock.HANGING) && state.get(LanternBlock.HANGING)) {
			return true;
		}
		if (block instanceof WallMountedBlock && state.contains(WallMountedBlock.FACE) && state.get(WallMountedBlock.FACE) == BlockFace.CEILING) {
			return true;
		}
		if (block instanceof BellBlock && state.contains(BellBlock.ATTACHMENT) && state.get(BellBlock.ATTACHMENT) == Attachment.CEILING) {
			return true;
		}
		return block instanceof AmethystClusterBlock
			&& state.contains(AmethystClusterBlock.FACING)
			&& state.get(AmethystClusterBlock.FACING) == Direction.DOWN;
	}

	/**
	 * Returns true if {@code block} attaches strictly to a horizontal wall face.
	 */
	public static boolean isWallOnlyBlock(Block block) {
		return block instanceof LadderBlock
			|| block instanceof WallTorchBlock
			|| block instanceof WallRedstoneTorchBlock
			|| block instanceof WallSignBlock
			|| block instanceof WallHangingSignBlock
			|| block instanceof WallBannerBlock
			|| block instanceof WallSkullBlock
			|| block instanceof DeadCoralWallFanBlock
			|| block instanceof CocoaBlock
			|| block instanceof CoralWallFanBlock
			|| block instanceof TripwireHookBlock;
	}

	/**
	 * Returns true if {@code state} is a fragile or surface-attached detail block (such as levers,
	 * buttons, pressure plates, torches, redstone, rails, carpets, signs, banners, ladders, vines,
	 * plants, dripstone, etc.) that relies on an adjacent supporting block and should be ordered after
	 * structural blocks on the same layer.
	 */
	public static boolean isSupportDependentDetailBlock(BlockState state) {
		if (state == null) {
			return false;
		}
		try {
			Block block = state.getBlock();
			if (block == null) {
				return false;
			}
			if (block instanceof WallMountedBlock && !(block instanceof GrindstoneBlock)) {
				return true;
			}
			if (block instanceof WallSkullBlock) {
				return true;
			}
			if (block instanceof MultifaceGrowthBlock || block instanceof VineBlock) {
				return true;
			}
			return block instanceof AbstractPressurePlateBlock
				|| block instanceof AbstractTorchBlock
				|| block instanceof LanternBlock
				|| block instanceof BellBlock
				|| block instanceof RedstoneWireBlock
				|| block instanceof AbstractRedstoneGateBlock
				|| block instanceof TripwireHookBlock
				|| block instanceof TripwireBlock
				|| block instanceof AbstractRailBlock
				|| block instanceof CarpetBlock
				|| block instanceof AbstractSignBlock
				|| block instanceof AbstractBannerBlock
				|| block instanceof LadderBlock
				|| block instanceof FlowerPotBlock
				|| block instanceof AmethystClusterBlock
				|| block instanceof CoralParentBlock
				|| block instanceof CocoaBlock
				|| block instanceof PlantBlock
				|| block instanceof TallPlantBlock
				|| block instanceof SugarCaneBlock
				|| block instanceof BambooBlock
				|| block instanceof BambooShootBlock
				|| block instanceof CandleBlock
				|| block instanceof CakeBlock
				|| block instanceof CandleCakeBlock
				|| block instanceof SeaPickleBlock
				|| block instanceof TurtleEggBlock
				|| block instanceof SporeBlossomBlock
				|| block instanceof HangingRootsBlock
				|| block instanceof PointedDripstoneBlock;
		} catch (Throwable ignored) {
			return false;
		}
	}

	/**
	 * Returns true when any one of {@link #getRequiredSupportDirections(BlockState)} having completed/solid
	 * support is sufficient (e.g., vines, glow lichen/sculk veins, double-wall bells, wall hanging signs),
	 * rather than requiring all returned directions.
	 */
	public static boolean requiresAnySupportDirection(BlockState state) {
		if (state == null) {
			return false;
		}
		try {
			Block block = state.getBlock();
			if (block == null) {
				return false;
			}
			if (block instanceof VineBlock || block instanceof MultifaceGrowthBlock || block instanceof WallHangingSignBlock) {
				return true;
			}
			return block instanceof BellBlock
				&& state.contains(BellBlock.ATTACHMENT)
				&& state.get(BellBlock.ATTACHMENT) == Attachment.DOUBLE_WALL;
		} catch (Throwable ignored) {
			return false;
		}
	}

	/**
	 * Computes the relative {@link Direction}(s) from a block's position to the supporting block(s)
	 * it physically attaches to or rests on. Returns an empty list for self-supporting blocks.
	 */
	public static List<Direction> getRequiredSupportDirections(BlockState state) {
		if (state == null) {
			return Collections.emptyList();
		}
		try {
			Block block = state.getBlock();
			if (block == null) {
				return Collections.emptyList();
			}
			if (block instanceof FallingBlock) {
				return List.of(Direction.DOWN);
			}
			if (state.contains(Properties.DOUBLE_BLOCK_HALF)) {
				if (state.get(Properties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER
					|| block instanceof DoorBlock) {
					return List.of(Direction.DOWN);
				}
			}
			if (state.contains(BedBlock.PART) && state.get(BedBlock.PART) == BedPart.HEAD && state.contains(BedBlock.FACING)) {
				return List.of(state.get(BedBlock.FACING).getOpposite());
			}
			if (block instanceof WallMountedBlock && !(block instanceof GrindstoneBlock) && state.contains(WallMountedBlock.FACE)) {
				BlockFace face = state.get(WallMountedBlock.FACE);
				if (face == BlockFace.FLOOR) {
					return List.of(Direction.DOWN);
				}
				if (face == BlockFace.CEILING) {
					return List.of(Direction.UP);
				}
				if (state.contains(WallMountedBlock.FACING)) {
					return List.of(state.get(WallMountedBlock.FACING).getOpposite());
				}
			}
			if (block instanceof BellBlock && state.contains(BellBlock.ATTACHMENT)) {
				Attachment att = state.get(BellBlock.ATTACHMENT);
				if (att == Attachment.FLOOR) {
					return List.of(Direction.DOWN);
				}
				if (att == Attachment.CEILING) {
					return List.of(Direction.UP);
				}
				if (state.contains(BellBlock.FACING)) {
					Direction facing = state.get(BellBlock.FACING);
					if (att == Attachment.SINGLE_WALL) {
						return List.of(facing);
					}
					if (att == Attachment.DOUBLE_WALL) {
						return List.of(facing, facing.getOpposite());
					}
				}
			}
			if (block instanceof LanternBlock && state.contains(LanternBlock.HANGING)) {
				return List.of(state.get(LanternBlock.HANGING) ? Direction.UP : Direction.DOWN);
			}
			if (block instanceof PropaguleBlock && state.contains(PropaguleBlock.HANGING)) {
				return List.of(state.get(PropaguleBlock.HANGING) ? Direction.UP : Direction.DOWN);
			}
			if (block instanceof HangingSignBlock || block instanceof SporeBlossomBlock || block instanceof HangingRootsBlock) {
				return List.of(Direction.UP);
			}
			if (block instanceof WallHangingSignBlock && state.contains(WallHangingSignBlock.FACING)) {
				Direction facing = state.get(WallHangingSignBlock.FACING);
				return List.of(facing.rotateYClockwise(), facing.rotateYCounterclockwise());
			}
			if (block instanceof CocoaBlock && state.contains(CocoaBlock.FACING)) {
				return List.of(state.get(CocoaBlock.FACING));
			}
			if (block instanceof AmethystClusterBlock && state.contains(AmethystClusterBlock.FACING)) {
				return List.of(state.get(AmethystClusterBlock.FACING).getOpposite());
			}
			if ((block instanceof WallTorchBlock
				|| block instanceof WallRedstoneTorchBlock
				|| block instanceof LadderBlock
				|| block instanceof TripwireHookBlock
				|| block instanceof WallSignBlock
				|| block instanceof WallBannerBlock
				|| block instanceof DeadCoralWallFanBlock
				|| block instanceof WallSkullBlock)
				&& state.contains(Properties.HORIZONTAL_FACING)) {
				return List.of(state.get(Properties.HORIZONTAL_FACING).getOpposite());
			}
			if (block instanceof PointedDripstoneBlock && state.contains(PointedDripstoneBlock.VERTICAL_DIRECTION)) {
				return List.of(state.get(PointedDripstoneBlock.VERTICAL_DIRECTION).getOpposite());
			}
			if (block instanceof VineBlock) {
				List<Direction> dirs = new ArrayList<>();
				for (Direction dir : Direction.values()) {
					if (dir == Direction.DOWN) {
						continue;
					}
					BooleanProperty prop = VineBlock.getFacingProperty(dir);
					if (prop != null && state.contains(prop) && state.get(prop)) {
						dirs.add(dir);
					}
				}
				if (!dirs.contains(Direction.UP)) {
					dirs.add(Direction.UP);
				}
				return dirs;
			}
			if (block instanceof MultifaceGrowthBlock) {
				return new ArrayList<>(MultifaceGrowthBlock.collectDirections(state));
			}
			if (block instanceof AbstractPressurePlateBlock
				|| block instanceof AbstractTorchBlock
				|| block instanceof RedstoneWireBlock
				|| block instanceof AbstractRedstoneGateBlock
				|| block instanceof TripwireBlock
				|| block instanceof AbstractRailBlock
				|| block instanceof CarpetBlock
				|| block instanceof AbstractSignBlock
				|| block instanceof AbstractBannerBlock
				|| block instanceof FlowerPotBlock
				|| block instanceof CropBlock
				|| block instanceof StemBlock
				|| block instanceof AttachedStemBlock
				|| block instanceof CoralParentBlock
				|| block instanceof PlantBlock
				|| block instanceof TallPlantBlock
				|| block instanceof SugarCaneBlock
				|| block instanceof BambooBlock
				|| block instanceof BambooShootBlock
				|| block instanceof CandleBlock
				|| block instanceof CakeBlock
				|| block instanceof CandleCakeBlock
				|| block instanceof SeaPickleBlock
				|| block instanceof TurtleEggBlock
				|| block instanceof net.minecraft.block.NetherWartBlock
				|| (block instanceof SnowBlock && state.contains(SnowBlock.LAYERS) && state.get(SnowBlock.LAYERS) < 8)) {
				return List.of(Direction.DOWN);
			}
		} catch (Throwable ignored) {
		}
		return Collections.emptyList();
	}

	/**
	 * Determines whether a cell in a {@code BUILD -> AREA} fill should be included (both for blueprint generation
	 * and live hologram visualization). Prevents floating stacks of non-stackable attachments, overlapping 2-block
	 * doors/beds/tall plants, self-breaking adjacent cacti, and dry placements of water-only plants.
	 */
	public static boolean shouldIncludeAreaFillCell(
		World world,
		BlockPos worldPos,
		BlockState resolvedState,
		BlockState baseFillState,
		boolean isBottomLayer,
		boolean isTopLayer,
		int sizeX,
		int sizeY,
		int sizeZ,
		int relX,
		int relY,
		int relZ
	) {
		if (resolvedState == null || baseFillState == null) {
			return false;
		}
		Block block = resolvedState.getBlock();

		// 1. Horizontal 2-block Bed striding + vertical non-stackability
		if (block instanceof BedBlock) {
			Direction facing = resolvedState.contains(BedBlock.FACING) ? resolvedState.get(BedBlock.FACING) : Direction.NORTH;
			if (!shouldIncludeStridedBedCell(relX, relZ, facing)) {
				return false;
			}
			if (sizeY >= 2 && !isBottomLayer) {
				if (world == null || worldPos == null) {
					return false;
				}
				BlockState below = world.getBlockState(worldPos.down());
				return !below.isAir() && !below.isReplaceable() && !(below.getBlock() instanceof BedBlock);
			}
			return true;
		}

		// 2. Vertical 2-block Doors & Tall Plants (TallFlower, TallGrass, SmallDripleaf, TallSeagrass, PitcherCrop)
		if (block instanceof DoorBlock || block instanceof TallPlantBlock) {
			if (block instanceof TallSeagrassBlock && world != null && worldPos != null) {
				if (!world.getFluidState(worldPos).isOf(Fluids.WATER) || !world.getFluidState(worldPos.up()).isOf(Fluids.WATER)) {
					return false;
				}
			}
			if (sizeY >= 2 && !isBottomLayer) {
				if (world == null || worldPos == null) {
					return false;
				}
				BlockState below = world.getBlockState(worldPos.down());
				if (below.isAir() || below.isReplaceable() || below.getBlock() == block) {
					return false;
				}
			}
			if (world != null && worldPos != null) {
				if (worldPos.getY() >= world.getTopY() - 1) {
					return false;
				}
				BlockState upState = world.getBlockState(worldPos.up());
				boolean upSpaceValid = (block instanceof TallSeagrassBlock)
					? world.getFluidState(worldPos.up()).isOf(Fluids.WATER)
					: (upState.isAir() || upState.isReplaceable());
				if (!upSpaceValid) {
					return false;
				}
				if (block instanceof TallPlantBlock) {
					BlockState lowerCheck = resolvedState.contains(TallPlantBlock.HALF)
						? resolvedState.with(TallPlantBlock.HALF, DoubleBlockHalf.LOWER)
						: resolvedState;
					return lowerCheck.canPlaceAt(world, worldPos);
				}
			}
			return true;
		}

		// 3. Cactus horizontal spacing + valid sand base + free cardinal neighbors
		if (block instanceof CactusBlock) {
			if (!shouldIncludeCactusCell(relX, relZ, sizeX, sizeZ)) {
				return false;
			}
			if (world != null && worldPos != null) {
				return canCactusExistInArea(world, worldPos, resolvedState, relY);
			}
			return true;
		}

		// 3.5 Vertically stackable ground & ceiling plants, dripstone columns, and scaffolding
		if (block instanceof KelpBlock) {
			if (world != null && worldPos != null) {
				if (!world.getFluidState(worldPos).isOf(Fluids.WATER)) {
					return false;
				}
				return canStackVerticalGroundPlantAt(world, worldPos, resolvedState, relY, true);
			}
			return true;
		}
		if (block instanceof SugarCaneBlock || block instanceof BambooBlock || block instanceof BambooShootBlock
				|| block instanceof TwistingVinesBlock || block instanceof ChorusFlowerBlock
				|| block instanceof ChorusPlantBlock || block instanceof ScaffoldingBlock) {
			if (world != null && worldPos != null) {
				return canStackVerticalGroundPlantAt(world, worldPos, resolvedState, relY, false);
			}
			return true;
		}
		if (block instanceof WeepingVinesBlock || block instanceof CaveVinesHeadBlock || block instanceof CaveVines) {
			if (world != null && worldPos != null) {
				return canStackVerticalCeilingPlantAt(world, worldPos, resolvedState, relY, sizeY);
			}
			return true;
		}
		if (block instanceof PointedDripstoneBlock) {
			if (world != null && worldPos != null) {
				Direction dir = resolvedState.contains(PointedDripstoneBlock.VERTICAL_DIRECTION)
					? resolvedState.get(PointedDripstoneBlock.VERTICAL_DIRECTION)
					: Direction.UP;
				return dir == Direction.DOWN
					? canStackVerticalCeilingPlantAt(world, worldPos, resolvedState, relY, sizeY)
					: canStackVerticalGroundPlantAt(world, worldPos, resolvedState, relY, false);
			}
			return true;
		}

		// 4. Water-surface floaters (Lily Pad, Frogspawn)
		if (block instanceof LilyPadBlock || block instanceof FrogspawnBlock) {
			if (world != null && worldPos != null) {
				return world.getFluidState(worldPos.down()).isOf(Fluids.WATER)
					&& !world.getFluidState(worldPos).isOf(Fluids.WATER);
			}
			return isBottomLayer;
		}

		// 5. Underwater-only plants (Seagrass stays on valid solid seabed at all Area heights)
		if (block instanceof SeagrassBlock) {
			if (world != null && worldPos != null) {
				if (!world.getFluidState(worldPos).isOf(Fluids.WATER)) {
					return false;
				}
				BlockState below = world.getBlockState(worldPos.down());
				return !below.isAir() && !below.isReplaceable() && !(below.getBlock() instanceof SeagrassBlock)
					&& below.isSideSolidFullSquare(world, worldPos.down(), Direction.UP)
					&& resolvedState.canPlaceAt(world, worldPos);
			}
			return isBottomLayer;
		}

		// 6. Wall-only blocks (Ladders can stack along a wall; wall decor needs wall behind)
		if (isWallOnlyBlock(block)) {
			if (world != null && worldPos != null) {
				BlockState attached = attachDirectionalBlockToValidSurface(world, worldPos, resolvedState);
				return attached != null && attached.canPlaceAt(world, worldPos);
			}
			return block instanceof LadderBlock || isBottomLayer;
		}

		// 7. Regular Vines & Multiface growths (require a valid solid neighbor face or vine above)
		if (block instanceof MultifaceGrowthBlock) {
			if (world != null && worldPos != null) {
				return !MultifaceGrowthBlock.collectDirections(resolvedState).isEmpty();
			}
			return true;
		}
		if (block instanceof VineBlock) {
			if (world != null && worldPos != null) {
				if (countVineFaces(resolvedState) > 0) {
					return true;
				}
				// Allow hanging curtain if top layer of this column has a valid wall/ceiling attachment
				if (!isTopLayer) {
					BlockPos topPos = worldPos.up(sizeY - 1 - relY);
					BlockState topAttached = attachVineToValidFace(world, topPos, baseFillState);
					return countVineFaces(topAttached) > 0;
				}
				return false;
			}
			return true;
		}

		// 8. General non-vertically-stackable floor/ceiling/wall attachments (Carpets, Rails, Redstone, Torches, Crops, Flowers, Plants, etc.)
		if (isNonVerticallyStackableBlock(block)) {
			if (world == null || worldPos == null) {
				return sizeY < 2 || shouldIncludeSurfaceOnlyLayer(isBottomLayer, isTopLayer, isCeilingOnlyBlock(resolvedState));
			}
			boolean ceilingOnly = isCeilingOnlyBlock(resolvedState);
			if (ceilingOnly) {
				BlockState above = world.getBlockState(worldPos.up());
				if (above.isAir() || above.isReplaceable() || above.getBlock() == block) {
					return false;
				}
				BlockState attached = attachDirectionalBlockToValidSurface(world, worldPos, resolvedState);
				return attached != null && attached.canPlaceAt(world, worldPos);
			}
			if (block instanceof TripwireBlock) {
				return resolvedState.canPlaceAt(world, worldPos);
			}
			if (block instanceof CocoaBlock
					|| block instanceof CoralParentBlock
					|| block instanceof AmethystClusterBlock
					|| block instanceof WallMountedBlock
					|| block instanceof BellBlock) {
				BlockState attached = attachDirectionalBlockToValidSurface(world, worldPos, resolvedState);
				return attached != null && attached.canPlaceAt(world, worldPos);
			}
			BlockState attached = attachDirectionalBlockToValidSurface(world, worldPos, resolvedState);
			if (attached == null || !attached.canPlaceAt(world, worldPos)) {
				return false;
			}
			BlockState below = world.getBlockState(worldPos.down());
			// Prevent stacked non-stackables when placing a taller selection onto already-identical plants
			return below.getBlock() != block;
		}

		// 9. Universal vanilla & modded fallback: if any other block overrides placement surface rules
		// (such as custom modded crops, herbs, wires, or attachments), enforce canPlaceAt on live worlds
		if (world != null && worldPos != null) {
			BlockState attached = attachDirectionalBlockToValidSurface(world, worldPos, resolvedState);
			return attached != null && attached.canPlaceAt(world, worldPos);
		}

		return true;
	}

	private static boolean canStackVerticalGroundPlantAt(
		World world,
		BlockPos worldPos,
		BlockState resolvedState,
		int relY,
		boolean requireSubmergedWater
	) {
		Block targetBlock = resolvedState.getBlock();
		for (int step = 0; step <= relY; step++) {
			BlockPos testPos = worldPos.down(step);
			if (requireSubmergedWater && !world.getFluidState(testPos).isOf(Fluids.WATER)) {
				return false;
			}
			BlockState below = world.getBlockState(testPos.down());
			if (!below.isAir() && !below.isReplaceable()) {
				return resolvedState.canPlaceAt(world, testPos);
			}
			if (below.getBlock() == targetBlock) {
				return true;
			}
			if (step == relY) {
				return resolvedState.canPlaceAt(world, testPos);
			}
		}
		return false;
	}

	private static boolean canStackVerticalCeilingPlantAt(
		World world,
		BlockPos worldPos,
		BlockState resolvedState,
		int relY,
		int sizeY
	) {
		Block targetBlock = resolvedState.getBlock();
		int maxStep = Math.max(0, (sizeY - 1) - relY);
		for (int step = 0; step <= maxStep; step++) {
			BlockPos testPos = worldPos.up(step);
			BlockState above = world.getBlockState(testPos.up());
			if (!above.isAir() && !above.isReplaceable()) {
				return resolvedState.canPlaceAt(world, testPos);
			}
			if (above.getBlock() == targetBlock) {
				return true;
			}
			if (step == maxStep) {
				return resolvedState.canPlaceAt(world, testPos);
			}
		}
		return false;
	}

	private static boolean canCactusExistInArea(World world, BlockPos worldPos, BlockState cactusState, int relY) {
		for (int step = 0; step <= relY; step++) {
			BlockPos testPos = worldPos.down(step);
			for (Direction hDir : Direction.Type.HORIZONTAL) {
				BlockState side = world.getBlockState(testPos.offset(hDir));
				if (side.isSolid() || world.getFluidState(testPos.offset(hDir)).isOf(Fluids.LAVA)) {
					return false;
				}
			}
			BlockState below = world.getBlockState(testPos.down());
			if (!below.isAir() && !below.isReplaceable()) {
				return cactusState.canPlaceAt(world, testPos);
			}
			if (below.isOf(Blocks.CACTUS)) {
				return true;
			}
			if (step == relY) {
				return cactusState.canPlaceAt(world, testPos);
			}
		}
		return false;
	}

	/**
	 * Returns true if clicking {@code clickedState} on {@code side} in a capture/selection mode
	 * ({@code DESIGN} or {@code MINE -> AREA}) should snap directly onto {@code clickedPos} so
	 * half-slabs, partial stackables, vines, and multiface growths are captured instead of missed.
	 */
	public static boolean shouldSnapCaptureClickOntoBlock(BlockState clickedState, Direction side) {
		if (clickedState == null || clickedState.isAir()) {
			return false;
		}
		Block block = clickedState.getBlock();
		if (block instanceof SlabBlock && clickedState.contains(SlabBlock.TYPE)) {
			return shouldSnapSlabClick(clickedState.get(SlabBlock.TYPE), side);
		}
		IntProperty countProp = getStackCountProperty(block);
		if (countProp != null && clickedState.contains(countProp)) {
			return clickedState.get(countProp) < getMaxStackCount(block);
		}
		return block instanceof MultifaceGrowthBlock || block instanceof VineBlock;
	}

	/**
	 * Resolves the effective selection {@link BlockPos} for {@code DESIGN} and {@code MINE -> AREA} modes.
	 */
	public static BlockPos resolveCaptureClickPos(World world, BlockPos clickedPos, Direction side) {
		if (clickedPos == null) {
			return null;
		}
		if (world == null) {
			return side != null ? clickedPos.offset(side) : clickedPos.up();
		}
		BlockState clickedState = world.getBlockState(clickedPos);
		if (clickedState.isReplaceable() || shouldSnapCaptureClickOntoBlock(clickedState, side)) {
			return clickedPos;
		}
		return side != null ? clickedPos.offset(side) : clickedPos.up();
	}

	/**
	 * Resolves the anchor {@link BlockPos} when staging or placing a {@code BUILD -> BLUEPRINT} structure.
	 * Snaps onto {@code clickedPos} when clicking an open half-slab/stackable/vine/multiface block whose
	 * blueprint origin block at {@code (0, 0, 0)} can join or stack with it.
	 */
	public static BlockPos resolveBlueprintAnchorClickPos(
		World world,
		BlockPos clickedPos,
		Direction side,
		StructureBlueprint rotatedBlueprint
	) {
		if (clickedPos == null) {
			return null;
		}
		if (world == null) {
			return side != null ? clickedPos.offset(side) : clickedPos.up();
		}
		BlockState clickedState = world.getBlockState(clickedPos);
		if (clickedState.isReplaceable()) {
			return clickedPos;
		}
		if (rotatedBlueprint != null && shouldSnapCaptureClickOntoBlock(clickedState, side)) {
			for (BlueprintBlock bb : rotatedBlueprint.getBlocks()) {
				if (bb != null && BlockPos.ORIGIN.equals(bb.offset()) && bb.state() != null) {
					BlockState originState = bb.state();
					if (canMergeHalfSlabs(clickedState, originState)
						|| (originState.getBlock() == clickedState.getBlock()
							&& (originState.getBlock() instanceof SlabBlock
								|| getStackCountProperty(originState.getBlock()) != null
								|| originState.getBlock() instanceof MultifaceGrowthBlock
								|| originState.getBlock() instanceof VineBlock))) {
						return clickedPos;
					}
					break;
				}
			}
		}
		return side != null ? clickedPos.offset(side) : clickedPos.up();
	}

	/**
	 * Resolves the target {@link BlockPos} when clicking in {@code BUILD -> AREA}:
	 * snaps onto {@code clickedPos} when stacking compatible slabs, snow layers, candles, pickles,
	 * turtle eggs, flowerbeds, vines, or multi-face growths, instead of floating at {@code clickedPos.offset(side)}.
	 */
	public static BlockPos resolveBuildAreaClickPos(World world, BlockPos clickedPos, Direction side, Block fillBlock) {
		if (clickedPos == null) {
			return null;
		}
		if (world == null) {
			return side != null ? clickedPos.offset(side) : clickedPos.up();
		}
		BlockState clickedState = world.getBlockState(clickedPos);
		if (fillBlock != null && shouldSnapBuildAreaClick(clickedState, side, fillBlock)) {
			return clickedPos;
		}
		if (clickedState.isReplaceable()) {
			return clickedPos;
		}
		return side != null ? clickedPos.offset(side) : clickedPos.up();
	}

	/**
	 * Returns true if clicking {@code clickedState} on {@code side} with {@code fillBlock} should edit
	 * the same block cell rather than offsetting outward.
	 */
	public static boolean shouldSnapBuildAreaClick(BlockState clickedState, Direction side, Block fillBlock) {
		if (clickedState == null || fillBlock == null || clickedState.getBlock() != fillBlock) {
			return false;
		}
		if (fillBlock instanceof SlabBlock && clickedState.contains(SlabBlock.TYPE)) {
			return shouldSnapSlabClick(clickedState.get(SlabBlock.TYPE), side);
		}
		IntProperty countProp = getStackCountProperty(fillBlock);
		if (countProp != null && clickedState.contains(countProp)) {
			return clickedState.get(countProp) < getMaxStackCount(fillBlock);
		}
		if (fillBlock instanceof MultifaceGrowthBlock) {
			return side != null && !MultifaceGrowthBlock.hasDirection(clickedState, side.getOpposite());
		}
		if (fillBlock instanceof VineBlock && side != null && side != Direction.UP) {
			Direction attachFace = side.getOpposite();
			BooleanProperty prop = VineBlock.getFacingProperty(attachFace);
			return prop != null && clickedState.contains(prop) && !clickedState.get(prop);
		}
		return false;
	}

	/**
	 * Returns true if the bottom layer of an Area Fill selection sits directly on top of
	 * matching open {@code SlabType.BOTTOM} half-slabs (with air/replaceable cells inside the
	 * bottom layer itself and zero full/incompatible blocks blocking {@code minY - 1}), meaning
	 * the floating selection should drop by 1 block to merge cleanly into {@code SlabType.DOUBLE}.
	 */
	public static boolean canSnapFloatingAreaBoxOntoBottomSlabs(World world, BlockPos pos1, BlockPos pos2, Block fillBlock, boolean isTopHalfTarget) {
		if (world == null || pos1 == null || pos2 == null || !(fillBlock instanceof SlabBlock)) {
			return false;
		}
		int minX = Math.min(pos1.getX(), pos2.getX());
		int maxX = Math.max(pos1.getX(), pos2.getX());
		int minY = Math.min(pos1.getY(), pos2.getY());
		int maxY = Math.max(pos1.getY(), pos2.getY());
		int sizeY = maxY - minY + 1;
		if (!isTopHalfTarget && sizeY < 2) {
			return false;
		}
		int minZ = Math.min(pos1.getZ(), pos2.getZ());
		int maxZ = Math.max(pos1.getZ(), pos2.getZ());

		if (minY <= world.getBottomY()) {
			return false;
		}
		long footprint = (long) (maxX - minX + 1) * (maxZ - minZ + 1);
		if (footprint > 65536L) {
			return false;
		}

		boolean foundMatchingBottomSlab = false;
		BlockPos.Mutable cellMut = new BlockPos.Mutable();
		BlockPos.Mutable belowMut = new BlockPos.Mutable();
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				cellMut.set(x, minY, z);
				BlockState cellState = world.getBlockState(cellMut);
				if (!cellState.isAir() && !cellState.isReplaceable()) {
					return false;
				}
				belowMut.set(x, minY - 1, z);
				BlockState belowState = world.getBlockState(belowMut);
				if (belowState.getBlock() == fillBlock
					&& belowState.contains(SlabBlock.TYPE)
					&& belowState.get(SlabBlock.TYPE) == SlabType.BOTTOM) {
					foundMatchingBottomSlab = true;
				} else if (!belowState.isAir() && !belowState.isReplaceable()) {
					return false;
				}
			}
		}
		return foundMatchingBottomSlab;
	}

	/**
	 * Resolves the target {@link BlockState} for an Area Fill cell at {@code worldPos}.
	 * Handles multi-layer solidity (slabs/snow), topsoil terrain underfill (Dirt/Netherrack),
	 * same-cell merging (opposite half-slabs, counts, multiface, vines), and directional wall/face attachment.
	 */
	public static BlockState resolveAreaFillStateAt(
		World world,
		BlockPos worldPos,
		BlockState baseFillState,
		boolean isBottomLayer,
		boolean isTopLayer,
		int sizeY
	) {
		if (baseFillState == null) {
			return null;
		}
		BlockState resolved = resolveTerrainUnderfillState(baseFillState, isTopLayer, sizeY);
		Block baseBlock = resolved.getBlock();

		if (baseBlock instanceof SlabBlock && resolved.contains(SlabBlock.TYPE)) {
			SlabType layerType = computeAreaLayerSlabType(
				resolved.get(SlabBlock.TYPE) == SlabType.BOTTOM,
				resolved.get(SlabBlock.TYPE) == SlabType.TOP,
				isBottomLayer,
				isTopLayer,
				sizeY
			);
			resolved = resolved.with(SlabBlock.TYPE, layerType);
		} else if (baseBlock instanceof SnowBlock && resolved.contains(SnowBlock.LAYERS)) {
			int layers = computeAreaLayerSnowLayers(resolved.get(SnowBlock.LAYERS), isTopLayer, sizeY);
			resolved = resolved.with(SnowBlock.LAYERS, layers);
		}

		if (world != null && worldPos != null) {
			BlockState worldState = world.getBlockState(worldPos);
			if (worldState.getBlock() == baseBlock) {
				if (baseBlock instanceof SlabBlock && resolved.contains(SlabBlock.TYPE)) {
					if (canMergeHalfSlabs(worldState, resolved)) {
						resolved = resolved.with(SlabBlock.TYPE, SlabType.DOUBLE);
					} else if (sizeY >= 2 && worldState.get(SlabBlock.TYPE) == SlabType.DOUBLE) {
						resolved = resolved.with(SlabBlock.TYPE, SlabType.DOUBLE);
					}
				} else if (baseBlock instanceof VineBlock) {
					resolved = mergeVineStates(world, worldPos, worldState, resolved);
				} else {
					IntProperty countProp = getStackCountProperty(baseBlock);
					if (countProp != null && worldState.contains(countProp) && resolved.contains(countProp)) {
						int combined = computeStackedCount(worldState.get(countProp), getStackCount(baseFillState), getMaxStackCount(baseBlock));
						resolved = resolved.with(countProp, combined);
					} else if (baseBlock instanceof MultifaceGrowthBlock mf) {
						resolved = mergeMultifaceStates(world, worldPos, worldState, resolved, mf);
					}
				}
			} else if (baseBlock instanceof MultifaceGrowthBlock mf && MultifaceGrowthBlock.collectDirections(resolved).isEmpty()) {
				resolved = attachMultifaceToAnyValidFace(world, worldPos, resolved, mf);
			} else if (baseBlock instanceof VineBlock && countVineFaces(resolved) == 0) {
				resolved = attachVineToValidFace(world, worldPos, resolved);
			} else {
				resolved = attachDirectionalBlockToValidSurface(world, worldPos, resolved);
			}
		}

		return resolved;
	}

	/**
	 * Resolves final placement state in {@link ServerWorld} for slabs, stackables, multiface blocks,
	 * regular vines, reverse waterlogging, waterlogged campfires, directional attachments, rails,
	 * scaffolding, and pointed dripstone.
	 */
	public static BlockState resolvePlacementState(
		ServerWorld world,
		BlockPos pos,
		BlockState targetState,
		BlockState currentWorldState
	) {
		return resolvePlacementState(world, pos, targetState, currentWorldState, true);
	}

	/**
	 * Overload of {@link #resolvePlacementState(ServerWorld, BlockPos, BlockState, BlockState)} allowing
	 * callers to disable {@link #attachDirectionalBlockToValidSurface} when preserving exact blueprint orientations.
	 */
	public static BlockState resolvePlacementState(
		ServerWorld world,
		BlockPos pos,
		BlockState targetState,
		BlockState currentWorldState,
		boolean allowReorientAttachment
	) {
		if (world == null || pos == null || targetState == null) {
			return targetState;
		}
		BlockState result = targetState;

		// Reverse waterlogging: placing water onto a dry waterloggable block waterlogs it instead of deleting it.
		if (result.isOf(Blocks.WATER)
			&& currentWorldState != null
			&& currentWorldState.contains(Properties.WATERLOGGED)
			&& !currentWorldState.get(Properties.WATERLOGGED)) {
			BlockState logged = currentWorldState.with(Properties.WATERLOGGED, true);
			if (logged.getBlock() instanceof CampfireBlock && logged.contains(CampfireBlock.LIT)) {
				logged = logged.with(CampfireBlock.LIT, false);
			}
			return logged;
		}

		// Merging onto existing matching world block
		if (currentWorldState != null && !currentWorldState.isAir() && currentWorldState.getBlock() == result.getBlock()) {
			if (canMergeHalfSlabs(currentWorldState, result)) {
				result = result.with(SlabBlock.TYPE, SlabType.DOUBLE);
			} else if (result.getBlock() instanceof MultifaceGrowthBlock mf) {
				result = mergeMultifaceStates(world, pos, currentWorldState, result, mf);
			} else if (result.getBlock() instanceof VineBlock) {
				result = mergeVineStates(world, pos, currentWorldState, result);
			} else {
				IntProperty countProp = getStackCountProperty(result.getBlock());
				if (countProp != null && currentWorldState.contains(countProp) && result.contains(countProp)) {
					int targetCount = Math.max(result.get(countProp), Math.min(getMaxStackCount(result.getBlock()), currentWorldState.get(countProp) + 1));
					result = result.with(countProp, targetCount);
				}
			}
		} else if (result.getBlock() instanceof MultifaceGrowthBlock mf && MultifaceGrowthBlock.collectDirections(result).isEmpty()) {
			result = attachMultifaceToAnyValidFace(world, pos, result, mf);
		} else if (result.getBlock() instanceof VineBlock && countVineFaces(result) == 0) {
			result = attachVineToValidFace(world, pos, result);
		}

		// Auto-attach directional wall/surface blocks if their default orientation lacks support
		// (skipped for captured/structured blueprints so levers/buttons keep their exact designed facing).
		if (allowReorientAttachment) {
			result = attachDirectionalBlockToValidSurface(world, pos, result);
		}

		// Preserve existing water in waterloggable blocks (and extinguish waterlogged campfires)
		if (result.contains(Properties.WATERLOGGED)
			&& currentWorldState != null
			&& (currentWorldState.isOf(Blocks.WATER) || currentWorldState.getFluidState().isOf(Fluids.WATER))) {
			result = result.with(Properties.WATERLOGGED, true);
		}
		if (result.getBlock() instanceof CampfireBlock
			&& result.contains(Properties.WATERLOGGED)
			&& result.get(Properties.WATERLOGGED)
			&& result.contains(CampfireBlock.LIT)) {
			result = result.with(CampfireBlock.LIT, false);
		}

		// Rail shape calculation (slopes + curves + T-junctions), dripstone thickness, and scaffolding distance
		if (result.getBlock() instanceof AbstractRailBlock rail) {
			result = new RailPlacementHelper(world, pos, result)
				.updateBlockState(world.isReceivingRedstonePower(pos), true, result.get(rail.getShapeProperty()))
				.getBlockState();
		} else if (result.getBlock() instanceof PointedDripstoneBlock || result.getBlock() instanceof ScaffoldingBlock) {
			result = Block.postProcessState(result, world, pos);
		} else if (result.getBlock() instanceof SnowyBlock) {
			result = Block.postProcessState(result, world, pos);
		}

		return result;
	}

	/**
	 * Attempts to orient a directional wall/surface/ceiling-attached block onto a valid neighboring
	 * solid surface if its current orientation fails {@link BlockState#canPlaceAt}.
	 */
	public static BlockState attachDirectionalBlockToValidSurface(World world, BlockPos pos, BlockState state) {
		if (world == null || pos == null || state == null) {
			return state;
		}
		Block block = state.getBlock();
		boolean needsAutoAttach = block instanceof AmethystClusterBlock
			|| block instanceof WallMountedBlock
			|| block instanceof BellBlock
			|| block instanceof LanternBlock
			|| block instanceof PropaguleBlock
			|| block instanceof CocoaBlock
			|| block instanceof TripwireHookBlock
			|| block instanceof LadderBlock
			|| isWallOnlyBlock(block)
			|| (!state.canPlaceAt(world, pos) && state.contains(Properties.HORIZONTAL_FACING));
		if (!needsAutoAttach) {
			return state;
		}
		if (state.canPlaceAt(world, pos)) {
			return state;
		}

		if (block instanceof AmethystClusterBlock && state.contains(AmethystClusterBlock.FACING)) {
			for (Direction dir : Direction.values()) {
				BlockState candidate = state.with(AmethystClusterBlock.FACING, dir);
				if (candidate.canPlaceAt(world, pos)) {
					return candidate;
				}
			}
			return state;
		}

		if (block instanceof LanternBlock && state.contains(LanternBlock.HANGING)) {
			BlockState flipped = state.with(LanternBlock.HANGING, !state.get(LanternBlock.HANGING));
			return flipped.canPlaceAt(world, pos) ? flipped : state;
		}

		if (block instanceof PropaguleBlock && state.contains(PropaguleBlock.HANGING)) {
			BlockState flipped = state.with(PropaguleBlock.HANGING, !state.get(PropaguleBlock.HANGING));
			return flipped.canPlaceAt(world, pos) ? flipped : state;
		}

		if (block instanceof WallMountedBlock && state.contains(WallMountedBlock.FACE) && state.contains(WallMountedBlock.FACING)) {
			for (BlockFace face : new BlockFace[] { BlockFace.FLOOR, BlockFace.WALL, BlockFace.CEILING }) {
				for (Direction dir : Direction.Type.HORIZONTAL) {
					BlockState candidate = state.with(WallMountedBlock.FACE, face).with(WallMountedBlock.FACING, dir);
					if (candidate.canPlaceAt(world, pos)) {
						return candidate;
					}
				}
			}
			return state;
		}

		if (block instanceof BellBlock && state.contains(BellBlock.ATTACHMENT) && state.contains(BellBlock.FACING)) {
			for (Attachment att : new Attachment[] { Attachment.FLOOR, Attachment.CEILING, Attachment.SINGLE_WALL, Attachment.DOUBLE_WALL }) {
				for (Direction dir : Direction.Type.HORIZONTAL) {
					BlockState candidate = state.with(BellBlock.ATTACHMENT, att).with(BellBlock.FACING, dir);
					if (candidate.canPlaceAt(world, pos)) {
						return candidate;
					}
				}
			}
			return state;
		}

		if (state.contains(Properties.HORIZONTAL_FACING)) {
			for (Direction dir : Direction.Type.HORIZONTAL) {
				BlockState candidate = state.with(Properties.HORIZONTAL_FACING, dir);
				if (candidate.canPlaceAt(world, pos)) {
					return candidate;
				}
			}
		}
		return state;
	}

	/**
	 * Merges active directions from {@code existing} and {@code target} for multiface growth blocks,
	 * falling back to attaching onto an adjacent valid face if neither state specifies a face yet.
	 */
	public static BlockState mergeMultifaceStates(
		World world,
		BlockPos pos,
		BlockState existing,
		BlockState target,
		MultifaceGrowthBlock block
	) {
		BlockState merged = existing;
		for (Direction dir : MultifaceGrowthBlock.collectDirections(target)) {
			if (block.canGrowWithDirection(world, merged, pos, dir)) {
				BlockState withDir = block.withDirection(merged, world, pos, dir);
				if (withDir != null) {
					merged = withDir;
				}
			}
		}
		if (merged.equals(existing) && MultifaceGrowthBlock.collectDirections(target).isEmpty()) {
			return attachMultifaceToAnyValidFace(world, pos, merged, block);
		}
		return merged;
	}

	/**
	 * Attaches a {@link MultifaceGrowthBlock} to the first valid neighboring solid face at {@code pos}.
	 */
	public static BlockState attachMultifaceToAnyValidFace(World world, BlockPos pos, BlockState state, MultifaceGrowthBlock block) {
		if (world == null || pos == null || state == null || block == null) {
			return state;
		}
		for (Direction dir : Direction.values()) {
			if (block.canGrowWithDirection(world, state, pos, dir)) {
				BlockState attached = block.withDirection(state, world, pos, dir);
				if (attached != null) {
					return attached;
				}
			}
		}
		return state;
	}

	/**
	 * Attaches a {@link VineBlock} to a valid neighboring solid face (or copies horizontal faces from a vine above).
	 */
	public static BlockState attachVineToValidFace(World world, BlockPos pos, BlockState state) {
		if (world == null || pos == null || state == null || !(state.getBlock() instanceof VineBlock)) {
			return state;
		}
		BlockState result = state;
		for (Direction dir : Direction.Type.HORIZONTAL) {
			BooleanProperty prop = VineBlock.getFacingProperty(dir);
			if (prop != null && result.contains(prop) && !result.get(prop)
				&& VineBlock.shouldConnectTo(world, pos.offset(dir), dir)) {
				return result.with(prop, true);
			}
		}
		if (VineBlock.shouldConnectTo(world, pos.up(), Direction.UP) && result.contains(VineBlock.UP) && !result.get(VineBlock.UP)) {
			return result.with(VineBlock.UP, true);
		}
		BlockState above = world.getBlockState(pos.up());
		if (above.isOf(Blocks.VINE)) {
			for (Direction dir : Direction.Type.HORIZONTAL) {
				BooleanProperty prop = VineBlock.getFacingProperty(dir);
				if (prop != null && above.contains(prop) && above.get(prop) && result.contains(prop)) {
					result = result.with(prop, true);
				}
			}
		}
		return result;
	}

	/**
	 * Merges facing properties on {@link VineBlock}, attaching an additional valid face if {@code target} had none.
	 */
	public static BlockState mergeVineStates(World world, BlockPos pos, BlockState existing, BlockState target) {
		if (existing == null || target == null || !(existing.getBlock() instanceof VineBlock)) {
			return target;
		}
		BlockState merged = existing;
		for (Direction dir : Direction.values()) {
			if (dir == Direction.DOWN) continue;
			BooleanProperty prop = VineBlock.getFacingProperty(dir);
			if (prop != null && target.contains(prop) && target.get(prop) && merged.contains(prop)) {
				merged = merged.with(prop, true);
			}
		}
		if (merged.equals(existing) && countVineFaces(target) == 0) {
			return attachVineToValidFace(world, pos, merged);
		}
		return merged;
	}

	/**
	 * Returns true if {@code worldState} and {@code targetState} belong to the same vertical stem/tip plant
	 * family (Kelp, Twisting Vines, Weeping Vines, Cave Vines, Big Dripleaf).
	 */
	public static boolean isSameVerticalPlantFamily(BlockState worldState, BlockState targetState) {
		if (worldState == null || targetState == null) {
			return false;
		}
		Block wb = worldState.getBlock();
		Block tb = targetState.getBlock();
		try {
			return (isKelp(wb) && isKelp(tb))
				|| (isTwistingVine(wb) && isTwistingVine(tb))
				|| (isWeepingVine(wb) && isWeepingVine(tb))
				|| (isCaveVine(wb) && isCaveVine(tb))
				|| (isBigDripleaf(wb) && isBigDripleaf(tb));
		} catch (LinkageError ignored) {
			return false;
		}
	}

	private static boolean isKelp(Block block) {
		return block == Blocks.KELP || block == Blocks.KELP_PLANT;
	}

	private static boolean isTwistingVine(Block block) {
		return block == Blocks.TWISTING_VINES || block == Blocks.TWISTING_VINES_PLANT;
	}

	private static boolean isWeepingVine(Block block) {
		return block == Blocks.WEEPING_VINES || block == Blocks.WEEPING_VINES_PLANT;
	}

	private static boolean isCaveVine(Block block) {
		return block == Blocks.CAVE_VINES || block == Blocks.CAVE_VINES_PLANT;
	}

	private static boolean isBigDripleaf(Block block) {
		return block == Blocks.BIG_DRIPLEAF || block == Blocks.BIG_DRIPLEAF_STEM;
	}

	/**
	 * Returns true if {@code worldState} represents a stem/body block satisfying a tip block task
	 * (e.g., {@code KELP_PLANT} or {@code BIG_DRIPLEAF_STEM} exists because a higher segment was placed above it).
	 */
	public static boolean isStemSatisfyingTip(BlockState worldState, BlockState targetState) {
		if (!isSameVerticalPlantFamily(worldState, targetState)) {
			return false;
		}
		Block wb = worldState.getBlock();
		return !(wb instanceof AbstractPlantStemBlock) && !(wb instanceof BigDripleafBlock);
	}

	/**
	 * Updates adjacent vertical plant tips, rails, scaffolding distance, snowy soil below,
	 * big dripleaf stems, and pointed dripstone columns after placing a block at {@code pos}.
	 */
	public static void updateJoinedNeighbors(World world, BlockPos pos) {
		if (world == null || pos == null) {
			return;
		}
		for (Direction dir : Direction.values()) {
			BlockPos neighborPos = pos.offset(dir);
			BlockState neighborState = world.getBlockState(neighborPos);
			Block neighborBlock = neighborState.getBlock();
			if (neighborBlock instanceof AbstractRailBlock rail) {
				BlockState updated = new RailPlacementHelper(world, neighborPos, neighborState)
					.updateBlockState(world.isReceivingRedstonePower(neighborPos), false, neighborState.get(rail.getShapeProperty()))
					.getBlockState();
				if (!updated.equals(neighborState)) {
					world.setBlockState(neighborPos, updated, Block.NOTIFY_ALL);
				}
			} else if (neighborBlock instanceof AbstractPlantStemBlock
				|| neighborBlock instanceof BigDripleafBlock
				|| neighborBlock instanceof BigDripleafStemBlock
				|| neighborBlock instanceof ScaffoldingBlock
				|| (dir == Direction.DOWN && neighborBlock instanceof SnowyBlock)) {
				BlockState updated = Block.postProcessState(neighborState, world, neighborPos);
				if (!updated.equals(neighborState)) {
					world.setBlockState(neighborPos, updated, Block.NOTIFY_ALL);
				}
			}
		}
		updateDripstoneColumn(world, pos);
	}

	/**
	 * Updates thickness states along any pointed dripstone column above and below {@code pos}.
	 */
	public static void updateDripstoneColumn(World world, BlockPos pos) {
		if (world == null || pos == null) {
			return;
		}
		for (int step = 1; step <= 16; step++) {
			BlockPos above = pos.up(step);
			BlockState state = world.getBlockState(above);
			if (!(state.getBlock() instanceof PointedDripstoneBlock)) {
				break;
			}
			BlockState updated = Block.postProcessState(state, world, above);
			if (!updated.equals(state)) {
				world.setBlockState(above, updated, Block.NOTIFY_ALL);
			}
		}
		for (int step = 1; step <= 16; step++) {
			BlockPos below = pos.down(step);
			BlockState state = world.getBlockState(below);
			if (!(state.getBlock() instanceof PointedDripstoneBlock)) {
				break;
			}
			BlockState updated = Block.postProcessState(state, world, below);
			if (!updated.equals(state)) {
				world.setBlockState(below, updated, Block.NOTIFY_ALL);
			}
		}
	}
}
