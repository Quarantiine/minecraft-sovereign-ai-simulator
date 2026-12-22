package com.example.mixin.client;

import com.example.client.ExampleModClient;
import com.example.client.renderer.ClientBarrierTracker;
import com.example.client.renderer.ClientBlueprintGridConfig;
import com.example.client.renderer.ClientBuildCaptureTracker;
import com.example.client.renderer.ClientDesignCaptureTracker;
import com.example.client.renderer.ClientMiningCaptureTracker;
import com.example.client.renderer.ClientPatrolRouteTracker;
import com.example.client.renderer.ClientStagedBlueprintTracker;
import com.example.component.BuildingMode;
import com.example.component.CommandMode;
import com.example.component.MiningMode;
import com.example.item.custom.CommandScepterItem;
import net.minecraft.client.Keyboard;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.InputUtil;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Handles client-side keyboard shortcuts:
 * <ul>
 *   <li>{@code Cmd + G} (macOS) / {@code Ctrl + G} (Windows/Linux): Toggle active minion-built blueprint ghost grid visibility.</li>
 *   <li>Staged blueprint controls in {@code BUILD -> BLUEPRINT}: {@code ESC} cancellation and facing-relative arrow-key nudging
 *       (with {@code Cmd/Ctrl + ↑/↓} for vertical Y adjustments).</li>
 * </ul>
 */
@Mixin(Keyboard.class)
public class KeyboardMixin {

