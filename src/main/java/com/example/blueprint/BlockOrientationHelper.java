package com.example.blueprint;

import net.minecraft.block.BlockState;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.enums.BlockFace;
import net.minecraft.block.enums.BlockHalf;
import net.minecraft.block.enums.SlabType;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.Direction;

/**
 * Utility helper for managing directional block orientation (Facing, Half, Axis)
 * during Area Fill construction and procedural blueprint synthesis.
 */
public final class BlockOrientationHelper {

	private BlockOrientationHelper() {}

	/**
	 * Determines if the block state possesses directional properties (Facing, Axis, Half, SlabType).
	 */
	public static boolean hasOrientation(BlockState state) {
		if (state == null) return false;
		return state.contains(Properties.HORIZONTAL_FACING)
			|| state.contains(Properties.FACING)
			|| state.contains(Properties.AXIS)
			|| state.contains(Properties.BLOCK_HALF)
			|| state.contains(Properties.SLAB_TYPE)
			|| state.contains(Properties.HANGING)
			|| state.contains(Properties.BLOCK_FACE)
			|| state.contains(Properties.VERTICAL_DIRECTION);
	}

	/**
	 * Determines if the block state possesses horizontal or 6-way facing or axis alignment.
	 */
	public static boolean hasFacing(BlockState state) {
		if (state == null) return false;
		return state.contains(Properties.HORIZONTAL_FACING)
			|| state.contains(Properties.FACING)
			|| state.contains(Properties.AXIS);
	}

	/**
	 * Determines if the block state possesses a vertical half/level property (Stairs, Slabs, Trapdoors)
	 * or vertical/horizontal axis toggle (Pillars, Logs).
	 */
	public static boolean hasHalf(BlockState state) {
		if (state == null) return false;
		return state.contains(Properties.BLOCK_HALF)
			|| state.contains(Properties.SLAB_TYPE)
			|| state.contains(Properties.HANGING)
			|| state.contains(Properties.BLOCK_FACE)
			|| state.contains(Properties.VERTICAL_DIRECTION)
			|| isPillar(state);
	}

	/**
	 * Checks if the block is a Stairs block.
	 */
	public static boolean isStairs(BlockState state) {
		return state != null && state.getBlock() instanceof StairsBlock;
	}

	/**
	 * Checks if the block is a Slab block.
	 */
	public static boolean isSlab(BlockState state) {
		return state != null && state.getBlock() instanceof SlabBlock;
	}

	/**
	 * Checks if the block is a Pillar / Log / Basalt block with directional Axis.
	 */
	public static boolean isPillar(BlockState state) {
		return state != null && state.contains(Properties.AXIS) && !state.contains(Properties.HORIZONTAL_FACING);
	}

	/**
	 * Returns a UTF-8 directional arrow symbol for a horizontal direction.
	 */
	public static String getDirectionArrow(Direction dir) {
		if (dir == Direction.EAST) return "➡";
		if (dir == Direction.SOUTH) return "⬇";
		if (dir == Direction.WEST) return "⬅";
		if (dir == Direction.UP) return "▲";
		if (dir == Direction.DOWN) return "▼";
		return "⬆";
	}

