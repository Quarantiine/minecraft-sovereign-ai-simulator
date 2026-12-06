package com.example.mixin.client;

import com.example.client.renderer.ClientBarrierTracker;
import com.example.client.renderer.ClientBlueprintGridConfig;
import com.example.client.renderer.ClientDesignCaptureTracker;
import com.example.client.renderer.ClientStagedBlueprintTracker;
import com.example.component.CommandMode;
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
				Text.literal("§b✦ Active Blueprint Grid: " + (visible ? "§aVISIBLE" : "§cHIDDEN")),
				true
			);
			client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.6F, visible ? 1.3F : 0.85F);
			ci.cancel();
			return;
		}

		// Cancel active Barrier waypoint move cleanly on ESC (before Pause screen opens!)
		if (key == GLFW.GLFW_KEY_ESCAPE && ClientBarrierTracker.isMovingNode()) {
			if (action == GLFW.GLFW_PRESS) {
				ClientBarrierTracker.cancelMovingNode();
				client.player.sendMessage(Text.literal("§e✦ Waypoint move cancelled."), true);
				client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.7F, 0.8F);
			}
			ci.cancel();
			return;
		}

		if (!ClientStagedBlueprintTracker.isActiveForPlayer(client.player)) {
			net.minecraft.item.ItemStack heldScepter = CommandScepterItem.getHeldScepter(client.player);
			if (!heldScepter.isEmpty()
				&& CommandScepterItem.getMode(heldScepter) == CommandMode.DESIGN
				&& ClientDesignCaptureTracker.hasCompleteSelection()) {
				ClientStagedBlueprintTracker.NudgeKey designNudgeKey = switch (key) {
					case GLFW.GLFW_KEY_UP -> ClientStagedBlueprintTracker.NudgeKey.UP;
					case GLFW.GLFW_KEY_DOWN -> ClientStagedBlueprintTracker.NudgeKey.DOWN;
					case GLFW.GLFW_KEY_LEFT -> ClientStagedBlueprintTracker.NudgeKey.LEFT;
					case GLFW.GLFW_KEY_RIGHT -> ClientStagedBlueprintTracker.NudgeKey.RIGHT;
					default -> null;
				};
				if (designNudgeKey != null) {
					if (action == GLFW.GLFW_PRESS || action == GLFW.GLFW_REPEAT) {
						boolean verticalModifierDown = isPlatformCommandOrCtrlDown(window, modifiers);
						Direction cameraFacing = client.gameRenderer != null && client.gameRenderer.getCamera() != null && client.gameRenderer.getCamera().isReady()
							? Direction.fromRotation(client.gameRenderer.getCamera().getYaw())
							: client.player.getHorizontalFacing();
						boolean moved = ClientDesignCaptureTracker.nudgeBoxRelative(
							cameraFacing,
							designNudgeKey,
							verticalModifierDown,
							client.world.getBottomY(),
							client.world.getTopY() - 1
						);
						if (moved) {
							BlockPos minPos = new BlockPos(
								Math.min(ClientDesignCaptureTracker.getPos1().getX(), ClientDesignCaptureTracker.getPos2().getX()),
								Math.min(ClientDesignCaptureTracker.getPos1().getY(), ClientDesignCaptureTracker.getPos2().getY()),
								Math.min(ClientDesignCaptureTracker.getPos1().getZ(), ClientDesignCaptureTracker.getPos2().getZ())
							);
							BlockPos maxPos = new BlockPos(
								Math.max(ClientDesignCaptureTracker.getPos1().getX(), ClientDesignCaptureTracker.getPos2().getX()),
								Math.max(ClientDesignCaptureTracker.getPos1().getY(), ClientDesignCaptureTracker.getPos2().getY()),
								Math.max(ClientDesignCaptureTracker.getPos1().getZ(), ClientDesignCaptureTracker.getPos2().getZ())
							);
							client.player.sendMessage(
								Text.literal("§d✦ Design Box Nudged: §f[" + minPos.toShortString() + "] → [" + maxPos.toShortString() + "]"),
								true
							);
							client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.45F, verticalModifierDown ? 1.35F : 1.15F);
						} else {
							client.player.sendMessage(Text.literal("§c⚠ Design box vertical limit reached."), true);
						}
					}
					ci.cancel();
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