	@Inject(method = "onKey", at = @At("HEAD"), cancellable = true)
	private void onStagedBlueprintKey(long window, int key, int scancode, int action, int modifiers, CallbackInfo ci) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.player == null || client.world == null || client.currentScreen != null) {
			return;
		}
		if (window != client.getWindow().getHandle()) {
			return;
		}

		// Global shortcut: Cmd+G (macOS) / Ctrl+G (Windows/Linux) toggles active blueprint build grid (avoiding F3+G debug combo)
		if (key == GLFW.GLFW_KEY_G && action == GLFW.GLFW_PRESS
			&& isPlatformCommandOrCtrlDown(window, modifiers)
			&& !InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_F3)) {
			boolean visible = ClientBlueprintGridConfig.toggleShowActiveBuildGrid(
				client.runDirectory != null ? client.runDirectory.toPath() : null
			);
			client.player.sendMessage(
				Text.literal("§b✦ Active Build & Mine Grid: " + (visible ? "§aVISIBLE" : "§cHIDDEN")),
				true
			);
			client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.6F, visible ? 1.3F : 0.85F);
			ci.cancel();
			return;
		}

		// Cancel active Barrier or Pathway waypoint move cleanly on ESC (before Pause screen opens!)
		if (key == GLFW.GLFW_KEY_ESCAPE && (ClientBarrierTracker.isMovingNode() || ClientPatrolRouteTracker.isMovingNode())) {
			if (action == GLFW.GLFW_PRESS) {
				if (ClientBarrierTracker.isMovingNode()) {
					ClientBarrierTracker.cancelMovingNode();
				}
				if (ClientPatrolRouteTracker.isMovingNode()) {
					ClientPatrolRouteTracker.cancelMovingNode();
				}
				client.player.sendMessage(Text.literal("§e✦ Waypoint move cancelled."), true);
				client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.7F, 0.8F);
			}
			ci.cancel();
			return;
		}

		// Handle rebound keyboard Attack key + Cmd/Ctrl anywhere (open air, beyond reach, chest filter, reset/deselect)
		if (action == GLFW.GLFW_PRESS
			&& client.mouse != null
			&& client.mouse.isCursorLocked()
			&& isPlatformCommandOrCtrlDown(window, modifiers)
			&& client.options != null
			&& client.options.attackKey != null
			&& client.options.attackKey.matchesKey(key, scancode)) {
			net.minecraft.item.ItemStack heldScepter = CommandScepterItem.getHeldScepter(client.player);
			if (!heldScepter.isEmpty() && ExampleModClient.handleCommandModifierLeftClickReset(client, heldScepter)) {
				try {
					client.options.attackKey.setPressed(false);
				} catch (Throwable ignored) {
				}
				ci.cancel();
				return;
			}
		}

		if (!ClientStagedBlueprintTracker.isActiveForPlayer(client.player)) {
			net.minecraft.item.ItemStack heldScepter = CommandScepterItem.getHeldScepter(client.player);
			if (!heldScepter.isEmpty()) {
				CommandMode scepterMode = CommandScepterItem.getMode(heldScepter);
				if (scepterMode == CommandMode.DESIGN && ClientDesignCaptureTracker.hasCompleteSelection()) {
					if (handleCaptureBoxArrowNudge(
							client, window, key, action, modifiers,
							"§d✦ Design Box Nudged",
							"§c⚠ Design box vertical limit reached.",
							ClientDesignCaptureTracker::getPos1,
							ClientDesignCaptureTracker::getPos2,
							ClientDesignCaptureTracker::nudgeBoxRelative
					)) {
						ci.cancel();
					}
					return;
				}
				if (scepterMode == CommandMode.BUILD
						&& CommandScepterItem.getBuildingMode(heldScepter) == BuildingMode.AREA
						&& ClientBuildCaptureTracker.hasCompleteSelection()) {
					if (handleCaptureBoxArrowNudge(
							client, window, key, action, modifiers,
							"§3✦ Area Box Moved",
							"§c⚠ Area box vertical limit reached.",
							ClientBuildCaptureTracker::getPos1,
							ClientBuildCaptureTracker::getPos2,
							ClientBuildCaptureTracker::nudgeBoxRelative
					)) {
						ci.cancel();
					}
					return;
				}
				if (scepterMode == CommandMode.MINE
						&& CommandScepterItem.getMiningMode(heldScepter) == MiningMode.AREA
						&& ClientMiningCaptureTracker.hasCompleteSelection()) {
					if (handleCaptureBoxArrowNudge(
							client, window, key, action, modifiers,
							"§6✦ Quarry Box Moved",
							"§c⚠ Quarry box vertical limit reached.",
							ClientMiningCaptureTracker::getPos1,
							ClientMiningCaptureTracker::getPos2,
							ClientMiningCaptureTracker::nudgeBoxRelative
					)) {
						ci.cancel();
					}
					return;
				}
			}
			return;
		}

		// Cancel staging strictly on ESC (preventing ESC from opening GameMenuScreen!)
		if (key == GLFW.GLFW_KEY_ESCAPE) {
			if (action == GLFW.GLFW_PRESS) {
				ClientStagedBlueprintTracker.clear();
				client.player.sendMessage(Text.literal("§e✦ Blueprint staging cancelled."), true);
				client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.7F, 0.8F);
			}
			ci.cancel();
			return;
		}

		ClientStagedBlueprintTracker.NudgeKey nudgeKey = switch (key) {
			case GLFW.GLFW_KEY_UP -> ClientStagedBlueprintTracker.NudgeKey.UP;
			case GLFW.GLFW_KEY_DOWN -> ClientStagedBlueprintTracker.NudgeKey.DOWN;
			case GLFW.GLFW_KEY_LEFT -> ClientStagedBlueprintTracker.NudgeKey.LEFT;
			case GLFW.GLFW_KEY_RIGHT -> ClientStagedBlueprintTracker.NudgeKey.RIGHT;
			default -> null;
		};
		if (nudgeKey == null) {
			return;
		}

		if (action == GLFW.GLFW_PRESS || action == GLFW.GLFW_REPEAT) {
			boolean verticalModifierDown = isPlatformCommandOrCtrlDown(window, modifiers);

			Direction cameraFacing = client.gameRenderer != null && client.gameRenderer.getCamera() != null && client.gameRenderer.getCamera().isReady()
				? Direction.fromRotation(client.gameRenderer.getCamera().getYaw())
				: client.player.getHorizontalFacing();

			int minY = client.world.getBottomY();
			int maxY = client.world.getTopY() - 1;
			boolean moved = ClientStagedBlueprintTracker.nudgeRelative(
				cameraFacing,
				nudgeKey,
				verticalModifierDown,
				minY,
				maxY,
				client.player.getX(),
				client.player.getY(),
				client.player.getZ(),
				true
			);
			if (moved) {
				BlockPos target = ClientStagedBlueprintTracker.getEffectiveAnchorPos();
				String posText = target != null ? target.toShortString() : "";
				client.player.sendMessage(
					Text.literal(
						"§b✦ Nudge Offset: §f("
							+ ClientStagedBlueprintTracker.getOffsetX() + ", "
							+ ClientStagedBlueprintTracker.getOffsetY() + ", "
							+ ClientStagedBlueprintTracker.getOffsetZ()
							+ ") §8| §7" + posText
					),
					true
				);
				client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.45F, verticalModifierDown ? 1.35F : 1.15F);
			} else {
				client.player.sendMessage(Text.literal("§c⚠ Blueprint nudge limit reached."), true);
			}
		}
		ci.cancel();
	}

	@FunctionalInterface
	private interface CaptureBoxNudger {
		boolean nudge(Direction cameraFacing, ClientStagedBlueprintTracker.NudgeKey key, boolean verticalModifierDown, int worldMinY, int worldMaxY);
	}

	private static boolean handleCaptureBoxArrowNudge(
		MinecraftClient client,
		long window,
		int key,
		int action,
		int modifiers,
		String movedPrefix,
		String limitMessage,
		java.util.function.Supplier<BlockPos> pos1Supplier,
		java.util.function.Supplier<BlockPos> pos2Supplier,
		CaptureBoxNudger nudger
	) {
		ClientStagedBlueprintTracker.NudgeKey nudgeKey = resolveArrowNudgeKey(key);
		if (nudgeKey == null) {
			return false;
		}
		if (action == GLFW.GLFW_PRESS || action == GLFW.GLFW_REPEAT) {
			boolean verticalModifierDown = isPlatformCommandOrCtrlDown(window, modifiers);
			Direction cameraFacing = client.gameRenderer != null && client.gameRenderer.getCamera() != null && client.gameRenderer.getCamera().isReady()
				? Direction.fromRotation(client.gameRenderer.getCamera().getYaw())
				: client.player.getHorizontalFacing();
			boolean moved = nudger.nudge(
				cameraFacing,
				nudgeKey,
				verticalModifierDown,
				client.world.getBottomY(),
				client.world.getTopY() - 1
			);
			if (moved) {
				BlockPos p1 = pos1Supplier.get();
				BlockPos p2 = pos2Supplier.get();
				BlockPos minPos = new BlockPos(
					Math.min(p1.getX(), p2.getX()),
					Math.min(p1.getY(), p2.getY()),
					Math.min(p1.getZ(), p2.getZ())
				);
				BlockPos maxPos = new BlockPos(
					Math.max(p1.getX(), p2.getX()),
					Math.max(p1.getY(), p2.getY()),
					Math.max(p1.getZ(), p2.getZ())
				);
				client.player.sendMessage(
					Text.literal(movedPrefix + ": §f[" + minPos.toShortString() + "] → [" + maxPos.toShortString() + "]"),
					true
				);
				client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.45F, verticalModifierDown ? 1.35F : 1.15F);
			} else if (!verticalModifierDown || nudgeKey == ClientStagedBlueprintTracker.NudgeKey.UP || nudgeKey == ClientStagedBlueprintTracker.NudgeKey.DOWN) {
				client.player.sendMessage(Text.literal(limitMessage), true);
			}
		}
		return true;
	}

	private static ClientStagedBlueprintTracker.NudgeKey resolveArrowNudgeKey(int key) {
		return switch (key) {
			case GLFW.GLFW_KEY_UP -> ClientStagedBlueprintTracker.NudgeKey.UP;
			case GLFW.GLFW_KEY_DOWN -> ClientStagedBlueprintTracker.NudgeKey.DOWN;
			case GLFW.GLFW_KEY_LEFT -> ClientStagedBlueprintTracker.NudgeKey.LEFT;
			case GLFW.GLFW_KEY_RIGHT -> ClientStagedBlueprintTracker.NudgeKey.RIGHT;
			default -> null;
		};
	}

	private static boolean isPlatformCommandOrCtrlDown(long window, int modifiers) {
		return Screen.hasControlDown()
			|| (MinecraftClient.IS_SYSTEM_MAC
				? ((modifiers & GLFW.GLFW_MOD_SUPER) != 0
					|| InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_LEFT_SUPER)
					|| InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_RIGHT_SUPER))
				: ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0
					|| InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_LEFT_CONTROL)
					|| InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_RIGHT_CONTROL)));
	}
}