	/**
	 * Applies the given facing direction and vertical half state to a target BlockState.
	 *
	 * @param state        The source block state.
	 * @param facing       The desired horizontal or general facing.
	 * @param invertedHalf Whether to invert the block half (Top for stairs/slabs, Bottom otherwise) or horizontal axis for pillars.
	 * @return The updated BlockState with directional properties applied.
	 */
	public static BlockState applyOrientation(BlockState state, Direction facing, boolean invertedHalf) {
		if (state == null) {
			return null;
		}
		BlockState result = state;

		// 1. Horizontal Facing (Stairs, Chests, Furnaces, Glazed Terracotta, Pumpkins, Trapdoors, Observers)
		if (result.contains(Properties.HORIZONTAL_FACING)) {
			Direction hFacing = (facing != null && facing.getAxis().isHorizontal()) ? facing : Direction.NORTH;
			result = result.with(Properties.HORIZONTAL_FACING, hFacing);
		} else if (result.contains(Properties.FACING)) {
			// 6-way facing (Pistons, Dispensers, Droppers)
			Direction f = facing != null ? facing : Direction.NORTH;
			result = result.with(Properties.FACING, f);
		}

		// 2. Axis for Pillars / Logs / Basalt (only if block does not have horizontal facing)
		if (result.contains(Properties.AXIS) && !result.contains(Properties.HORIZONTAL_FACING)) {
			Direction.Axis axis;
			if (!invertedHalf) {
				// Default: Vertical (Upright) pillar / log
				axis = Direction.Axis.Y;
			} else {
				// Inverted: Horizontal beam aligned with chosen facing
				if (facing != null && facing.getAxis() == Direction.Axis.X) {
					axis = Direction.Axis.X;
				} else {
					axis = Direction.Axis.Z;
				}
			}
			result = result.with(Properties.AXIS, axis);
		}

		// 3. Block Half (Stairs, Trapdoors)
		if (result.contains(Properties.BLOCK_HALF)) {
			result = result.with(Properties.BLOCK_HALF, invertedHalf ? BlockHalf.TOP : BlockHalf.BOTTOM);
		}

		// 4. Slab Type (Slabs)
		if (result.contains(Properties.SLAB_TYPE)) {
			result = result.with(Properties.SLAB_TYPE, invertedHalf ? SlabType.TOP : SlabType.BOTTOM);
		}

		// 5. Hanging state (Lanterns, Hanging Signs)
		if (result.contains(Properties.HANGING)) {
			result = result.with(Properties.HANGING, invertedHalf);
		}

		// 6. Block Face / Attachment (Buttons, Levers, Grindstones)
		if (result.contains(Properties.BLOCK_FACE)) {
			result = result.with(Properties.BLOCK_FACE, invertedHalf ? BlockFace.CEILING : BlockFace.FLOOR);
		}

		// 7. Vertical Direction (Pointed Dripstone, etc.)
		if (result.contains(Properties.VERTICAL_DIRECTION)) {
			result = result.with(Properties.VERTICAL_DIRECTION, invertedHalf ? Direction.DOWN : Direction.UP);
		}

		return result;
	}

	/**
	 * For Stairs, Minecraft's {@code HORIZONTAL_FACING} points toward the high back wall (climb direction),
	 * while the low open steps players walk onto face the opposite direction.
	 */
	public static Direction getEffectiveFrontDirection(BlockState state, Direction blockFacing) {
		return getEffectiveFrontDirection(isStairs(state), blockFacing);
	}

	public static Direction getEffectiveFrontDirection(boolean stairs, Direction blockFacing) {
		Direction f = (blockFacing != null && blockFacing.getAxis().isHorizontal()) ? blockFacing : Direction.NORTH;
		return stairs ? f.getOpposite() : f;
	}

	/**
	 * Formats a capitalized compass name ("North", "East", "South", "West").
	 */
	public static String formatCardinalName(Direction dir) {
		if (dir == null) return "North";
		String raw = dir.asString();
		return Character.toUpperCase(raw.charAt(0)) + raw.substring(1);
	}

	/**
	 * Returns a short single-letter cardinal code ("N", "E", "S", "W").
	 */
	public static String getShortCardinal(Direction dir) {
		if (dir == Direction.EAST) return "E";
		if (dir == Direction.SOUTH) return "S";
		if (dir == Direction.WEST) return "W";
		return "N";
	}

