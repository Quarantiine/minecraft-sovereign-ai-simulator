package com.example.client.renderer;

import com.example.item.custom.CommandScepterItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;

/**
 * Client-side singleton tracker for 3D area boundary selections in BUILD mode (AREA sub-mode).
 * Stores the two selected bounding corners (Pos1 and Pos2), computes 3D bounding dimensions and volume,
 * handles vertical height adjustments, and maintains synchronization with the held Command Scepter.
 */
public class ClientBuildCaptureTracker {

	public static final int MAX_DIMENSION = 64;
	public static final int MAX_HEIGHT = 96;
	public static final int MAX_VOLUME = 393216;

	private static BlockPos pos1 = null;
	private static BlockPos pos2 = null;
	private static BlockPos pos1Origin = null;
	private static Direction pos1Side = null;
	private static BlockPos pos2Origin = null;
	private static Direction pos2Side = null;
	private static Integer initialBaseY = null;
	private static net.minecraft.util.math.Direction facing = net.minecraft.util.math.Direction.NORTH;
	private static boolean customFacingSelected = false;
	private static boolean invertedHalf = false;
	private static net.minecraft.util.Identifier lastSelectedBlockId = net.minecraft.util.Identifier.of("minecraft", "stone_bricks");

	public static synchronized net.minecraft.util.Identifier getLastSelectedBlockId() {
		return lastSelectedBlockId;
	}

	public static synchronized void setLastSelectedBlockId(net.minecraft.util.Identifier id) {
		if (id != null) {
			lastSelectedBlockId = id;
		}
	}

	public static synchronized net.minecraft.util.math.Direction getFacing() {
		return facing;
	}

	public static synchronized boolean hasCustomFacing() {
		return customFacingSelected;
	}

	public static synchronized void setFacing(net.minecraft.util.math.Direction dir) {
		if (dir != null && dir.getAxis().isHorizontal()) {
			facing = dir;
			customFacingSelected = true;
		}
	}

	public static synchronized void setDefaultFacingIfUnset(net.minecraft.util.math.Direction dir) {
		if (!customFacingSelected && dir != null && dir.getAxis().isHorizontal()) {
			facing = dir;
		}
	}

	public static synchronized void cycleFacing() {
		facing = facing.rotateYClockwise();
		customFacingSelected = true;
	}

	public static synchronized boolean isInvertedHalf() {
		return invertedHalf;
	}

	public static synchronized void setInvertedHalf(boolean inverted) {
		invertedHalf = inverted;
	}

	public static synchronized void toggleInvertedHalf() {
		invertedHalf = !invertedHalf;
	}

	public static synchronized void setPos1(BlockPos pos) {
		pos1 = pos != null ? pos.toImmutable() : null;
		if (pos1 != null && pos2 != null) {
			initialBaseY = Math.min(pos1.getY(), pos2.getY());
		} else if (pos1 != null) {
			initialBaseY = pos1.getY();
		} else if (pos2 == null) {
			initialBaseY = null;
		}
		syncWithHeldScepter();
	}

	public static synchronized BlockPos getPos1() {
		return pos1;
	}

	public static synchronized void setPos2(BlockPos pos) {
		pos2 = pos != null ? pos.toImmutable() : null;
		if (pos1 != null && pos2 != null) {
			initialBaseY = Math.min(pos1.getY(), pos2.getY());
		} else if (pos2 != null) {
			initialBaseY = pos2.getY();
		} else if (pos1 == null) {
			initialBaseY = null;
		}
		syncWithHeldScepter();
	}

	public static synchronized BlockPos getPos2() {
		return pos2;
	}

	public static synchronized void setCorners(BlockPos p1, BlockPos p2) {
		pos1 = p1 != null ? p1.toImmutable() : null;
		pos2 = p2 != null ? p2.toImmutable() : null;
		if (p1 != null && p2 != null) {
			initialBaseY = Math.min(p1.getY(), p2.getY());
		} else if (p1 != null) {
			initialBaseY = p1.getY();
		} else if (p2 != null) {
			initialBaseY = p2.getY();
		} else {
			initialBaseY = null;
		}
		syncWithHeldScepter();
	}

