package com.example.client.renderer;

import com.example.component.BuildingMode;
import com.example.component.CommandMode;
import com.example.item.custom.CommandScepterItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3i;

/**
 * Tracks a two-step client-side staged blueprint preview in {@code BUILD -> BLUEPRINT} mode.
 *
 * <p>First right-click stages/locks the blueprint at an initial ground anchor so the player can
 * nudge it cleanly along cardinal axes (relative to camera horizontal facing, plus {@code Cmd + Up/Down}
 * on macOS or {@code Ctrl + Up/Down} on Windows/Linux for vertical Y adjustments), rotate with {@code R}, cancel with {@code Esc},
 * or right-click a second time to confirm and dispatch construction at the final nudged position.</p>
 */
public final class ClientStagedBlueprintTracker {

	/**
	 * Arrow-key directions supported while a blueprint is staged.
	 */
	public enum NudgeKey {
		UP,
		DOWN,
		LEFT,
		RIGHT
	}

	/** Matches {@code ModNetworking.handleAnchorConstruction} 128-block radius guard with a 2-block safety buffer. */
	public static final double MAX_CONFIRM_DISTANCE = 126.0D;
	public static final int MAX_AXIS_OFFSET = 128;

	private static volatile boolean staged = false;
	private static volatile String stagedBlueprintId = "";
	private static volatile BlockPos baseAnchorPos = null;
	private static volatile String stagedDimensionKey = "";
	private static volatile int offsetX = 0;
	private static volatile int offsetY = 0;
	private static volatile int offsetZ = 0;
	private static volatile long stagedTimestampMs = 0L;
	private static volatile boolean awaitingReleaseAfterStage = false;

	private ClientStagedBlueprintTracker() {
	}

	/**
	 * Stages the given blueprint at {@code anchorPos} and resets nudge offsets to zero.
	 */
	public static void stage(String blueprintId, BlockPos anchorPos, String dimensionKey) {
		if (blueprintId == null || blueprintId.isBlank() || anchorPos == null) {
			return;
		}
		stagedBlueprintId = blueprintId;
		baseAnchorPos = anchorPos.toImmutable();
		stagedDimensionKey = dimensionKey != null ? dimensionKey : "";
		offsetX = 0;
		offsetY = 0;
		offsetZ = 0;
		stagedTimestampMs = System.currentTimeMillis();
		awaitingReleaseAfterStage = true;
		staged = true;
	}

	public static void clear() {
		staged = false;
		stagedBlueprintId = "";
		baseAnchorPos = null;
		stagedDimensionKey = "";
		offsetX = 0;
		offsetY = 0;
		offsetZ = 0;
		stagedTimestampMs = 0L;
		awaitingReleaseAfterStage = false;
	}

	public static boolean isStaged() {
		return staged && baseAnchorPos != null && !stagedBlueprintId.isBlank();
	}

	public static String getStagedBlueprintId() {
		return stagedBlueprintId;
	}

	public static BlockPos getBaseAnchorPos() {
		return baseAnchorPos;
	}

	public static int getOffsetX() {
		return offsetX;
	}

	public static int getOffsetY() {
		return offsetY;
	}

	public static int getOffsetZ() {
		return offsetZ;
	}

	public static long getStagedTimestampMs() {
		return stagedTimestampMs;
	}

	/**
	 * Returns {@code true} until the right-mouse button has been released after staging,
	 * preventing a held click from unintentionally firing confirmation immediately.
	 */
	public static boolean isAwaitingReleaseAfterStage() {
		return awaitingReleaseAfterStage;
	}

	/**
	 * Clears the post-stage button-release guard (called when the use key is released or in tests).
	 */
	public static void markUseKeyReleased() {
		awaitingReleaseAfterStage = false;
	}

	public static BlockPos getEffectiveAnchorPos() {
		if (!isStaged()) {
			return null;
		}
		return baseAnchorPos.add(offsetX, offsetY, offsetZ);
	}

	/**
	 * Validates that staging still matches the player's currently held scepter, mode, dimension,
	 * alive/non-spectator state, and existing blueprint entry, while updating the post-stage
	 * button-release guard. Automatically clears stale state if invalidated.
	 */
	public static boolean validateOrClear(MinecraftClient client) {
		if (!isStaged()) {
			return false;
		}
		if (client == null || client.player == null || client.world == null
			|| !client.player.isAlive() || client.player.isSpectator()) {
			clear();
			return false;
		}
		if (awaitingReleaseAfterStage && client.options != null && !client.options.useKey.isPressed()) {
			awaitingReleaseAfterStage = false;
		}
		String currentDim = client.world.getRegistryKey().getValue().toString();
		if (!stagedDimensionKey.isEmpty() && !stagedDimensionKey.equals(currentDim)) {
			clear();
			return false;
		}
		if (com.example.blueprint.BlueprintRegistry.get(stagedBlueprintId)
			.filter(bp -> bp.getBlockCount() > 0)
			.isEmpty()) {
			clear();
			return false;
		}
		if (!isMatchingScepterState(client.player)) {
			clear();
			return false;
		}
		return true;
	}