	/**
	 * Returns a plain-English player-relative label ("Away", "Toward You", "Left", "Right")
	 * comparing a target world direction against the player's current horizontal gaze.
	 */
	public static String getRelativeDirectionLabel(Direction worldDir, Direction playerLook) {
		if (worldDir == null || !worldDir.getAxis().isHorizontal()
				|| playerLook == null || !playerLook.getAxis().isHorizontal()) {
			return formatCardinalName(worldDir);
		}
		if (worldDir == playerLook) return "Away";
		if (worldDir == playerLook.getOpposite()) return "Toward You";
		if (worldDir == playerLook.rotateYClockwise()) return "Right";
		if (worldDir == playerLook.rotateYCounterclockwise()) return "Left";
		return formatCardinalName(worldDir);
	}

	/**
	 * Short relative token suitable for compact buttons ("You", "Away", "Left", "Right").
	 */
	public static String getShortRelativeLabel(Direction worldDir, Direction playerLook) {
		String rel = getRelativeDirectionLabel(worldDir, playerLook);
		return "Toward You".equals(rel) ? "You" : rel;
	}

	/**
	 * Builds the compact orientation button text showing user-facing block direction
	 * ("Steps->You (S)" for Stairs, "Front->You (S)" for Chests/Furnaces/Pistons, etc.).
	 */
	public static String formatFacingButtonLabel(BlockState state, Direction blockFacing, Direction playerLook) {
		return formatFacingButtonLabel(isStairs(state), blockFacing, playerLook);
	}

	public static String formatFacingButtonLabel(boolean stairs, Direction blockFacing, Direction playerLook) {
		Direction front = getEffectiveFrontDirection(stairs, blockFacing);
		String prefix = stairs ? "Steps→" : "Front→";
		if (playerLook != null && playerLook.getAxis().isHorizontal()) {
			return prefix + getShortRelativeLabel(front, playerLook) + " (" + getShortCardinal(front) + ")";
		}
		return prefix + formatCardinalName(front);
	}

	/**
	 * Builds the clear in-world actionbar / modal explanation for the current AREA orientation.
	 */
	public static String formatOrientationSummaryLine(
		BlockState state,
		Direction blockFacing,
		boolean invertedHalf,
		Direction playerLook
	) {
		return formatOrientationSummaryLine(
			isStairs(state),
			isSlab(state),
			isPillar(state),
			hasFacing(state),
			hasHalf(state),
			blockFacing,
			invertedHalf,
			playerLook
		);
	}

	public static String formatOrientationSummaryLine(
		boolean stairs,
		boolean slab,
		boolean pillar,
		boolean facingCapable,
		boolean halfCapable,
		Direction blockFacing,
		boolean invertedHalf,
		Direction playerLook
	) {
		Direction facing = (blockFacing != null && blockFacing.getAxis().isHorizontal()) ? blockFacing : Direction.NORTH;
		if (stairs) {
			Direction stepsDir = facing.getOpposite();
			String stepsRel = getRelativeDirectionLabel(stepsDir, playerLook);
			String climbRel = getRelativeDirectionLabel(facing, playerLook);
			String halfTxt = invertedHalf ? "Upside-Down" : "Normal";
			return "§aSteps face §f" + stepsRel + " (" + getShortCardinal(stepsDir) + ")"
				+ " §8• §7Walk up §f" + climbRel + " (" + getShortCardinal(facing) + ") §8[" + halfTxt + "]";
		}
		if (pillar) {
			if (!invertedHalf) {
				return "§eOrientation: §fVertical Pillar (Standing Upright)";
			}
			String axisName = (facing.getAxis() == Direction.Axis.X) ? "East–West (X)" : "North–South (Z)";
			return "§eOrientation: §fHorizontal Beam §8(" + axisName + ")";
		}
		if (slab) {
			return "§eOrientation: §f" + (invertedHalf ? "Top Half Slab (Upper)" : "Bottom Half Slab (Lower)");
		}
		if (facingCapable) {
			String frontRel = getRelativeDirectionLabel(facing, playerLook);
			return "§aFront faces §f" + frontRel + " §7(" + formatCardinalName(facing) + ")";
		}
		if (halfCapable) {
			return "§ePlacement: §f" + (invertedHalf ? "Top / Ceiling" : "Bottom / Floor");
		}
		return "";
	}
}