	public static synchronized void clear() {
		pos1 = null;
		pos2 = null;
		pos1Origin = null;
		pos1Side = null;
		pos2Origin = null;
		pos2Side = null;
		initialBaseY = null;
		customFacingSelected = false;
		try {
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc != null && mc.player != null) {
				ItemStack held = CommandScepterItem.getHeldScepter(mc.player);
				if (!held.isEmpty()) {
					CommandScepterItem.clearBuildCorners(held);
				}
			}
		} catch (Throwable ignored) {
			// Headless / mock environment safety
		}
	}

	public static synchronized boolean hasPos1() {
		return pos1 != null;
	}

	public static synchronized boolean hasPos2() {
		return pos2 != null;
	}

	public static synchronized boolean hasCompleteSelection() {
		return pos1 != null && pos2 != null;
	}

	public static synchronized void recordCornerClickOrigin(int step, BlockPos clickedBlock, Direction clickedSide) {
		if (step == 1) {
			pos1Origin = clickedBlock != null ? clickedBlock.toImmutable() : null;
			pos1Side = clickedSide;
			pos2Origin = null;
			pos2Side = null;
		} else if (step == 2) {
			pos2Origin = clickedBlock != null ? clickedBlock.toImmutable() : null;
			pos2Side = clickedSide;
		}
	}

	/**
	 * Re-evaluates active {@code Pos1}/{@code Pos2} corners after picking a different fill block in
	 * {@link com.example.client.gui.BuildAreaConfirmModalScreen} so half-slabs, stackable blocks,
	 * and floating selections over existing open {@code BOTTOM} slabs snap seamlessly into place.
	 */
	public static synchronized boolean reEvaluateCornersForSelectedBlock(net.minecraft.world.World world, net.minecraft.block.Block fillBlock) {
		return reEvaluateCornersForSelectedBlock(world, fillBlock, isInvertedHalf());
	}

	/**
	 * Re-evaluates active {@code Pos1}/{@code Pos2} corners after picking a different fill block in
	 * {@link com.example.client.gui.BuildAreaConfirmModalScreen} so half-slabs, stackable blocks,
	 * and floating selections over existing open {@code BOTTOM} slabs snap seamlessly into place
	 * without overriding explicit height adjustments or nudges.
	 */
	public static synchronized boolean reEvaluateCornersForSelectedBlock(net.minecraft.world.World world, net.minecraft.block.Block fillBlock, boolean isTopHalfTarget) {
		if (world == null || fillBlock == null) {
			return false;
		}
		boolean changed = false;
		BlockPos newP1 = pos1;
		BlockPos newP2 = pos2;
		if (pos1Origin != null) {
			BlockPos resolved1 = com.example.blueprint.BlockJoiningHelper.resolveBuildAreaClickPos(world, pos1Origin, pos1Side, fillBlock);
			if (resolved1 != null && !resolved1.equals(newP1)) {
				newP1 = resolved1.toImmutable();
				changed = true;
			}
		}
		if (pos2Origin != null) {
			BlockPos resolved2 = com.example.blueprint.BlockJoiningHelper.resolveBuildAreaClickPos(world, pos2Origin, pos2Side, fillBlock);
			if (resolved2 != null && !resolved2.equals(newP2)) {
				newP2 = resolved2.toImmutable();
				changed = true;
			}
		}
		if (newP1 != null && newP2 != null
			&& com.example.blueprint.BlockJoiningHelper.canSnapFloatingAreaBoxOntoBottomSlabs(world, newP1, newP2, fillBlock, isTopHalfTarget)) {
			newP1 = newP1.down();
			newP2 = newP2.down();
			pos1Origin = null;
			pos1Side = null;
			pos2Origin = null;
			pos2Side = null;
			changed = true;
		}
		if (changed) {
			setCorners(newP1, newP2);
		}
		return changed;
	}

	/**
	 * Sequentially advances corner selection with a left-click:
	 * - If Pos1 is null or if both Pos1 and Pos2 are already set, assigns Pos1 = pos and clears Pos2 (returns 1).
	 * - If Pos1 is present and Pos2 is null, assigns Pos2 = pos to complete the volume (returns 2).
	 *
	 * @param pos The clicked block position.
	 * @return 1 if Pos1 was set, 2 if Pos2 was set, or 0 if pos is null.
	 */
	public static synchronized int stepCorner(BlockPos pos) {
		if (pos == null) return 0;
		if (pos1 == null) {
			initDefaultFacingFromClient();
			pos1 = pos.toImmutable();
			pos2 = null;
			initialBaseY = pos.getY();
			syncWithHeldScepter();
			return 1;
		} else if (pos2 == null) {
			pos2 = pos.toImmutable();
			initialBaseY = Math.min(pos1.getY(), pos2.getY());
			syncWithHeldScepter();
			return 2;
		} else {
			// Duplicate click guard
			if (pos.equals(pos2)) {
				return 2;
			}
			// Restart cycle at Pos1
			initDefaultFacingFromClient();
			pos1 = pos.toImmutable();
			pos2 = null;
			initialBaseY = pos.getY();
			syncWithHeldScepter();
			return 1;
		}
	}

	private static void initDefaultFacingFromClient() {
		if (customFacingSelected) return;
		try {
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc != null && mc.player != null) {
				Direction look = mc.player.getHorizontalFacing();
				if (look != null && look.getAxis().isHorizontal()) {
					facing = look;
				}
			}
		} catch (Throwable ignored) {
			// Headless test environment safety
		}
	}

	public static synchronized int getSizeX() {
		if (pos1 == null || pos2 == null) return 0;
		return Math.abs(pos1.getX() - pos2.getX()) + 1;
	}

	public static synchronized int getSizeY() {
		if (pos1 == null || pos2 == null) return 0;
		return Math.abs(pos1.getY() - pos2.getY()) + 1;
	}

	public static synchronized int getSizeZ() {
		if (pos1 == null || pos2 == null) return 0;
		return Math.abs(pos1.getZ() - pos2.getZ()) + 1;
	}

	public static synchronized int getDimensionX() {
		return getSizeX();
	}

	public static synchronized int getDimensionY() {
		return getSizeY();
	}

	public static synchronized int getDimensionZ() {
		return getSizeZ();
	}

	public static synchronized long getVolume() {
		if (pos1 == null || pos2 == null) return 0L;
		return (long) getSizeX() * getSizeY() * getSizeZ();
	}

	public static synchronized boolean isValidGeometry() {
		if (pos1 == null || pos2 == null) return false;
		return AreaSelectionHeightHelper.isWithinConfiguredAreaLimits(getSizeX(), getSizeY(), getSizeZ(), getVolume());
	}

	public static synchronized BlockBox getBlockBox() {
		if (pos1 == null || pos2 == null) return null;
		return new BlockBox(
			Math.min(pos1.getX(), pos2.getX()),
			Math.min(pos1.getY(), pos2.getY()),
			Math.min(pos1.getZ(), pos2.getZ()),
			Math.max(pos1.getX(), pos2.getX()),
			Math.max(pos1.getY(), pos2.getY()),
			Math.max(pos1.getZ(), pos2.getZ())
		);
	}

	public static synchronized Box getBox() {
		if (pos1 == null || pos2 == null) return null;
		return new Box(
			Math.min(pos1.getX(), pos2.getX()),
			Math.min(pos1.getY(), pos2.getY()),
			Math.min(pos1.getZ(), pos2.getZ()),
			Math.max(pos1.getX(), pos2.getX()) + 1.0D,
			Math.max(pos1.getY(), pos2.getY()) + 1.0D,
			Math.max(pos1.getZ(), pos2.getZ()) + 1.0D
		);
	}

	public static synchronized String getDimensionString() {
		if (!hasCompleteSelection()) {
			return "Incomplete Selection";
		}
		return getSizeX() + "x" + getSizeY() + "x" + getSizeZ() + " (" + getVolume() + "b)";
	}

	public static synchronized int getInitialBaseY() {
		if (initialBaseY != null) {
			return initialBaseY;
		}
		if (pos1 != null && pos2 != null) {
			return Math.min(pos1.getY(), pos2.getY());
		}
		if (pos1 != null) {
			return pos1.getY();
		}
		if (pos2 != null) {
			return pos2.getY();
		}
		return 64;
	}

	public static synchronized boolean isUnderground() {
		if (pos1 == null || pos2 == null) return false;
		int baseY = getInitialBaseY();
		int minY = Math.min(pos1.getY(), pos2.getY());
		int maxY = Math.max(pos1.getY(), pos2.getY());
		return minY < baseY && maxY <= baseY;
	}

	public static synchronized int getUndergroundDepth() {
		if (!isUnderground()) return 0;
		return getInitialBaseY() - Math.min(pos1.getY(), pos2.getY());
	}

	/**
	 * Adjusts the vertical bounds of the current build selection box by {@code delta} blocks.
	 * Unified bi-directional control:
	 * - Above the baseline surface layer: delta expands upward (+delta) or shrinks downward (-delta).
	 * - At baseline surface layer (height 1): decreasing past 1 drops the top plane once onto
	 *   the block layer beneath ({@code baseY - 1}) so players can cleanly replace the top layer.
	 * - Below baseline surface layer: delta expands the bottom deeper (-delta) or shrinks back up (+delta).
	 *
	 * @param delta Number of blocks to adjust (+1, +5, -1, -5).
	 * @return The new height in blocks (getSizeY()).
	 */
	public static synchronized int adjustHeight(int delta) {
		hydrateFromHeldScepterIfEmpty();
		if (pos1 == null && pos2 == null) {
			return 0;
		}

		int baseY = getInitialBaseY();
		AreaSelectionHeightHelper.CornerPair adjusted = AreaSelectionHeightHelper.adjustHeight(
			pos1,
			pos2,
			baseY,
			delta,
			MAX_HEIGHT
		);
		pos1 = adjusted.pos1();
		pos2 = adjusted.pos2();
		pos1Origin = null;
		pos1Side = null;
		pos2Origin = null;
		pos2Side = null;

		syncWithHeldScepter();
		return getSizeY();
	}

	/**
	 * Explicitly sets the height of the current build selection box to {@code targetHeight} blocks.
	 * Clamps height to between 1 and MAX_HEIGHT (96).
	 *
	 * @param targetHeight Desired height in blocks.
	 * @return The resulting height in blocks (getSizeY()).
	 */
	public static synchronized int setHeight(int targetHeight) {
		hydrateFromHeldScepterIfEmpty();
		if (pos1 == null || pos2 == null) return 0;

		AreaSelectionHeightHelper.CornerPair adjusted = AreaSelectionHeightHelper.setHeight(
			pos1,
			pos2,
			getInitialBaseY(),
			targetHeight,
			MAX_HEIGHT
		);
		pos1 = adjusted.pos1();
		pos2 = adjusted.pos2();
		pos1Origin = null;
		pos1Side = null;
		pos2Origin = null;
		pos2Side = null;

		syncWithHeldScepter();
		return getSizeY();
	}

	/**
	 * Translates both Build Area bounding corners together in facing-relative XZ (or vertical Y
	 * when {@code verticalModifierDown} is true), keeping {@code initialBaseY} aligned.
	 */
	public static synchronized boolean nudgeBoxRelative(
		Direction cameraFacing,
		ClientStagedBlueprintTracker.NudgeKey key,
		boolean verticalModifierDown,
		int worldMinY,
		int worldMaxY
	) {
		hydrateFromHeldScepterIfEmpty();
		if (!hasCompleteSelection()) {
			return false;
		}
		int oldY = pos1.getY();
		AreaSelectionHeightHelper.CornerPair shifted = AreaSelectionHeightHelper.nudgeCornersRelative(
			pos1,
			pos2,
			cameraFacing,
			key,
			verticalModifierDown,
			worldMinY,
			worldMaxY
		);
		if (shifted == null) {
			return false;
		}
		int dy = shifted.pos1().getY() - oldY;
		pos1 = shifted.pos1();
		pos2 = shifted.pos2();
		pos1Origin = null;
		pos1Side = null;
		pos2Origin = null;
		pos2Side = null;
		if (initialBaseY != null && dy != 0) {
			initialBaseY += dy;
		}
		syncWithHeldScepter();
		return true;
	}

	private static void hydrateFromHeldScepterIfEmpty() {
		if (pos1 != null || pos2 != null) {
			return;
		}
		try {
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc != null && mc.player != null) {
				ItemStack held = CommandScepterItem.getHeldScepter(mc.player);
				if (!held.isEmpty()) {
					BlockPos p1 = CommandScepterItem.getBuildPos1(held);
					BlockPos p2 = CommandScepterItem.getBuildPos2(held);
					if (p1 != null || p2 != null) {
						pos1 = p1 != null ? p1.toImmutable() : null;
						pos2 = p2 != null ? p2.toImmutable() : null;
						initialBaseY = (pos1 != null && pos2 != null)
							? Math.min(pos1.getY(), pos2.getY())
							: (pos1 != null ? pos1.getY() : pos2.getY());
					}
				}
			}
		} catch (Throwable ignored) {
		}
	}

	private static void syncWithHeldScepter() {
		try {
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc != null && mc.player != null) {
				ItemStack held = CommandScepterItem.getHeldScepter(mc.player);
				if (!held.isEmpty()) {
					CommandScepterItem.setBuildCorners(held, pos1, pos2);
				}
			}
		} catch (Throwable ignored) {
			// Headless / mock environment safety
		}
	}
}