	/**
	 * Returns {@code true} if staging is active and matches the player's currently held scepter in
	 * {@code BUILD -> BLUEPRINT} mode with the same selected blueprint ID.
	 */
	public static boolean isActiveForPlayer(PlayerEntity player) {
		if (!isStaged() || player == null) {
			return false;
		}
		return isMatchingScepterState(player);
	}

	private static boolean isMatchingScepterState(PlayerEntity player) {
		ItemStack scepterStack = CommandScepterItem.getHeldScepter(player);
		if (scepterStack.isEmpty()) {
			return false;
		}
		if (CommandScepterItem.getMode(scepterStack) != CommandMode.BUILD) {
			return false;
		}
		if (CommandScepterItem.getBuildingMode(scepterStack) != BuildingMode.BLUEPRINT) {
			return false;
		}
		String heldBlueprintId = CommandScepterItem.getBlueprintId(scepterStack);
		return stagedBlueprintId.equalsIgnoreCase(heldBlueprintId);
	}

	/**
	 * Pure direction solver mapping an arrow key (+ optional {@code Cmd}/{@code Ctrl} vertical modifier) and the viewer's
	 * horizontal cardinal facing into an integer block-step delta.
	 *
	 * <ul>
	 *   <li>{@code Cmd/Ctrl + UP / DOWN}: {@code +Y / -Y}</li>
	 *   <li>{@code UP / DOWN}: forward / backward along {@code facing}</li>
	 *   <li>{@code LEFT / RIGHT}: left / right strafe perpendicular to {@code facing}</li>
	 * </ul>
	 */
	public static Vec3i computeRelativeNudge(Direction cameraHorizontalFacing, NudgeKey key, boolean verticalModifierDown) {
		if (key == null) {
			return Vec3i.ZERO;
		}
		if (verticalModifierDown && key == NudgeKey.UP) {
			return new Vec3i(0, 1, 0);
		}
		if (verticalModifierDown && key == NudgeKey.DOWN) {
			return new Vec3i(0, -1, 0);
		}
		Direction facing = (cameraHorizontalFacing != null && cameraHorizontalFacing.getAxis().isHorizontal())
			? cameraHorizontalFacing
			: Direction.NORTH;
		Direction stepDir = switch (key) {
			case UP -> facing;
			case DOWN -> facing.getOpposite();
			case RIGHT -> facing.rotateYClockwise();
			case LEFT -> facing.rotateYCounterclockwise();
		};
		return stepDir.getVector();
	}

	/**
	 * Applies a relative nudge to the staged anchor, clamping to world height bounds, axis limits,
	 * and the server construction confirmation distance radius.
	 *
	 * @return {@code true} if the staged position changed, {@code false} if blocked by bounds or not staged.
	 */
	public static boolean nudgeRelative(
		Direction cameraHorizontalFacing,
		NudgeKey key,
		boolean verticalModifierDown,
		int minWorldY,
		int maxWorldY,
		double playerX,
		double playerY,
		double playerZ,
		boolean enforcePlayerDistance
	) {
		if (!isStaged()) {
			return false;
		}
		Vec3i delta = computeRelativeNudge(cameraHorizontalFacing, key, verticalModifierDown);
		if (delta.equals(Vec3i.ZERO)) {
			return false;
		}

		int nextOffsetX = offsetX + delta.getX();
		int nextOffsetY = offsetY + delta.getY();
		int nextOffsetZ = offsetZ + delta.getZ();

		if (Math.abs(nextOffsetX) > MAX_AXIS_OFFSET
			|| Math.abs(nextOffsetY) > MAX_AXIS_OFFSET
			|| Math.abs(nextOffsetZ) > MAX_AXIS_OFFSET) {
			return false;
		}

		BlockPos candidate = baseAnchorPos.add(nextOffsetX, nextOffsetY, nextOffsetZ);
		if (candidate.getY() < minWorldY || candidate.getY() > maxWorldY) {
			return false;
		}

		if (enforcePlayerDistance) {
			BlockPos current = getEffectiveAnchorPos();
			double currentDistSq = distSq(current, playerX, playerY, playerZ);
			double nextDistSq = distSq(candidate, playerX, playerY, playerZ);
			double maxDistSq = MAX_CONFIRM_DISTANCE * MAX_CONFIRM_DISTANCE;
			// Prevent nudging further out past the server confirm limit, while still letting a distant anchor step inward.
			if (nextDistSq > maxDistSq && nextDistSq >= currentDistSq) {
				return false;
			}
		}

		offsetX = nextOffsetX;
		offsetY = nextOffsetY;
		offsetZ = nextOffsetZ;
		return true;
	}

	private static double distSq(BlockPos pos, double x, double y, double z) {
		double dx = (pos.getX() + 0.5D) - x;
		double dy = (pos.getY() + 0.5D) - y;
		double dz = (pos.getZ() + 0.5D) - z;
		return dx * dx + dy * dy + dz * dz;
	}
}
